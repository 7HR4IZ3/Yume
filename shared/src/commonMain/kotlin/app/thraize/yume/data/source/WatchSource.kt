package app.thraize.yume.data.source

import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AudioMode
import app.thraize.yume.domain.EpisodeMedia
import app.thraize.yume.domain.SourceEpisode

/**
 * Somewhere episodes can be watched from. AniList only knows what exists; a source knows how to play it. A source
 * answers only for what it has, and a failing one is skipped, never fatal.
 */
interface WatchSource {
    val id: String
    val name: String

    /** The episodes this source has for [anime], or empty when it does not have the show. */
    suspend fun episodes(anime: Anime): List<SourceEpisode>

    /** The ways to get [episode] in [mode], best first, or null when this source does not have it. */
    suspend fun media(anime: Anime, episode: Int, mode: AudioMode): EpisodeMedia?

    /** Which audio modes the source offers for [anime]. Subtitled is assumed. */
    suspend fun modes(anime: Anime): Set<AudioMode> = setOf(AudioMode.Sub)

    /** Drops whatever the source remembers (pull to refresh). */
    fun forget() {}
}
