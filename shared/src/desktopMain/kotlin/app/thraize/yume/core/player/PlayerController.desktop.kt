package app.thraize.yume.core.player

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import app.thraize.yume.core.config.YumeConfig
import app.thraize.yume.core.network.YumeJson
import app.thraize.yume.core.storage.pathOfFileUrl
import app.thraize.yume.data.hls.AudioRendition
import app.thraize.yume.data.hls.HlsVariant
import app.thraize.yume.data.hls.ParsedPlaylist
import app.thraize.yume.data.hls.localMaster
import app.thraize.yume.data.hls.normalizeLanguage
import app.thraize.yume.data.hls.parsePlaylist
import app.thraize.yume.data.hls.pickAudio
import app.thraize.yume.data.hls.pickVariant
import app.thraize.yume.domain.MediaSpec
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.request
import io.ktor.utils.io.core.readText
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread

/** One entry of mpv's `track-list`. */
@Serializable
internal data class MpvTrack(
    val id: Int = 0,
    val type: String = "",
    val lang: String? = null,
    val title: String? = null,
    val selected: Boolean = false,
    val external: Boolean = false,
    @SerialName("demux-h") val height: Int? = null,
    @SerialName("program-id") val program: Int? = null,
)

/**
 * A stream that comes in several qualities or languages, and the ones being played. FFmpeg reads the beginning of every one of
 * them, one after another, before the first picture: twenty seconds for a stream with twenty dubs. So mpv is only given the
 * quality and the language being watched, and the stream is opened again where it was when either changes.
 */
internal class ChosenStream(val media: MediaSpec, val master: ParsedPlaylist.Master, val variant: HlsVariant, val audio: AudioRendition?) {
    val audios: List<AudioRendition> = if (audio == null) emptyList() else master.audio.filter { it.groupId == variant.audioGroup }
    val playlist: String get() = localMaster(audio, variant, variant.url, audio?.url)

    fun with(maxHeight: Int?): ChosenStream {
        val v = pickVariant(master.variants, maxHeight)
        val group = master.audio.filter { it.groupId == v.audioGroup }
        val a = group.firstOrNull { it.language == audio?.language && it.name == audio?.name } ?: pickAudio(master.audio, v, dub = false, language = audio?.language)
        return ChosenStream(media, master, v, a)
    }

    fun with(audio: AudioRendition) = ChosenStream(media, master, variant, audio)

    /** Languages by name; where a language comes more than once, what the stream calls each of them. */
    fun audioTracks(): List<AudioTrackInfo> {
        val names = audios.map { it.language?.let(::languageName) }
        return audios.mapIndexed { i, a ->
            val name = names[i]
            // "Spanish (Spain, Español Castellano - Spanish Spain)": the part after the dash says it all.
            val own = Regex("^.+ \\(.+ - (.+)\\)$").find(a.name)?.groupValues?.get(1) ?: a.name
            AudioTrackInfo(i, if (name != null && names.count { it == name } == 1) name else own.ifBlank { name ?: "Track ${i + 1}" }, normalizeLanguage(a.language))
        }
    }

    companion object {
        fun of(media: MediaSpec, master: ParsedPlaylist.Master, language: String?): ChosenStream {
            val variant = pickVariant(master.variants)
            return ChosenStream(media, master, variant, pickAudio(master.audio, variant, dub = false, language = language))
        }
    }
}

private fun languageName(code: String?): String? =
    normalizeLanguage(code)?.let { java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.ENGLISH) }?.takeIf { it.isNotBlank() }

/**
 * mpv behind the common [PlayerController], for Windows and Linux (and macOS while developing). libmpv decodes and plays the
 * sound; the picture is rendered into memory and drawn by Compose, so the player can be morphed, rounded and covered like
 * anything else on screen. mpv takes the `Origin` and `Referer` headers the streams need.
 *
 * Commands run one after another on their own thread, because mpv may take a moment to answer. A second thread waits for mpv's
 * events and publishes the state, and a third draws.
 */
class MpvPlayerController(private val http: HttpClient) : PlayerController {
    private class Engine(val mpv: LibMpv, val handle: Pointer, val render: Pointer)

    private val commands = Executors.newSingleThreadExecutor { r -> Thread(r, "mpv-commands").apply { isDaemon = true } }
    @Volatile private var engine: Engine? = null

    private val _state = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = _state

    /**
     * mpv's id for the file that should be playing, or -1 from the moment another is asked for until mpv has taken it. State is
     * only published for this file: a late update about the previous episode would be saved as progress of the new one.
     * Guarded by [stateLock], as is every write to [_state] that comes from mpv.
     */
    private var wanted = -1L
    private val stateLock = Any()

    /** Counts what was asked for, so a stream that took a moment to look up is not opened after another was asked for, or none. */
    @Volatile private var request = 0
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lookup: Job? = null
    private var language: String? = null

    /** What is playing, when the stream had a choice of qualities or languages. */
    @Volatile private var chosen: ChosenStream? = null

    // Event thread only.
    private var starting = -1L
    private var loaded = -1L
    private var failure: Pair<Long, String>? = null

    /** Where a seek is heading; reported as the position until mpv gets there, so the seek bar doesn't jump back. */
    @Volatile private var seekingTo: Long? = null
    @Volatile private var tracks: List<MpvTrack> = emptyList()
    @Volatile private var audio: List<MpvTrack> = emptyList()
    private var speed = 1f

    internal val frame = VideoFrame()

    /** Whether a picture of the current video has been drawn. */
    val hasPicture: Boolean get() = frame.hasImage
    private val wake = Semaphore(0)
    @Volatile private var surface = IntSize.Zero
    @Volatile private var video = IntSize.Zero

    /** Set by the window: shrinks it to a small one that floats above the others. */
    var onPictureInPicture: (() -> Unit)? = null
    override val popupHasButtons: Boolean get() = true
    override fun enterPictureInPicture() { onPictureInPicture?.invoke() }

    /** Runs [block] on the command thread, starting mpv first if this is the first command. */
    private fun run(block: (Engine) -> Unit) {
        commands.execute {
            try {
                block(engine ?: start().also { engine = it })
            } catch (e: Exception) {
                fail(e.message ?: "The video player could not start")
            } catch (e: LinkageError) {
                fail("The video player could not start (${e.message})")
            }
        }
    }

    private fun fail(message: String) = _state.update { it.copy(error = message, isPlaying = false, playWhenReady = false, buffering = false) }

    private fun start(): Engine {
        val mpv = LibMpv.load()
        useCNumbers()
        val handle = mpv.mpv_create() ?: error("The video player could not start")
        val options = mapOf(
            "config" to "no", "terminal" to "no", "load-scripts" to "no", "ytdl" to "no", "osc" to "no",
            "input-default-bindings" to "no", "osd-level" to "0",
            "vo" to "libmpv", "audio-client-name" to "Yume", "user-agent" to YumeConfig.USER_AGENT,
            // Staying on the last picture at the end lets the app decide what comes next.
            "idle" to "yes", "keep-open" to "yes", "keep-open-pause" to "no",
            // The processor converts every picture; mpv's default filters are far slower and look the same at this size.
            "sws-scaler" to "bilinear", "sws-fast" to "yes", "zimg-scaler" to "bilinear", "zimg-fast" to "yes",
            // Subtitles are drawn by the app.
            "sid" to "no", "sub-auto" to "no",
            "hls-bitrate" to "max", "cache" to "yes", "demuxer-max-bytes" to "150MiB", "demuxer-max-back-bytes" to "50MiB", "network-timeout" to "20",
            // The streams' MPEG-TS segments are named .jpg, which FFmpeg refuses unless told otherwise (each option covers some versions).
            "demuxer-lavf-o" to "allowed_extensions=ALL,extension_picky=0",
            // Without this, a playlist FFmpeg can't open is played as a list of separate files instead of failing.
            "demuxer" to "lavf",
            "volume" to volumePercent(DesktopAudio.volume),
        )
        // For finding out why something won't play: JAVA_TOOL_OPTIONS=-Dyume.mpv.log=<file>.
        System.getProperty("yume.mpv.log")?.let { mpv.mpv_set_option_string(handle, "log-file", it) }
        // An option this version of mpv doesn't know is no reason to give up.
        for ((name, value) in options) mpv.mpv_set_option_string(handle, name, value)
        check(mpv, mpv.mpv_initialize(handle))

        val api = Memory(3).apply { setString(0, "sw") }
        val context = PointerByReference()
        check(mpv, mpv.mpv_render_context_create(context, handle, LibMpv.renderParams(LibMpv.PARAM_API_TYPE to api)))
        val started = Engine(mpv, handle, context.value)
        thread(name = "mpv-render", isDaemon = true) { renderLoop(started) }
        thread(name = "mpv-events", isDaemon = true) { eventLoop(started) }
        DesktopAudio.apply = { v -> run { it.set("volume", volumePercent(v)) } }
        return started
    }

    private fun check(mpv: LibMpv, code: Int) { if (code < 0) error("The video player could not start (${mpv.mpv_error_string(code)})") }

    /** mpv's volume scale is cubic already, so the slider's 0..1 maps straight onto it. */
    private fun volumePercent(v: Float) = (v * 100).toInt().toString()

    private fun Engine.command(vararg args: String): Int = mpv.mpv_command(handle, arrayOf(*args))
    private fun Engine.set(name: String, value: String) { command("set", name, value) }
    private fun Engine.get(name: String): String? {
        val p = mpv.mpv_get_property_string(handle, name) ?: return null
        return try { p.getString(0, "UTF-8") } finally { mpv.mpv_free(p) }
    }
    private fun Engine.flag(name: String) = get(name) == "yes"
    private fun Engine.millis(name: String): Long? = get(name)?.toDoubleOrNull()?.let { (it * 1000).toLong() }

    // ---- commands ----

    override fun load(media: MediaSpec, startMs: Long, autoplay: Boolean) {
        lookup?.cancel()
        val mine = synchronized(stateLock) {
            wanted = -1
            seekingTo = null
            chosen = null
            tracks = emptyList()
            audio = emptyList()
            _state.value = PlayerState(
                playWhenReady = autoplay, buffering = true, positionMs = startMs.coerceAtLeast(0), speed = speed, fill = _state.value.fill,
            )
            ++request
        }
        if (media.isLocal) return open(media, null, mine)
        val wantedLanguage = language
        lookup = scope.launch {
            val stream = master(media)?.let { ChosenStream.of(media, it, wantedLanguage) }
            open(media, stream, mine)
        }
    }

    /** The choices a stream comes in, or null when there are none, or they can't be read: mpv then opens the address itself. */
    private suspend fun master(media: MediaSpec): ParsedPlaylist.Master? = try {
        withTimeout(8_000) {
            http.prepareGet(media.url) { media.headers.forEach { (k, v) -> header(k, v) } }.execute { r ->
                val body = r.bodyAsChannel()
                // Only a playlist is read on: the address may also be that of a whole film.
                val head = body.readRemaining(PLAYLIST_START.length.toLong()).readText()
                if (head != PLAYLIST_START) null
                else parsePlaylist(head + body.readRemaining(1_000_000).readText(), r.request.url.toString()) as? ParsedPlaylist.Master
            }
        }
    } catch (e: Exception) {
        if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
        null
    }

    /** Opens the stream again with another quality or language, from the moment it was at. */
    private fun reopen(stream: ChosenStream) {
        val mine = synchronized(stateLock) {
            wanted = -1
            seekingTo = null
            _state.update { it.copy(buffering = true, isPlaying = false, audioIndex = stream.audios.indexOf(stream.audio).coerceAtLeast(0)) }
            ++request
        }
        open(stream.media, stream, mine)
    }

    private fun open(media: MediaSpec, stream: ChosenStream?, mine: Int) {
        synchronized(stateLock) {
            if (request != mine) return
            chosen = stream
            if (stream?.audio != null) {
                _state.update { it.copy(audioTracks = stream.audioTracks(), audioIndex = stream.audios.indexOf(stream.audio)) }
            }
        }
        run { e ->
            if (request != mine) return@run
            e.command("change-list", "http-header-fields", "clr", "")
            // Appended one by one: a list would have to escape the commas a header may contain.
            for ((name, value) in media.headers) {
                if (!name.equals("User-Agent", ignoreCase = true)) e.command("change-list", "http-header-fields", "append", "$name: $value")
            }
            e.set("user-agent", media.headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }?.value ?: YumeConfig.USER_AGENT)
            e.set("vid", "auto")
            e.set("aid", "auto")
            // Where to start and whether to play may have changed while the stream was looked up.
            val now = _state.value
            e.set("start", if (now.positionMs > 0) (now.positionMs / 1000.0).toString() else "none")
            e.set("pause", if (now.playWhenReady) "no" else "yes")
            // FFmpeg knows a playlist by the end of its name, and one handed over as text has no name.
            e.set("demuxer-lavf-format", if (stream != null) "hls" else "")
            val url = when {
                stream != null -> "memory://" + stream.playlist
                media.url.startsWith("file://") -> pathOfFileUrl(media.url)
                else -> media.url
            }
            val code = e.command("loadfile", url, "replace")
            if (code < 0) error(e.mpv.mpv_error_string(code))
            val id = e.get("playlist/0/id")?.toLongOrNull() ?: 0
            synchronized(stateLock) { if (request == mine) wanted = id }
        }
    }

    override fun play() {
        val ended = _state.value.ended
        _state.update { it.copy(playWhenReady = true) }
        if (ended) seekTo(0)
        run { it.set("pause", "no") }
    }

    override fun pause() {
        _state.update { it.copy(playWhenReady = false) }
        run { it.set("pause", "yes") }
    }

    override fun seekTo(ms: Long) {
        val to = ms.coerceAtLeast(0)
        seekingTo = to
        _state.update { it.copy(positionMs = to, ended = false) }
        run { it.command("seek", (to / 1000.0).toString(), "absolute+exact") }
    }

    override fun setSpeed(speed: Float) {
        this.speed = speed
        _state.update { it.copy(speed = speed) }
        run { it.set("speed", speed.toString()) }
    }

    override fun setFill(fill: Boolean) {
        _state.update { it.copy(fill = fill) }
        wake.release()
    }

    override fun preferAudio(language: String?) { this.language = language }

    override fun selectAudio(index: Int) {
        chosen?.takeIf { it.audio != null }?.let { stream ->
            val pick = stream.audios.getOrNull(index) ?: return
            if (pick !== stream.audio) reopen(stream.with(pick))
            return
        }
        val track = audio.getOrNull(index) ?: return
        _state.update { it.copy(audioIndex = index) }
        run { it.set("aid", matching(track).id.toString()) }
    }

    /** With several qualities each has its own copy of every audio track: the one that belongs to the picture now shown. */
    private fun matching(track: MpvTrack): MpvTrack {
        val program = tracks.firstOrNull { it.type == "video" && it.selected }?.program
        return tracks.firstOrNull { it.type == "audio" && it.sameAudio(track) && it.program == program } ?: track
    }

    private fun MpvTrack.sameAudio(other: MpvTrack) = lang == other.lang && title == other.title

    override fun setMaxHeight(height: Int?) {
        chosen?.let { stream ->
            val other = stream.with(height)
            if (other.variant !== stream.variant) reopen(other)
            return
        }
        val videos = tracks.filter { it.type == "video" }.sortedByDescending { it.height ?: 0 }
        val pick = (if (height == null) videos.firstOrNull() else videos.firstOrNull { (it.height ?: 0) <= height } ?: videos.lastOrNull()) ?: return
        val sound = tracks.firstOrNull { it.type == "audio" && it.selected }
        val same = sound?.let { s -> tracks.firstOrNull { it.type == "audio" && it.sameAudio(s) && it.program == pick.program } }
        run { e ->
            e.set("vid", pick.id.toString())
            if (same != null && same.id != sound.id) e.set("aid", same.id.toString())
        }
    }

    override fun setNowPlaying(title: String, subtitle: String?, artworkUrl: String?) {
        // The name the system's volume mixer shows for the sound.
        run { it.set("force-media-title", listOfNotNull(title, subtitle).joinToString(" · ")) }
    }

    override fun release() {
        lookup?.cancel()
        synchronized(stateLock) {
            request++
            chosen = null
            wanted = -1
            seekingTo = null
            _state.value = PlayerState(speed = speed, fill = _state.value.fill)
        }
        // Nothing to stop if nothing ever played; don't start mpv for it.
        commands.execute { engine?.command("stop"); frame.clear() }
    }

    // ---- events and state ----

    private fun eventLoop(e: Engine) {
        while (true) {
            var event = e.mpv.mpv_wait_event(e.handle, 0.25)
            while (event.getInt(0) != LibMpv.EVENT_NONE) {
                handle(e, event)
                event = e.mpv.mpv_wait_event(e.handle, 0.0)
            }
            sync(e)
        }
    }

    /** An `mpv_event` is: int id, int error, uint64 userdata, void* data. */
    private fun handle(e: Engine, event: Pointer) {
        when (event.getInt(0)) {
            LibMpv.EVENT_START_FILE -> { starting = event.getPointer(16)?.getLong(0) ?: 0; failure = null }
            LibMpv.EVENT_FILE_LOADED -> {
                loaded = starting
                readTracks(e)
                // A seek asked for while the stream was still opening could not be carried out then.
                seekingTo?.let { ms -> run { it.command("seek", (ms / 1000.0).toString(), "absolute+exact") } }
            }
            LibMpv.EVENT_END_FILE -> {
                val data = event.getPointer(16) // int reason, int error, int64 id
                if (data != null && data.getInt(0) == LibMpv.END_FILE_ERROR) failure = data.getLong(8) to e.mpv.mpv_error_string(data.getInt(4))
                loaded = -1
            }
            LibMpv.EVENT_VIDEO_RECONFIG -> {
                video = IntSize(e.get("dwidth")?.toIntOrNull() ?: 0, e.get("dheight")?.toIntOrNull() ?: 0)
                readTracks(e)
                wake.release()
            }
            LibMpv.EVENT_AUDIO_RECONFIG -> readTracks(e)
            LibMpv.EVENT_PLAYBACK_RESTART -> seekingTo = null
        }
    }

    private fun readTracks(e: Engine) {
        val list = e.get("track-list")?.let { runCatching { YumeJson.decodeFromString<List<MpvTrack>>(it) }.getOrNull() } ?: return
        tracks = list
        audio = list.filter { it.type == "audio" }.distinctBy { it.lang to it.title }
    }

    private fun sync(e: Engine) {
        val id = synchronized(stateLock) { wanted }
        if (id < 0) return
        val failed = failure?.takeIf { it.first == id }
        if (failed == null && loaded != id) return // still opening

        val duration = e.millis("duration") ?: 0
        val position = e.millis("time-pos")
        val paused = e.flag("pause")
        val waiting = e.flag("paused-for-cache") || e.flag("seeking")
        val playing = !e.flag("core-idle")
        val buffered = e.millis("demuxer-cache-time")
        val atEnd = e.flag("eof-reached")
        // A server that stops answering half-way also looks like the end of the file.
        val brokenOff = atEnd && duration > 0 && (position ?: duration) < duration - maxOf(15_000, duration / 50)
        val audioNow = audio
        val stream = chosen?.takeIf { it.audio != null }
        val selected = tracks.firstOrNull { it.type == "audio" && it.selected }

        synchronized(stateLock) {
            if (wanted != id) return
            _state.update {
                val seek = seekingTo
                it.copy(
                    ready = failed == null,
                    isPlaying = playing && failed == null,
                    playWhenReady = !paused && !atEnd && failed == null,
                    buffering = failed == null && !atEnd && waiting,
                    positionMs = seek ?: position ?: it.positionMs,
                    durationMs = if (duration > 0) duration else it.durationMs,
                    bufferedMs = buffered ?: it.bufferedMs,
                    ended = atEnd && !brokenOff && seek == null,
                    error = failed?.second?.replaceFirstChar(Char::uppercase) ?: if (brokenOff) "The stream stopped early" else null,
                    audioTracks = if (stream != null) it.audioTracks else audioNow.mapIndexed { i, t -> AudioTrackInfo(i, t.title ?: languageName(t.lang) ?: "Track ${i + 1}", normalizeLanguage(t.lang)) },
                    audioIndex = if (stream != null) it.audioIndex else selected?.let { s -> audioNow.indexOfFirst { a -> a.sameAudio(s) } }?.coerceAtLeast(0) ?: 0,
                )
            }
        }
    }

    // ---- picture ----

    internal fun setSurface(size: IntSize) {
        if (size == surface) return
        surface = size
        wake.release()
    }

    private fun renderLoop(e: Engine) {
        val changed = LibMpv.UpdateCallback { wake.release() }
        e.mpv.mpv_render_context_set_update_callback(e.render, changed, null)
        val format = Memory(5).apply { setString(0, "bgr0") }
        val size = Memory(8)
        val stride = Memory(Native.SIZE_T_SIZE.toLong())
        var drawn = IntSize.Zero
        while (true) {
            wake.acquire()
            wake.drainPermits()
            val target = targetSize()
            val newFrame = e.mpv.mpv_render_context_update(e.render) and LibMpv.UPDATE_FRAME != 0L
            if (!newFrame && target == drawn) continue
            if (video == IntSize.Zero && !newFrame) continue
            drawn = target
            // mpv holds this call back until the picture is due, which is what keeps it in time with the sound.
            frame.update(target.width, target.height) { pixels, bytesPerRow ->
                size.setInt(0, target.width); size.setInt(4, target.height)
                if (Native.SIZE_T_SIZE == 8) stride.setLong(0, bytesPerRow) else stride.setInt(0, bytesPerRow.toInt())
                e.mpv.mpv_render_context_render(
                    e.render,
                    LibMpv.renderParams(
                        LibMpv.PARAM_SW_SIZE to size, LibMpv.PARAM_SW_FORMAT to format, LibMpv.PARAM_SW_STRIDE to stride, LibMpv.PARAM_SW_POINTER to pixels,
                    ),
                ) >= 0
            }
        }
    }

    /**
     * The size to render at: the video's own shape, as large as it is shown but never larger than it is (Compose scales it up on
     * the graphics card for free). In steps, so morphing the player doesn't ask for a new size on every frame.
     */
    private fun targetSize(): IntSize {
        val v = video
        val s = surface
        if (v.width <= 0 || v.height <= 0) return IntSize(64, 36)
        val aspect = v.width.toFloat() / v.height
        val fit = if (_state.value.fill) maxOf(s.width.toFloat(), s.height * aspect) else minOf(s.width.toFloat(), s.height * aspect)
        val step = 160
        val width = ((fit.toInt() + step - 1) / step * step).coerceIn(step, maxOf(step, v.width))
        return IntSize(width, (width / aspect).toInt().coerceAtLeast(1))
    }
}

private const val PLAYLIST_START = "#EXTM3U"

/** The app's own volume; the system's stays as it is. [apply] sends a change to the player once there is one. */
object DesktopAudio {
    var volume by mutableFloatStateOf(1f)
    internal var apply: ((Float) -> Unit)? = null
}

/** Dims the picture: a window can't change the monitor's own brightness. */
private object DesktopBrightness {
    var value by mutableFloatStateOf(1f)
}

actual fun currentBrightness(): Float = DesktopBrightness.value
actual fun setBrightness(value: Float) { DesktopBrightness.value = value.coerceIn(0.05f, 1f) }

actual fun currentVolume(): Float = DesktopAudio.volume
actual fun setVolume(value: Float) {
    DesktopAudio.volume = value.coerceIn(0f, 1f)
    DesktopAudio.apply?.invoke(DesktopAudio.volume)
}

actual val routePickerAvailable: Boolean = false
actual fun showRoutePicker() {}

@Composable
actual fun RoutePickerButton(modifier: Modifier) {}

@Composable
actual fun PlayerSurface(controller: PlayerController, modifier: Modifier) {
    val mpv = controller as MpvPlayerController
    val fill by remember(mpv) { mpv.state.map { it.fill }.distinctUntilChanged() }.collectAsState(mpv.state.value.fill)
    Canvas(modifier.clipToBounds().onSizeChanged { mpv.setSurface(it) }) {
        mpv.frame.draw(this, fill)
        val dim = 1f - DesktopBrightness.value
        if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
    }
}
