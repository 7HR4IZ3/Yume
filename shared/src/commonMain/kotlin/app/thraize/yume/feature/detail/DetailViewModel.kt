package app.thraize.yume.feature.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.yume.core.util.nowMillis
import app.thraize.yume.data.AnimeRepository
import app.thraize.yume.data.HistoryStore
import app.thraize.yume.data.LibraryStore
import app.thraize.yume.data.ProgressStore
import app.thraize.yume.data.SettingsStore
import app.thraize.yume.data.Shelf
import app.thraize.yume.data.WatchProgress
import app.thraize.yume.data.downloads.DownloadItem
import app.thraize.yume.data.downloads.DownloadManager
import app.thraize.yume.data.downloads.DownloadRequest
import app.thraize.yume.data.downloads.DownloadState
import app.thraize.yume.data.source.EpisodeInfo
import app.thraize.yume.data.source.PlaybackResolver
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AnimeDetail
import app.thraize.yume.domain.AudioMode
import app.thraize.yume.domain.PlayRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EpisodeRow(
    val info: EpisodeInfo,
    val watched: Boolean,
    /** 0..1 of an unfinished episode. */
    val progress: Float?,
    val download: DownloadItem?,
    /** Being resolved right now (a tap on play or download is waiting on the source). */
    val busy: Boolean,
)

data class DetailUiState(
    val loading: Boolean = true,
    val error: Boolean = false,
    val detail: AnimeDetail? = null,
    val episodes: List<EpisodeInfo> = emptyList(),
    val episodesLoading: Boolean = true,
    /** False when no source has this show, so episodes can be listed but not played. */
    val hasSource: Boolean = false,
    val modes: Set<AudioMode> = setOf(AudioMode.Sub),
    val mode: AudioMode = AudioMode.Sub,
    val busyEpisode: Int? = null,
    /** AniList could not be reached, so this is the show as the device remembers it, with only its saved episodes. */
    val offline: Boolean = false,
    /** A short line to show once (nothing available, download started...). */
    val message: String? = null,
)

class DetailViewModel(
    private val animeId: Int,
    private val repo: AnimeRepository,
    private val resolver: PlaybackResolver,
    val downloads: DownloadManager,
    private val progress: ProgressStore,
    val library: LibraryStore,
    private val history: HistoryStore,
    private val settings: SettingsStore,
    private val titlePrefs: app.thraize.yume.data.TitlePrefsStore,
    val queue: app.thraize.yume.data.QueueStore,
) : ViewModel() {
    private val _state = MutableStateFlow(DetailUiState(mode = titlePrefs.get(animeId).mode ?: if (settings.value.preferDub) AudioMode.Dub else AudioMode.Sub))
    val base: StateFlow<DetailUiState> = _state

    /** The screen's state: the loaded show joined with live progress and downloads. */
    val rows: StateFlow<List<EpisodeRow>> = combine(_state, progress.state, downloads.state) { s, p, d ->
        s.episodes.map { e ->
            val prog = p.items["a$animeId:e${e.number}"]
            EpisodeRow(
                info = e,
                watched = prog?.watched == true,
                progress = prog?.takeIf { !it.watched && it.fraction > 0f }?.fraction,
                download = d.items.firstOrNull { it.animeId == animeId && it.episode == e.number && it.mode == s.mode }
                    ?: d.items.firstOrNull { it.animeId == animeId && it.episode == e.number },
                busy = s.busyEpisode == e.number,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init { load() }

    val anime: Anime? get() = _state.value.detail?.anime

    fun load() {
        _state.update { it.copy(loading = true, error = false) }
        viewModelScope.launch {
            try {
                val detail = repo.detail(animeId)
                history.viewed(detail.anime)
                library.refresh(detail.anime)
                _state.update { it.copy(loading = false, detail = detail) }
                loadEpisodes(detail)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Offline (or AniList is down): a show you saved episodes of still opens, with those episodes.
                val remembered = remembered()
                if (remembered != null) {
                    val saved = downloads.items.filter { it.animeId == animeId && it.state == DownloadState.Done }
                        .map { EpisodeInfo(it.episode, it.episodeTitle, null, null, null, null, false) }
                        .distinctBy { it.number }.sortedBy { it.number }
                    _state.update {
                        it.copy(loading = false, error = false, offline = true, detail = AnimeDetail(anime = remembered), episodes = saved, episodesLoading = false, hasSource = false)
                    }
                } else {
                    _state.update { it.copy(loading = false, error = true) }
                }
            }
        }
    }

    /** What the device itself knows about this show: its library card, a saved episode, or watch progress. */
    private fun remembered(): Anime? {
        library.entry(animeId)?.let { return Anime(id = animeId, title = it.title, coverUrl = it.coverUrl, coverColor = it.coverColor, episodes = it.episodes, format = it.format) }
        downloads.items.firstOrNull { it.animeId == animeId }?.let { return Anime(id = animeId, title = it.title, coverUrl = it.coverUrl, coverColor = it.coverColor) }
        progress.value.items.values.firstOrNull { it.animeId == animeId }?.let { return Anime(id = animeId, title = it.title, coverUrl = it.coverUrl, coverColor = it.coverColor) }
        return null
    }

    private suspend fun loadEpisodes(detail: AnimeDetail) {
        val a = detail.anime
        val fromSource = try { resolver.episodes(a) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
        val modes = if (fromSource.isEmpty()) setOf(AudioMode.Sub) else resolver.modes(a).ifEmpty { setOf(AudioMode.Sub) }
        val infos = if (fromSource.isNotEmpty()) {
            fromSource.map { EpisodeInfo(it.number, it.title, it.thumbnail, it.airDate, it.durationSec, it.description, it.filler) }
        } else {
            // No source has the show: list what AniList knows, so the page still reads as the show's.
            val aired = a.airedEpisodes ?: 0
            val titles = detail.streamingEpisodes.associate { se ->
                Regex("""^Episode\s+(\d+)\s*[-–:]\s*(.+)$""").find(se.title)?.let { it.groupValues[1].toInt() to (it.groupValues[2] to se.thumbnail) } ?: (-1 to (se.title to se.thumbnail))
            }
            (1..aired).map { n -> EpisodeInfo(n, titles[n]?.first, titles[n]?.second, null, a.durationMin?.times(60), null, false) }
        }
        val upcoming = a.nextAiring?.let { n -> if (infos.none { it.number == n.episode }) listOf(EpisodeInfo(n.episode, null, null, null, null, null, false, airsAt = n.airingAt)) else emptyList() }.orEmpty()
        _state.update {
            val mode = if (it.mode in modes) it.mode else modes.first()
            it.copy(episodes = infos + upcoming, episodesLoading = false, hasSource = fromSource.isNotEmpty(), modes = modes, mode = mode)
        }
    }

    fun setMode(mode: AudioMode) {
        _state.update { it.copy(mode = mode) }
        titlePrefs.update(animeId) { it.copy(mode = mode) } // remembered for this show
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    private fun say(text: String) = _state.update { it.copy(message = text) }

    /** The episode a "Continue" button should open: the last one left unfinished, else the first not watched, else 1. */
    fun continueEpisode(rows: List<EpisodeRow>): Int? {
        val aired = rows.filter { it.info.airsAt == null }
        if (aired.isEmpty()) return null
        val inProgress = progress.value.items.values.filter { it.animeId == animeId && !it.watched && it.positionMs >= 15_000 }.maxByOrNull { it.updatedAt }
        inProgress?.episode?.let { return it }
        return aired.firstOrNull { !it.watched }?.info?.number ?: aired.first().info.number
    }

    fun play(episode: Int, onReady: (PlayRequest) -> Unit) {
        val a = anime ?: return
        if (_state.value.busyEpisode != null) return
        _state.update { it.copy(busyEpisode = episode) }
        viewModelScope.launch {
            try {
                val title = _state.value.episodes.firstOrNull { it.number == episode }?.title
                val request = resolver.request(a, episode, _state.value.mode, title)
                if (request != null) onReady(request) else say(if (_state.value.hasSource) "No working stream for episode $episode right now." else "No source has this show.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say("Couldn't reach the source.")
            } finally {
                _state.update { it.copy(busyEpisode = null) }
            }
        }
    }

    fun download(episode: Int) {
        val a = anime ?: return
        viewModelScope.launch {
            val existing = downloads.forEpisode(a.id, episode).firstOrNull { it.mode == _state.value.mode }
            if (existing != null) { downloads.retry(existing.id); return@launch }
            _state.update { it.copy(busyEpisode = episode) }
            try {
                val mode = _state.value.mode
                val media = resolver.media(a, episode, mode)
                val stream = media?.streams?.let { resolver.firstWorking(it) }
                if (media == null || stream == null) { say("No working stream for episode $episode right now."); return@launch }
                val s = settings.value
                downloads.enqueue(
                    DownloadRequest(
                        anime = a, episode = episode,
                        episodeTitle = _state.value.episodes.firstOrNull { it.number == episode }?.title,
                        mode = mode, stream = stream, maxHeight = s.downloadHeight,
                        // The same choices the viewer has made for this show: its audio, and the subtitle language it is read in.
                        audioLanguage = titlePrefs.get(a.id).audioLanguage,
                        keepLanguages = if (!s.showSubtitles || titlePrefs.get(a.id).subtitlesOn == false) emptySet()
                            else setOfNotNull(titlePrefs.get(a.id).subtitleLanguage, s.subtitleLanguage, "en"),
                    ),
                )
                say("Saving episode $episode")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say("Couldn't start the download.")
            } finally {
                _state.update { it.copy(busyEpisode = null) }
            }
        }
    }

    /** Starts the downloads of the next [count] aired episodes that are neither watched nor already saved. */
    fun downloadNext(count: Int, includeWatched: Boolean = false) {
        val targets = rows.value.filter { it.info.airsAt == null && (includeWatched || !it.watched) && it.download == null }.take(count).map { it.info.number }
        if (targets.isEmpty()) { say("Nothing left to save."); return }
        viewModelScope.launch { for (n in targets) download(n).also { kotlinx.coroutines.yield() } }
    }

    fun pauseDownload(item: DownloadItem) = downloads.pause(item.id)
    fun resumeDownload(item: DownloadItem) = downloads.resume(item.id)
    fun deleteDownload(item: DownloadItem) = downloads.delete(item.id)

    fun markWatched(episode: Int, watched: Boolean) {
        val a = anime ?: return
        val key = "a$animeId:e$episode"
        if (!watched) { progress.clear(key); return }
        val dur = (_state.value.episodes.firstOrNull { it.number == episode }?.durationSec ?: 1440) * 1000L
        progress.save(WatchProgress(key = key, animeId = animeId, episode = episode, positionMs = dur, durationMs = dur, updatedAt = nowMillis(), title = a.title, subtitle = "Episode $episode", coverUrl = a.coverUrl, coverColor = a.coverColor))
    }

    fun markWatchedUpTo(episode: Int) = rows.value.filter { it.info.airsAt == null && it.info.number <= episode && !it.watched }.forEach { markWatched(it.info.number, true) }

    fun setShelf(shelf: Shelf?) {
        val a = anime ?: return
        if (shelf == null) library.remove(a.id) else if (library.contains(a.id)) library.setShelf(a.id, shelf) else library.add(a, shelf)
    }

    fun refresh() {
        repo.forgetCaches()
        load()
    }
}
