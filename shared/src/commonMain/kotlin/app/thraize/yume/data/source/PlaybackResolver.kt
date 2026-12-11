package app.thraize.yume.data.source

import app.thraize.yume.data.downloads.DownloadManager
import app.thraize.yume.data.downloads.DownloadState
import app.thraize.yume.data.hls.ParsedPlaylist
import app.thraize.yume.data.hls.parsePlaylist
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AudioMode
import app.thraize.yume.domain.EpisodeMedia
import app.thraize.yume.domain.MediaSpec
import app.thraize.yume.domain.PlayRequest
import app.thraize.yume.domain.SourceEpisode
import app.thraize.yume.domain.StreamOption
import app.thraize.yume.domain.SubtitleTrack
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException

/** One episode of a show as the app lists it: what AniList says, what a source adds, and whether it is saved here. */
data class EpisodeInfo(
    val number: Int,
    val title: String?,
    val thumbnail: String?,
    val airDate: String?,
    val durationSec: Int?,
    val description: String?,
    val filler: Boolean,
    /** Epoch seconds for an episode that has not aired yet. */
    val airsAt: Long? = null,
)

/**
 * Turns "play this episode" into something the player can open, and lists the episodes. A copy saved on the device always
 * wins; otherwise each source is asked in order, and within a source each server is tried until one answers.
 */
class PlaybackResolver(
    private val sources: List<WatchSource>,
    private val downloads: DownloadManager,
    private val http: HttpClient,
) {
    val hasSources: Boolean get() = sources.isNotEmpty()

    /** The episodes of [anime]: a source's list when it has one, otherwise numbered 1..N from AniList. */
    suspend fun episodes(anime: Anime): List<SourceEpisode> {
        for (s in sources) {
            val list = try { s.episodes(anime) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
            if (list.isNotEmpty()) return list
        }
        return emptyList()
    }

    suspend fun modes(anime: Anime): Set<AudioMode> {
        val all = mutableSetOf<AudioMode>()
        for (s in sources) all += try { s.modes(anime) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptySet() }
        return all
    }

    /** What the player should open for [episode], or null when nothing has it. [offlineOnly] never touches the network. */
    suspend fun request(anime: Anime, episode: Int, mode: AudioMode, episodeTitle: String? = null, offlineOnly: Boolean = false): PlayRequest? {
        saved(anime, episode, mode)?.let { return it }
        if (offlineOnly) return null
        val media = media(anime, episode, mode) ?: return null
        val stream = firstWorking(media.streams) ?: return null
        return PlayRequest(
            media = MediaSpec(stream.url, stream.headers),
            title = anime.title,
            subtitle = subtitleLine(episode, episodeTitle),
            animeId = anime.id,
            episode = episode,
            subtitles = stream.subtitles,
            skipTimes = stream.skipTimes,
            mode = media.mode,
            alternatives = media.streams.filter { it.url != stream.url }.take(8),
        )
    }

    /** The ways to get [episode], for the downloader. The first source that has it wins. */
    suspend fun media(anime: Anime, episode: Int, mode: AudioMode): EpisodeMedia? {
        for (s in sources) {
            val m = try { s.media(anime, episode, mode) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            if (m != null && m.streams.isNotEmpty()) return m
        }
        return null
    }

    /** The stream of [streams] whose playlist actually loads. A server that is down is skipped, not fatal. */
    suspend fun firstWorking(streams: List<StreamOption>): StreamOption? {
        for (s in streams.take(MAX_PROBES)) {
            if (!s.hls) return s
            if (loads(s)) return s
        }
        return null
    }

    private suspend fun loads(s: StreamOption): Boolean = try {
        val r = http.get(s.url) { s.headers.forEach { (k, v) -> header(k, v) } }
        r.status.value in 200..299 && parsePlaylist(r.bodyAsText(), s.url) is ParsedPlaylist
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    /** A finished download of this episode, in [mode] if there is one, otherwise in any mode. */
    suspend fun saved(anime: Anime, episode: Int, mode: AudioMode): PlayRequest? {
        val items = downloads.forEpisode(anime.id, episode).filter { it.state == DownloadState.Done }
        val item = items.firstOrNull { it.mode == mode } ?: items.firstOrNull() ?: return null
        return downloads.playRequest(item)?.copy(title = anime.title, subtitle = subtitleLine(episode, item.episodeTitle))
    }

    companion object {
        const val MAX_PROBES = 6
        fun subtitleLine(episode: Int, title: String?): String = if (title.isNullOrBlank()) "Episode $episode" else "Episode $episode · $title"
    }
}
