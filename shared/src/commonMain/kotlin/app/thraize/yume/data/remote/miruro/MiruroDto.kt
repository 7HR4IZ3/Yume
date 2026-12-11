package app.thraize.yume.data.remote.miruro

import app.thraize.yume.data.remote.TitleDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class MiruroCounts(val raw: Int? = null, val sub: Int? = null, val dub: Int? = null)

/** One result of Miruro's search. Its [externalIds] carry the AniList id, which is how a show is matched. */
@Serializable
data class MiruroShow(
    val id: String,
    val title: TitleDto = TitleDto(),
    val format: String? = null,
    val status: String? = null,
    val episode_count: Int? = null,
    val episode_counts: MiruroCounts? = null,
    val season: String? = null,
    val season_year: Int? = null,
    val is_adult: Boolean = false,
    val external_ids: Map<String, List<String>> = emptyMap(),
) {
    val anilistId: Int? get() = external_ids["anilist"]?.firstOrNull()?.toIntOrNull()
    val hasDub: Boolean get() = (episode_counts?.dub ?: 0) > 0
}

@Serializable
data class MiruroEpisode(
    val id: String? = null,
    /** Fractional for recap and special episodes (12.5). */
    val number: Double,
    val title: String? = null,
    val image: String? = null,
    val airDate: String? = null,
    /** Seconds. */
    val duration: Int? = null,
    val description: String? = null,
    val filler: Boolean = false,
)

@Serializable
data class MiruroSkip(val kind: String = "", val start: Double = 0.0, val end: Double = 0.0)

@Serializable
data class MiruroSubtitle(
    val language: String = "",
    val label: String = "",
    val file: String,
    val format: String? = null,
    val default: Boolean = false,
)

@Serializable
data class MiruroStream(val url: String, val format: String? = null, val quality: String? = null, val resolution: String? = null)

@Serializable
data class MiruroServer(
    val server: String = "",
    val headers: Map<String, String> = emptyMap(),
    /** Either null or a `{url}` object for players that need an embed page; this app only uses direct streams. */
    val embed: JsonElement? = null,
    val streams: List<MiruroStream> = emptyList(),
)

@Serializable
data class MiruroProvider(
    val provider: String,
    val skipTimes: List<MiruroSkip> = emptyList(),
    val servers: List<MiruroServer> = emptyList(),
    val subtitles: List<MiruroSubtitle>? = null,
)

/** `ssub` is a stream with separate (soft) subtitle files, `sub` has them burned in, `dub` is dubbed. */
@Serializable
data class MiruroTrack(val track: String, val providers: List<MiruroProvider> = emptyList())

@Serializable
data class MiruroWatch(
    val episodeNumber: Double? = null,
    val tracks: List<MiruroTrack> = emptyList(),
    val providerOrder: List<String> = emptyList(),
)
