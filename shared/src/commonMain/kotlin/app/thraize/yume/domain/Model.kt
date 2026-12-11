package app.thraize.yume.domain

import kotlinx.serialization.Serializable

@Serializable
enum class AnimeStatus(val label: String) {
    Airing("Airing"),
    Finished("Finished"),
    Upcoming("Coming soon"),
    Cancelled("Cancelled"),
    Hiatus("On hiatus"),
    Unknown(""),
}

@Serializable
enum class AnimeFormat(val label: String, val api: String) {
    Tv("TV", "TV"),
    TvShort("TV short", "TV_SHORT"),
    Movie("Movie", "MOVIE"),
    Special("Special", "SPECIAL"),
    Ova("OVA", "OVA"),
    Ona("ONA", "ONA"),
    Music("Music", "MUSIC"),
    Unknown("", ""),
}

@Serializable
enum class Season(val label: String, val api: String) {
    Winter("Winter", "WINTER"),
    Spring("Spring", "SPRING"),
    Summer("Summer", "SUMMER"),
    Fall("Fall", "FALL"),
}

/** The next episode to air and when (epoch seconds). */
@Serializable
data class AiringInfo(val episode: Int, val airingAt: Long)

/** A trailer AniList knows about. Only YouTube and Dailymotion ids are ever given. */
@Serializable
data class Trailer(val site: String, val id: String) {
    val url: String? get() = when (site.lowercase()) {
        "youtube" -> "https://www.youtube.com/watch?v=$id"
        "dailymotion" -> "https://www.dailymotion.com/video/$id"
        else -> null
    }
}

/** One title as lists and cards show it. Everything is optional except the id and a name. */
@Serializable
data class Anime(
    /** The AniList id. It is the key for the library, progress and links, whichever source plays the show. */
    val id: Int,
    val title: String,
    val titleEnglish: String? = null,
    val titleNative: String? = null,
    val description: String = "",
    val coverUrl: String? = null,
    /** AniList's dominant cover color, `#RRGGBB`, used for placeholders and tints. */
    val coverColor: String? = null,
    val bannerUrl: String? = null,
    val genres: List<String> = emptyList(),
    val format: AnimeFormat = AnimeFormat.Unknown,
    val status: AnimeStatus = AnimeStatus.Unknown,
    /** Total episodes, or null while it is still running and unannounced. */
    val episodes: Int? = null,
    val durationMin: Int? = null,
    val season: Season? = null,
    val year: Int? = null,
    /** Mean score on AniList, 0-100. */
    val score: Int? = null,
    val popularity: Int? = null,
    val studios: List<String> = emptyList(),
    val nextAiring: AiringInfo? = null,
    val trailer: Trailer? = null,
    val malId: Int? = null,
    val isAdult: Boolean = false,
) {
    /** Episodes that have aired so far: the announced total, or the one before the next to air. */
    val airedEpisodes: Int?
        get() = when {
            nextAiring != null -> (nextAiring.episode - 1).coerceAtLeast(0)
            else -> episodes
        }

    /** "8.1" on a 10-point scale, or null when unrated. */
    val scoreOutOf10: Double? get() = score?.takeIf { it > 0 }?.let { it / 10.0 }
}

@Serializable
data class AnimeTag(val name: String, val rank: Int, val spoiler: Boolean)

@Serializable
data class Relation(val type: String, val anime: Anime) {
    /** "Sequel", "Side story", "Prequel"... */
    val label: String
        get() = type.lowercase().split('_').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
}

@Serializable
enum class LinkType { Streaming, Info, Social, Other }

/** An official page for the show: where to watch it legally, its website, its social accounts. */
@Serializable
data class ExternalLink(val site: String, val url: String, val type: LinkType, val language: String? = null)

/** A streaming service's own title for an episode, with its thumbnail. Often empty. */
@Serializable
data class StreamingEpisode(val title: String, val thumbnail: String?, val url: String?, val site: String?)

@Serializable
data class AnimeDetail(
    val anime: Anime,
    val tags: List<AnimeTag> = emptyList(),
    val relations: List<Relation> = emptyList(),
    val recommendations: List<Anime> = emptyList(),
    val streamingEpisodes: List<StreamingEpisode> = emptyList(),
    val links: List<ExternalLink> = emptyList(),
    val startDate: String? = null,
    val endDate: String? = null,
    val sourceMaterial: String? = null,
)

/** One slot in the airing schedule. */
@Serializable
data class ScheduleItem(val id: Int, val episode: Int, val airingAt: Long, val anime: Anime)

/** One page of a list, and whether asking for the next page can return more. */
data class Paged<T>(val items: List<T>, val hasNext: Boolean)

/** One episode row on a title's page. */
data class Episode(
    val number: Int,
    val title: String?,
    val thumbnail: String?,
    /** Epoch seconds, set only for an episode that has not aired yet. */
    val airsAt: Long? = null,
) {
    val aired: Boolean get() = airsAt == null
}
