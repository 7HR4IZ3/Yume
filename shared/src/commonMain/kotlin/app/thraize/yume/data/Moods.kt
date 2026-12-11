package app.thraize.yume.data

import app.thraize.yume.data.remote.MediaFilter
import app.thraize.yume.data.remote.MediaSort
import app.thraize.yume.domain.AnimeStatus

/** A way to ask for something to watch: a name, a line about it, and the AniList filter that finds it. */
class Mood(val key: String, val label: String, val hint: String, val filter: MediaFilter)

/** The moods on Home. Each is only a filter, so they cost one request when opened and need no catalogue of their own. */
object Moods {
    val all = listOf(
        Mood("short", "Short & light", "Under 15 episodes, easy going", MediaFilter(sort = MediaSort.Popularity, genreIn = listOf("Comedy", "Slice of Life"), episodesLesser = 15, status = AnimeStatus.Finished)),
        Mood("finished", "Finished & top rated", "Complete, and loved", MediaFilter(sort = MediaSort.Score, status = AnimeStatus.Finished, minScore = 80)),
        Mood("cozy", "Cozy", "Gentle and healing", MediaFilter(sort = MediaSort.Popularity, tag = "Iyashikei", minScore = 70)),
        Mood("tense", "Edge of your seat", "Thrillers and mysteries", MediaFilter(sort = MediaSort.Popularity, genreIn = listOf("Thriller", "Mystery", "Psychological"), minScore = 75)),
        Mood("action", "Action-packed", "Big fights, high stakes", MediaFilter(sort = MediaSort.Popularity, genreIn = listOf("Action"), minScore = 75)),
        Mood("cry", "Make me cry", "Tragedies and tearjerkers", MediaFilter(sort = MediaSort.Popularity, tag = "Tragedy", minScore = 75)),
        Mood("binge", "Binge-worthy", "Long, finished and good", MediaFilter(sort = MediaSort.Score, status = AnimeStatus.Finished, episodesGreater = 24, minScore = 78)),
        Mood("fresh", "Fresh this season", "Airing now, trending", MediaFilter(sort = MediaSort.Trending, status = AnimeStatus.Airing)),
    )

    fun byKey(key: String): Mood? = all.firstOrNull { it.key == key }
}
