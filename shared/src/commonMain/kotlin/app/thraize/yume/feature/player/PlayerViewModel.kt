package app.thraize.yume.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.yume.core.config.YumeConfig
import app.thraize.yume.core.player.Cue
import app.thraize.yume.core.util.nowMillis
import app.thraize.yume.data.AnimeRepository
import app.thraize.yume.data.ProgressStore
import app.thraize.yume.data.SettingsStore
import app.thraize.yume.data.SubtitleLoader
import app.thraize.yume.data.TitlePrefs
import app.thraize.yume.data.TitlePrefsStore
import app.thraize.yume.data.WatchProgress
import app.thraize.yume.data.downloads.DownloadManager
import app.thraize.yume.data.downloads.DownloadState
import app.thraize.yume.data.hls.ParsedPlaylist
import app.thraize.yume.data.hls.parsePlaylist
import app.thraize.yume.data.source.EpisodeInfo
import app.thraize.yume.data.source.PlaybackResolver
import app.thraize.yume.data.downloads.DownloadItem
import app.thraize.yume.data.downloads.DownloadRequest
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AudioMode
import app.thraize.yume.domain.StreamOption
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import app.thraize.yume.domain.PlayRequest
import app.thraize.yume.domain.SubtitleTrack
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlayerUiState(
    val cues: List<Cue> = emptyList(),
    val track: SubtitleTrack? = null,
    /** Whether an episode after this one can be played, and whether it is being resolved right now. */
    val hasNext: Boolean = false,
    val nextLoading: Boolean = false,
    /** Every episode of the show, for the drawer that switches episode without leaving the player. */
    val episodes: List<EpisodeInfo> = emptyList(),
    /** The picture heights a stream offers, tallest first. Empty for a stream with one quality or a saved file. */
    val heights: List<Int> = emptyList(),
    /** A short line to show once, e.g. that a download started. */
    val message: String? = null,
    /** Why the chosen subtitles show nothing: the file could not be read, or held no lines. Null when all is well. */
    val subtitleNote: String? = null,
    /** A second language shown under the first, and its lines. */
    val track2: SubtitleTrack? = null,
    val cues2: List<Cue> = emptyList(),
    /** The main subtitles translated into the chosen language, once that is done; empty when off or still working. */
    val translated: List<Cue> = emptyList(),
    val translating: Boolean = false,
    val translateNote: String? = null,
) {
    /** The lines to show as the main subtitles: the translation when there is one. */
    val shownCues: List<Cue> get() = translated.ifEmpty { cues }
}

class PlayerViewModel(
    val request: PlayRequest,
    private val resolver: PlaybackResolver,
    private val progress: ProgressStore,
    val settings: SettingsStore,
    private val repo: AnimeRepository,
    private val loader: SubtitleLoader,
    private val downloads: DownloadManager,
    private val titlePrefs: TitlePrefsStore,
    private val http: HttpClient,
    private val translator: app.thraize.yume.data.SubtitleTranslator,
) : ViewModel() {
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state

    private var anime: Anime? = null
    private var coverUrl: String? = null
    private var coverColor: String? = null
    private var episodeNumbers: List<Int> = emptyList()

    /** The saved copy of this episode, in whatever state it is. Null when there is none. */
    val download: StateFlow<DownloadItem?> = downloads.state
        .map { d -> d.items.firstOrNull { it.animeId == request.animeId && it.episode == request.episode && request.animeId != null } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Saves this episode from the stream that is playing. Tapping again on a failed or paused copy retries it. */
    /** The quality cap picked in the player, kept so a save made from it uses the same one. */
    var qualityCap: Int? = null

    /**
     * Saves this episode from the stream that is playing, the way the viewer has it set: the audio language they picked, the
     * subtitle track and language they are reading, the quality cap, and sub or dub.
     */
    fun saveEpisode(audioLanguage: String? = null) {
        val existing = download.value
        if (existing != null) { downloads.retry(existing.id); return }
        val a = anime
        val ep = request.episode
        if (a == null || ep == null || request.media.isLocal) { say("This one can't be saved right now."); return }
        val s = settings.value
        downloads.enqueue(
            DownloadRequest(
                anime = a, episode = ep,
                episodeTitle = _state.value.episodes.firstOrNull { it.number == ep }?.title,
                mode = request.mode ?: AudioMode.Sub,
                stream = StreamOption("", "", request.media.url, request.media.headers, subtitles = request.subtitles, skipTimes = request.skipTimes),
                maxHeight = qualityCap ?: s.downloadHeight,
                audioLanguage = audioLanguage ?: prefs.audioLanguage,
                keepLanguages = subtitleLanguagesToKeep(),
            ),
        )
        say("Saving episode $ep")
    }

    /** The subtitle languages a saved copy should carry: the one on screen and the one set for this show, or none when subtitles are off. */
    private fun subtitleLanguagesToKeep(): Set<String> {
        val s = settings.value
        if (!s.showSubtitles || prefs.subtitlesOn == false) return emptySet()
        return setOfNotNull(_state.value.track?.language, prefs.subtitleLanguage, s.subtitleLanguage, "en")
    }

    /**
     * Quietly saves the [count] episodes after this one, the way the viewer has things set. Called when an episode ends, from the
     * session's own scope so it carries on after the player moves to the next episode.
     */
    suspend fun saveNextEpisodes(count: Int) {
        val a = anime ?: return
        val current = request.episode ?: return
        val s = settings.value
        val mode = request.mode ?: AudioMode.Sub
        for (n in episodeNumbers.filter { it > current }.take(count)) {
            if (downloads.forEpisode(a.id, n).isNotEmpty()) continue
            try {
                val media = resolver.media(a, n, mode)
                val stream = media?.streams?.let { resolver.firstWorking(it) } ?: continue
                downloads.enqueue(
                    DownloadRequest(
                        anime = a, episode = n, episodeTitle = _state.value.episodes.firstOrNull { it.number == n }?.title,
                        mode = mode, stream = stream, maxHeight = qualityCap ?: s.downloadHeight,
                        audioLanguage = prefs.audioLanguage, keepLanguages = subtitleLanguagesToKeep(),
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // that one is skipped; the next may work
            }
        }
    }

    fun pauseDownload() { download.value?.let { downloads.pause(it.id) } }
    fun deleteDownload() { download.value?.let { downloads.delete(it.id) } }
    val downloadProgress get() = downloads.progress

    private fun say(text: String) {
        _state.update { it.copy(message = text) }
        viewModelScope.launch { kotlinx.coroutines.delay(2_200); _state.update { s -> if (s.message == text) s.copy(message = null) else s } }
    }

    /** This episode's stream with [track] added as a native subtitle track (for the popup player), or null if it can't be done. */
    suspend fun wrappedStream(wrapper: app.thraize.yume.data.SubtitleWrapper, track: SubtitleTrack): app.thraize.yume.domain.MediaSpec? {
        val id = wrapId(track)
        val cues: suspend () -> List<Cue> = { _state.value.let { s -> if (s.track == track && s.translated.isNotEmpty()) s.translated else loader.load(track, request.media.headers) } }
        val url = wrapper.wrap(id, request.media, track, cues, prefs.subtitleDelayMs ?: 0L) ?: return null
        return app.thraize.yume.domain.MediaSpec(url, request.media.headers)
    }

    private fun wrapId(track: SubtitleTrack) = "${request.progressKey ?: request.media.url.hashCode()}-${track.language}"

    /** Rewrites the popup player's copy of the subtitles after they changed (a translation arrived, the delay moved). */
    fun refreshNativeSubtitles(wrapper: app.thraize.yume.data.SubtitleWrapper) {
        val s = _state.value
        val track = s.track ?: return
        viewModelScope.launch { wrapper.update(wrapId(track), s.shownCues, prefs.subtitleDelayMs ?: 0L) }
    }

    /** Stops everything this started; called when the session moves on or ends. */
    fun close() { viewModelScope.cancel() }

    /** What the user chose for this show before. Applied when the player opens. */
    val prefs: TitlePrefs get() = titlePrefs.get(request.animeId)

    init {
        val s = settings.value
        val language = prefs.subtitleLanguage ?: s.subtitleLanguage
        val chosen = if (prefs.subtitlesOn == false) null else SubtitleLoader.choose(request.subtitles, language)
        if (chosen != null) selectTrack(chosen, remember = false)
        request.animeId?.let { id -> viewModelScope.launch { loadShow(id) } }
        if (!request.media.isLocal) viewModelScope.launch { loadHeights() }
    }

    /** Where to start: what the caller asked for, otherwise where this episode last stopped (when resuming is on). */
    fun startPositionMs(): Long {
        if (request.startMs > 0) return request.startMs
        if (!settings.value.resume) return 0
        return progress.get(request.animeId, request.episode, request.localId)?.resumeAt() ?: 0
    }

    private var translateJob: kotlinx.coroutines.Job? = null

    /** Translates the main subtitles into [code] from now on (this and later episodes); null turns translation off. */
    fun setTranslation(code: String?) {
        settings.update { it.copy(subtitleTranslateTo = code) }
        retranslate()
    }

    private fun retranslate() {
        translateJob?.cancel()
        val target = settings.value.subtitleTranslateTo
        val s = _state.value
        val track = s.track
        if (target == null || track == null || s.cues.isEmpty()) {
            _state.update { it.copy(translated = emptyList(), translating = false, translateNote = null) }
            return
        }
        val cues = s.cues
        _state.update { it.copy(translated = emptyList(), translating = true, translateNote = null) }
        translateJob = viewModelScope.launch {
            try {
                val out = translator.translate(track.url, cues, target)
                _state.update { if (it.track == track) it.copy(translated = out, translating = false) else it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(translating = false, translateNote = "Couldn't translate right now. Showing the original.") }
            }
        }
    }

    fun selectTrack(track: SubtitleTrack?, remember: Boolean = true) {
        _state.update { it.copy(track = track, cues = if (track == null) emptyList() else it.cues, subtitleNote = null, translated = emptyList()) }
        if (track == null) retranslate()
        if (remember) titlePrefs.update(request.animeId) { it.copy(subtitlesOn = track != null, subtitleLanguage = track?.language ?: it.subtitleLanguage) }
        if (track == null) return
        viewModelScope.launch {
            try {
                val cues = loader.load(track, request.media.headers)
                _state.update { if (it.track == track) it.copy(cues = cues, subtitleNote = if (cues.isEmpty()) "This track has no readable lines." else null) else it }
                retranslate()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { if (it.track == track) it.copy(cues = emptyList(), subtitleNote = "Couldn't load these subtitles. ${e.message.orEmpty()}".trim()) else it }
            }
        }
    }

    /** Shows [track] under the main subtitles too (two languages at once); null puts it away. */
    fun selectSecondTrack(track: SubtitleTrack?) {
        _state.update { it.copy(track2 = track, cues2 = if (track == null) emptyList() else it.cues2) }
        if (track == null) return
        viewModelScope.launch {
            try {
                val cues = loader.load(track, request.media.headers)
                _state.update { if (it.track2 == track) it.copy(cues2 = cues) else it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { if (it.track2 == track) it.copy(track2 = null, cues2 = emptyList()) else it }
            }
        }
    }

    fun rememberSpeed(speed: Float) = titlePrefs.update(request.animeId) { it.copy(speed = speed) }
    fun rememberAudio(language: String?) = titlePrefs.update(request.animeId) { it.copy(audioLanguage = language) }
    fun rememberSubtitleDelay(ms: Long) = titlePrefs.update(request.animeId) { it.copy(subtitleDelayMs = ms) }

    private suspend fun loadShow(animeId: Int) {
        try {
            val anime = repo.detail(animeId).anime
            this.anime = anime
            coverUrl = anime.coverUrl
            coverColor = anime.coverColor
            val eps = resolver.episodes(anime)
            val list = eps.map { EpisodeInfo(it.number, it.title, it.thumbnail, it.airDate, it.durationSec, it.description, it.filler) }
                .ifEmpty { (1..(anime.airedEpisodes ?: 0)).map { EpisodeInfo(it, null, null, null, null, null, false) } }
            episodeNumbers = list.map { it.number }
            val current = request.episode ?: return
            _state.update { it.copy(hasNext = episodeNumbers.any { n -> n > current }, episodes = list) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // offline or the catalog is down: no next-episode button, everything else still works
            val saved = downloads.items.filter { it.animeId == animeId && it.state == DownloadState.Done }.sortedBy { it.episode }
            val current = request.episode
            if (saved.isNotEmpty() && current != null) {
                _state.update { it.copy(hasNext = saved.any { s -> s.episode > current }, episodes = saved.map { s -> EpisodeInfo(s.episode, s.episodeTitle, null, null, null, null, false) }) }
                episodeNumbers = saved.map { it.episode }
            }
        }
    }

    /** The picture heights this stream offers, from its master playlist. */
    private suspend fun loadHeights() {
        if (!request.media.url.substringBefore('?').endsWith(".m3u8")) return
        try {
            val r = http.get(request.media.url) { request.media.headers.forEach { (k, v) -> header(k, v) } }
            val master = parsePlaylist(r.bodyAsText(), request.media.url) as? ParsedPlaylist.Master ?: return
            val heights = master.variants.mapNotNull { it.height }.distinct().sortedDescending()
            if (heights.size > 1) _state.update { it.copy(heights = heights) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // quality stays automatic
        }
    }

    /** Resolves the episode after this one, then hands it to [onReady]. Ignored while one is already being resolved. */
    fun playNext(onReady: (PlayRequest) -> Unit) {
        val current = request.episode ?: return
        playEpisode(episodeNumbers.filter { it > current }.minOrNull() ?: return, onReady)
    }

    /** Resolves the first episode of another show (the next in the watch-later queue) and hands it to [onReady]. */
    fun playShow(animeId: Int, onReady: (PlayRequest) -> Unit) {
        viewModelScope.launch {
            try {
                val a = repo.detail(animeId).anime
                val eps = resolver.episodes(a)
                val first = eps.minByOrNull { it.number } ?: return@launch
                resolver.request(a, first.number, request.mode ?: AudioMode.Sub, first.title)?.let(onReady)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say("Couldn't start the next show.")
            }
        }
    }

    fun playEpisode(number: Int, onReady: (PlayRequest) -> Unit) {
        val animeId = request.animeId ?: return
        if (_state.value.nextLoading) return
        _state.update { it.copy(nextLoading = true) }
        viewModelScope.launch {
            try {
                val anime = repo.detail(animeId).anime
                val title = _state.value.episodes.firstOrNull { it.number == number }?.title
                val next = resolver.request(anime, number, request.mode ?: AudioMode.Sub, title)
                _state.update { it.copy(nextLoading = false) }
                if (next != null) onReady(next)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // offline: a saved copy of the episode still plays
                val item = downloads.forEpisode(animeId, number).firstOrNull { it.state == DownloadState.Done }
                val offline = item?.let { downloads.playRequest(it) }
                _state.update { it.copy(nextLoading = false) }
                if (offline != null) onReady(offline)
            }
        }
    }

    fun saveProgress(positionMs: Long, durationMs: Long) {
        val key = request.progressKey ?: return
        if (durationMs <= 0) return
        progress.save(
            WatchProgress(
                key = key, animeId = request.animeId, episode = request.episode, localId = request.localId,
                positionMs = positionMs, durationMs = durationMs, updatedAt = nowMillis(),
                title = request.title, subtitle = request.subtitle, coverUrl = coverUrl, coverColor = coverColor,
            ),
        )
    }

    /** The episode finished: count it as watched, and drop its download if the user asked for that. */
    fun finished(durationMs: Long) {
        saveProgress(durationMs, durationMs)
        val id = request.animeId ?: return
        val ep = request.episode ?: return
        if (settings.value.deleteWatchedDownloads) {
            downloads.forEpisode(id, ep).filter { it.state == DownloadState.Done }.forEach { downloads.delete(it.id) }
        }
    }
}
