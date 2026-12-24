package app.thraize.yume.feature.player

import app.thraize.yume.core.player.PlayerController
import app.thraize.yume.core.player.PlayerState
import app.thraize.yume.core.player.shouldSaveProgress
import app.thraize.yume.core.player.buttonLabel
import app.thraize.yume.core.util.nowSeconds
import app.thraize.yume.data.SettingsStore
import app.thraize.yume.domain.AudioMode
import app.thraize.yume.domain.MediaSpec
import app.thraize.yume.domain.PlayRequest
import app.thraize.yume.domain.StreamOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the session knows beyond the picture itself: where the episode can come from, and the timers that run on it. */
data class SessionState(
    val servers: List<StreamOption> = emptyList(),
    val serverIndex: Int = 0,
    /** Seconds left on the "next episode" countdown, or null when none is running. */
    val upNext: Int? = null,
    /** Epoch seconds at which playback pauses by itself, or 0 when the sleep timer is off. */
    val sleepAt: Long = 0,
    /** A line the screen flashes once ("Trying another server"). Cleared by [PlayerSession.consumeNotice]. */
    val notice: String? = null,
    /** The next show in the watch-later queue, offered when this show has no more episodes. */
    val queueNext: app.thraize.yume.data.QueuedShow? = null,
)

/** What the system popup (picture-in-picture) offers besides play and pause. */
data class PopupControls(
    val playing: Boolean = false,
    /** "Skip intro" or "Skip outro" while one plays, else null. */
    val skipLabel: String? = null,
    val hasNext: Boolean = false,
)

/**
 * The one player of the app. It outlives the player screen: leaving to the mini player keeps the picture, the sound,
 * progress saving, server fall-over and the "next episode" hand-over all running.
 */
class PlayerSession(
    val controller: PlayerController,
    private val scope: CoroutineScope,
    private val settings: SettingsStore,
    private val queue: app.thraize.yume.data.QueueStore,
    private val wrapper: app.thraize.yume.data.SubtitleWrapper,
    private val isMetered: () -> Boolean,
    private val onEpisodeFinished: () -> Unit,
    private val newViewModel: (PlayRequest) -> PlayerViewModel,
) {
    private val _current = MutableStateFlow<PlayerViewModel?>(null)
    val current: StateFlow<PlayerViewModel?> = _current

    /** True while the player is shrunk to the bar above the dock. */
    private val _minimized = MutableStateFlow(false)
    val minimized: StateFlow<Boolean> = _minimized

    private val _session = MutableStateFlow(SessionState())
    val session: StateFlow<SessionState> = _session

    private val _popup = MutableStateFlow(PopupControls())
    /** The popup's buttons, for the platform to draw (Android's picture-in-picture actions). */
    val popup: StateFlow<PopupControls> = _popup
    private val autoSkipped = mutableSetOf<app.thraize.yume.domain.SkipTime>()
    /** Where the last tick was, to spot the popup's skip-forward jump; -1 before the first. */
    private var lastTickMs = -1L
    /** A seek the app made itself, so it isn't mistaken for the viewer's skip. */
    private var ownSeekTo: Long? = null

    private fun seekOwn(ms: Long) {
        ownSeekTo = ms
        lastTickMs = ms
        controller.seekTo(ms)
    }

    /** "Show · Episode 3", for a window's title. */
    val playingTitle: String? get() = _current.value?.request?.let { listOfNotNull(it.title, it.subtitle).joinToString(" · ") }

    /** A button pressed in the popup: "toggle", "skip", "next", "back" or "forward". */
    fun popupAction(action: String) {
        val p = controller.state.value
        when (action) {
            "toggle" -> if (p.playWhenReady) controller.pause() else controller.play()
            "skip" -> skipNow()
            "next" -> playNext()
            "back" -> controller.seekTo(p.positionMs - settings.value.skipSeconds * 1000L)
            "forward" -> controller.seekTo(p.positionMs + settings.value.skipSeconds * 1000L)
        }
    }

    private fun skipFor(vm: PlayerViewModel, positionMs: Long) =
        app.thraize.yume.core.player.activeSkip(vm.request.skipTimes, positionMs / 1000.0, settings.value.skipIntro, settings.value.skipOutro)

    /** Jumps past the intro or outro playing now, if there is one. */
    fun skipNow() {
        val vm = _current.value ?: return
        skipFor(vm, controller.state.value.positionMs)?.let { seekOwn(it.endSec * 1000L) }
    }

    private var watcher: Job? = null
    private var trackWatcher: Job? = null
    private var generation = 0
    private var countdown: Job? = null
    private var sleeper: Job? = null
    private var lastSaved = 0L
    private var handedOver = false

    /** Starts [request], or just brings the player back when that is already what is playing. */
    fun open(request: PlayRequest): PlayerViewModel {
        _minimized.value = false
        _current.value?.let { if (it.request == request) return it }
        stopCurrent(save = true)
        val vm = newViewModel(request)
        _current.value = vm
        lastSaved = 0; handedOver = false; audioSet = false
        autoSkipped.clear()
        lastTickMs = -1L; ownSeekTo = null
        _session.update { SessionState(servers = listOf(StreamOption("", "", request.media.url, request.media.headers)) + request.alternatives) }
        controller.setSpeed(vm.prefs.speed ?: settings.value.defaultSpeed)
        controller.setNowPlaying(request.title, request.subtitle, null)
        controller.preferAudio(wantedAudio(vm))
        val start = vm.startPositionMs()
        val gen = ++generation
        val track = vm.state.value.track
        if (controller.supportsNativeSubtitles && settings.value.showSubtitles && track != null) {
            // The popup player can only show subtitles the stream declares, so the stream is wrapped with this track first. If that
            // takes more than a few seconds, or fails, the plain stream plays and the popup simply has no subtitles.
            scope.launch {
                val wrapped = nativeStream(vm, track)
                if (gen == generation) controller.load(wrapped ?: request.media, start, autoplay = true)
            }
        } else controller.load(request.media, start, autoplay = true)
        // Choosing another subtitle track while it plays re-wraps the stream and carries on from the same moment.
        trackWatcher?.cancel()
        if (controller.supportsNativeSubtitles) trackWatcher = scope.launch {
            // A translation that arrives later replaces the popup's lines in place, without reopening the stream.
            launch { vm.state.map { it.translated }.distinctUntilChanged().collect { if (it.isNotEmpty()) vm.refreshNativeSubtitles(wrapper) } }
            var first = true
            vm.state.map { it.track }.distinctUntilChanged().collect { t ->
                if (first) { first = false; return@collect }
                if (t == null || !settings.value.showSubtitles) return@collect
                val now = controller.state.value
                val wrapped = nativeStream(vm, t) ?: return@collect
                audioSet = false
                controller.load(wrapped, now.positionMs, autoplay = now.playWhenReady)
            }
        }
        watcher = scope.launch { controller.state.collect { onPlayer(vm, it) } }
        return vm
    }

    private suspend fun nativeStream(vm: PlayerViewModel, track: app.thraize.yume.domain.SubtitleTrack): app.thraize.yume.domain.MediaSpec? = try {
        kotlinx.coroutines.withTimeoutOrNull(8_000) { vm.wrappedStream(wrapper, track) }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    fun minimize() { if (_current.value != null) _minimized.value = true }
    fun expand() { _minimized.value = false }

    /** Stops the picture and the sound, saves where it was, and forgets the episode. */
    fun close() {
        stopCurrent(save = true)
        controller.release()
        _current.value = null
        _minimized.value = false
        _session.value = SessionState()
    }

    private fun stopCurrent(save: Boolean) {
        val vm = _current.value ?: return
        val p = controller.state.value
        if (save && p.durationMs > 0 && !handedOver) vm.saveProgress(p.positionMs, p.durationMs)
        watcher?.cancel(); trackWatcher?.cancel(); countdown?.cancel(); sleeper?.cancel()
        vm.close()
    }

    private fun onPlayer(vm: PlayerViewModel, p: PlayerState) {
        // The popup's buttons follow what is playing.
        val skip = skipFor(vm, p.positionMs)
        val hasNext = vm.state.value.hasNext || queue.after(vm.request.animeId) != null
        val popupNow = PopupControls(p.playWhenReady, skip?.kind?.buttonLabel(), hasNext)
        if (popupNow != _popup.value) {
            if (popupNow.hasNext != _popup.value.hasNext || (popupNow.skipLabel == null) != (_popup.value.skipLabel == null)) {
                controller.setRemoteActions(next = if (hasNext) ({ playNext() }) else null, skip = if (skip != null) ({ skipNow() }) else null)
            }
            _popup.value = popupNow
        }
        // A popup that can't show a "Skip intro" button (iOS) skips it by itself, once, so it still gets past the opening.
        val inPopup = p.pictureInPicture || app.thraize.yume.core.util.AppLifecycle.inPip.value
        // The iOS popup's own "skip forward" button only jumps a few seconds. Pressed during an intro or outro, the jump is
        // carried on to its end, so that button works as "Skip intro".
        val before = lastTickMs
        lastTickMs = p.positionMs
        if (inPopup && !controller.popupHasButtons && before >= 0 && p.positionMs - before in 5_000L..31_000L && ownSeekTo == null) {
            val from = skipFor(vm, before) ?: vm.request.skipTimes.firstOrNull { before / 1000.0 >= it.startSec - 1.0 && before / 1000.0 < it.endSec }
            if (from != null && from.endSec * 1000L > p.positionMs + 1_000) {
                autoSkipped += from
                seekOwn(from.endSec * 1000L)
                return
            }
        }
        if (ownSeekTo?.let { kotlin.math.abs(p.positionMs - it) < 3_000 } == true) ownSeekTo = null
        if (skip != null && inPopup && !controller.popupHasButtons && skip !in autoSkipped) {
            autoSkipped += skip
            seekOwn(skip.endSec * 1000L)
        }
        // Progress, every few seconds.
        if (p.durationMs > 0 && shouldSaveProgress(lastSaved, p.positionMs)) {
            lastSaved = p.positionMs
            vm.saveProgress(p.positionMs, p.durationMs)
        }
        // A server that fails is replaced by the next one, at the same position.
        val s = _session.value
        if (p.error != null && s.serverIndex + 1 < s.servers.size) {
            switchServer(s.serverIndex + 1, p.positionMs)
            notice("Trying another server")
        }
        if (p.audioTracks.size > 1 && !audioSet) {
            audioSet = true
            val wanted = wantedAudio(vm)
            p.audioTracks.firstOrNull { it.language == wanted }?.let { if (it.index != p.audioIndex) controller.selectAudio(it.index) }
        }
        if (p.ended && p.durationMs > 0 && !handedOver) {
            handedOver = true
            vm.finished(p.durationMs)
            val ahead = settings.value.autoDownloadNext
            if (ahead > 0 && !isMetered()) scope.launch { vm.saveNextEpisodes(ahead); onEpisodeFinished() }
            if (settings.value.autoplayNext) {
                if (vm.state.value.hasNext) startCountdown(vm)
                else vm.request.animeId?.let { id ->
                    // The show is over: the next one in the watch-later queue takes its place.
                    val upcoming = queue.after(id)
                    queue.remove(id)
                    if (upcoming != null) { _session.update { it.copy(queueNext = upcoming) }; startCountdown(vm) }
                }
            }
        }
    }

    private var audioSet = false

    /** The audio language for this show: what was chosen before, else the original for a subtitled episode, English for a dub. */
    private fun wantedAudio(vm: PlayerViewModel) = vm.prefs.audioLanguage ?: if (vm.request.mode == AudioMode.Dub) "en" else "ja"

    fun switchServer(index: Int, positionMs: Long = controller.state.value.positionMs) {
        val s = _session.value.servers.getOrNull(index) ?: return
        _session.update { it.copy(serverIndex = index) }
        audioSet = false
        _current.value?.let { controller.preferAudio(wantedAudio(it)) }
        controller.load(MediaSpec(s.url, s.headers), positionMs, autoplay = true)
    }

    fun retry() { switchServer(0) }

    private fun startCountdown(vm: PlayerViewModel) {
        countdown?.cancel()
        countdown = scope.launch {
            for (left in 5 downTo 1) { _session.update { it.copy(upNext = left) }; delay(1_000) }
            _session.update { it.copy(upNext = null) }
            if (_session.value.queueNext != null) playQueued() else playNext()
        }
    }

    fun cancelCountdown() { countdown?.cancel(); _session.update { it.copy(upNext = null, queueNext = null) } }

    /** Starts the first episode of the queued show that follows this one. */
    fun playQueued() {
        val next = _session.value.queueNext ?: return
        cancelCountdown()
        _current.value?.playShow(next.animeId) { open(it) }
    }

    fun playNext() { if (_session.value.queueNext != null) { playQueued(); return }; cancelCountdown(); _current.value?.playNext { open(it) } }
    fun playEpisode(number: Int) { cancelCountdown(); _current.value?.playEpisode(number) { open(it) } }

    fun setSleepTimer(minutes: Int?) {
        sleeper?.cancel()
        if (minutes == null) { _session.update { it.copy(sleepAt = 0) }; return }
        val at = nowSeconds() + minutes * 60L
        _session.update { it.copy(sleepAt = at) }
        sleeper = scope.launch {
            while (nowSeconds() < at) delay(5_000)
            controller.pause()
            _session.update { it.copy(sleepAt = 0) }
            notice("Sleep timer ended")
        }
    }

    private fun notice(text: String) { _session.update { it.copy(notice = text) } }
    fun consumeNotice() { _session.update { it.copy(notice = null) } }
}
