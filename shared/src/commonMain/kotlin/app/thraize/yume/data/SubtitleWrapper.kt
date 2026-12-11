package app.thraize.yume.data

import app.thraize.yume.core.player.Cue
import app.thraize.yume.data.downloads.LocalMediaServer
import app.thraize.yume.data.hls.ParsedPlaylist
import app.thraize.yume.data.hls.parsePlaylist
import app.thraize.yume.data.hls.resolveUrl
import app.thraize.yume.domain.MediaSpec
import app.thraize.yume.domain.SubtitleTrack
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path

/**
 * Makes an external subtitle file a native part of a stream. The system's popup player (iOS picture-in-picture) draws only
 * the video and the subtitle tracks the stream itself declares, so the app's own text never shows there. This writes a small
 * local master playlist that points at the real stream and adds the subtitle as a WebVTT rendition, and serves it from the
 * device. The player can then switch that track on while the popup is up.
 */
class SubtitleWrapper(
    private val http: HttpClient,
    private val fs: FileSystem,
    private val server: LocalMediaServer,
    private val root: Path,
) {
    private val stamps = HashMap<String, Long>()
    private val ptsCache = HashMap<String, Long>()

    private fun dirOf(id: String) = root / "wrap" / id.filter { it.isLetterOrDigit() || it == '-' }.take(60).ifEmpty { "x" }

    /** Replaces the subtitle lines of a stream wrapped earlier under [id]; the player reads them when the track is switched on. */
    suspend fun update(id: String, cues: List<Cue>, delayMs: Long) {
        val pts = stamps[id] ?: return
        if (cues.isEmpty()) return
        val dir = dirOf(id)
        withContext(Dispatchers.IO) {
            val tmp = dir / "sub.vtt.part"
            fs.write(tmp) { writeUtf8(toVtt(cues, delayMs, pts)) }
            fs.atomicMove(tmp, dir / "sub.vtt")
        }
    }

    /** The URL of a local master playlist for [media] with [cues] as a subtitle track, or null when the stream can't be wrapped. */
    suspend fun wrap(id: String, media: MediaSpec, track: SubtitleTrack, cues: List<Cue>, delayMs: Long): String? =
        wrap(id, media, track, { cues }, delayMs)

    /** As [wrap], with the lines fetched by [loadCues] while the stream is read, so the two waits overlap. */
    suspend fun wrap(id: String, media: MediaSpec, track: SubtitleTrack, loadCues: suspend () -> List<Cue>, delayMs: Long): String? {
        if (!media.url.substringBefore('?').endsWith(".m3u8")) return null
        return try {
            val (cues, probe) = kotlinx.coroutines.coroutineScope {
                val c = async { loadCues() }
                val m = async {
                    val masterText = get(media.url, media.headers).bodyAsText()
                    val parsed = parsePlaylist(masterText, media.url)
                    val master = if (parsed is ParsedPlaylist.Master) rewriteMaster(masterText, media.url)
                    else "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=2000000,SUBTITLES=\"$GROUP\"\n${media.url}\n"
                    val firstVariant = (parsed as? ParsedPlaylist.Master)?.variants?.firstOrNull()?.url ?: media.url
                    master to (ptsCache[firstVariant] ?: firstPtsTicks(firstVariant, media.headers).also { ptsCache[firstVariant] = it })
                }
                c.await() to m.await()
            }
            if (cues.isEmpty()) return null
            val (master, pts) = probe
            val vtt = toVtt(cues, delayMs, pts)
            val duration = (cues.maxOf { it.endMs } / 1000.0 + 30).toInt()
            val dir = dirOf(id)
            stamps[id] = pts
            withContext(Dispatchers.IO) {
                fs.createDirectories(dir)
                fs.write(dir / "sub.vtt") { writeUtf8(vtt) }
                fs.write(dir / "sub.m3u8") { writeUtf8(subtitlePlaylist(duration)) }
                fs.write(dir / "index.m3u8") { writeUtf8(addSubtitleRendition(master, track, "sub.m3u8".let { "${server.baseUrl()}/wrap/${dir.name}/$it" })) }
            }
            server.urlFor(dir / "index.m3u8")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private suspend fun get(url: String, headers: Map<String, String>) = http.get(url) { headers.forEach { (k, v) -> header(k, v) } }

    /** The presentation timestamp (90 kHz ticks) of the stream's first video frame, so cue times line up with it. 0 when unknown. */
    private suspend fun firstPtsTicks(playlistUrl: String, headers: Map<String, String>): Long = try {
        val media = (parsePlaylist(get(playlistUrl, headers).bodyAsText(), playlistUrl) as? ParsedPlaylist.Media)?.playlist
        val segment = media?.segments?.firstOrNull()?.url
        if (segment == null) 0L else TsPts.firstVideoPts(http.get(segment) { headers.forEach { (k, v) -> header(k, v) }; header("Range", "bytes=0-262143") }.bodyAsBytes()) ?: 0L
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        0L
    }

    companion object {
        const val GROUP = "subs"

        /** [text], a master playlist, with every address made absolute and every quality told about the subtitle group. */
        fun rewriteMaster(text: String, base: String): String = text.replace("\r\n", "\n").lines().joinToString("\n") { line ->
            when {
                line.startsWith("#EXT-X-STREAM-INF") ->
                    line.replace(Regex(""",?SUBTITLES="[^"]*""""), "") + ",SUBTITLES=\"$GROUP\""
                line.startsWith("#") && "URI=\"" in line ->
                    Regex("""URI="([^"]*)"""").replace(line) { m -> "URI=\"${resolveUrl(base, m.groupValues[1])}\"" }
                line.isNotBlank() && !line.startsWith("#") -> resolveUrl(base, line.trim())
                else -> line
            }
        }

        /** Adds the subtitle rendition, off by default, to a master playlist. */
        fun addSubtitleRendition(master: String, track: SubtitleTrack, playlistUrl: String): String {
            val media = "#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID=\"$GROUP\",NAME=\"${track.label.replace('"', ' ')}\",LANGUAGE=\"${track.language.ifBlank { "und" }}\"," +
                "DEFAULT=NO,AUTOSELECT=NO,FORCED=NO,URI=\"$playlistUrl\""
            val lines = master.lines()
            val at = lines.indexOfFirst { it.startsWith("#EXTM3U") }.let { if (it < 0) 0 else it + 1 }
            return (lines.take(at) + media + lines.drop(at)).joinToString("\n")
        }

        fun subtitlePlaylist(durationSec: Int): String = buildString {
            appendLine("#EXTM3U")
            appendLine("#EXT-X-VERSION:3")
            appendLine("#EXT-X-TARGETDURATION:$durationSec")
            appendLine("#EXT-X-MEDIA-SEQUENCE:0")
            appendLine("#EXT-X-PLAYLIST-TYPE:VOD")
            appendLine("#EXTINF:$durationSec.0,")
            appendLine("sub.vtt")
            appendLine("#EXT-X-ENDLIST")
        }

        private fun stamp(ms: Long): String {
            val t = ms.coerceAtLeast(0)
            fun two(n: Long) = n.toString().padStart(2, '0')
            return "${two(t / 3_600_000)}:${two(t / 60_000 % 60)}:${two(t / 1000 % 60)}.${(t % 1000).toString().padStart(3, '0')}"
        }

        /** WebVTT for [cues] shifted by [delayMs], mapped onto a stream whose first frame sits at [ptsTicks] (90 kHz). */
        fun toVtt(cues: List<Cue>, delayMs: Long, ptsTicks: Long): String = buildString {
            appendLine("WEBVTT")
            appendLine("X-TIMESTAMP-MAP=MPEGTS:$ptsTicks,LOCAL:00:00:00.000")
            appendLine()
            for (c in cues) {
                val text = c.text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                appendLine("${stamp(c.startMs + delayMs)} --> ${stamp(c.endMs + delayMs)}")
                appendLine(text)
                appendLine()
            }
        }
    }
}

/** Reads the first video timestamp out of an MPEG-TS segment. */
object TsPts {
    fun firstVideoPts(data: ByteArray): Long? {
        var i = 0
        // find the first sync byte that repeats every 188 bytes
        while (i + 188 * 2 < data.size && !(data[i] == 0x47.toByte() && data[i + 188] == 0x47.toByte())) i++
        while (i + 188 <= data.size) {
            if (data[i] != 0x47.toByte()) { i++; continue }
            val start = (data[i + 1].toInt() and 0x40) != 0
            val adaptation = (data[i + 3].toInt() shr 4) and 0x3
            if (start && (adaptation == 1 || adaptation == 3)) {
                var p = i + 4
                if (adaptation == 3) p += 1 + (data[p].toInt() and 0xFF)
                if (p + 14 <= i + 188 && data[p].toInt() == 0 && data[p + 1].toInt() == 0 && data[p + 2].toInt() == 1 && (data[p + 3].toInt() and 0xF0) == 0xE0) {
                    if (((data[p + 7].toInt() shr 6) and 0x3) >= 2) {
                        fun b(k: Int) = data[p + k].toLong() and 0xFF
                        return ((b(9) shr 1) and 0x7L shl 30) or (b(10) shl 22) or ((b(11) shr 1) shl 15) or (b(12) shl 7) or (b(13) shr 1)
                    }
                }
            }
            i += 188
        }
        return null
    }
}
