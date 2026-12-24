package app.thraize.yume.data

import app.thraize.yume.data.source.PlaybackResolver
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AudioMode
import app.thraize.yume.domain.PlayRequest
import kotlinx.coroutines.CancellationException

/** Turns an unfinished episode on Home back into something the player can open, offline if it has to be. */
class ContinueWatching(
    private val repo: AnimeRepository,
    private val resolver: PlaybackResolver,
    private val settings: SettingsStore,
) {
    suspend fun request(p: WatchProgress): PlayRequest? {
        val id = p.animeId ?: return null
        val episode = p.episode ?: return null
        val mode = if (settings.value.preferDub) AudioMode.Dub else AudioMode.Sub
        // What the progress remembers is enough to play a saved copy, without waiting for a catalog that may be unreachable.
        val remembered = Anime(id = id, title = p.title, coverUrl = p.coverUrl, coverColor = p.coverColor)
        resolver.request(remembered, episode, mode, offlineOnly = true)?.let { return it }
        val anime = try {
            repo.detail(id).anime
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            remembered
        }
        return resolver.request(anime, episode, mode)
    }
}
