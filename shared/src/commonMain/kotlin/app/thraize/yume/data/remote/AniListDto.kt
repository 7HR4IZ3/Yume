package app.thraize.yume.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TitleDto(val romaji: String? = null, val english: String? = null, val native: String? = null)

@Serializable
data class CoverDto(val extraLarge: String? = null, val large: String? = null, val color: String? = null)

@Serializable
data class StudiosDto(val nodes: List<StudioDto?> = emptyList())

@Serializable
data class StudioDto(val name: String? = null)

@Serializable
data class AiringDto(val episode: Int, val airingAt: Long)

@Serializable
data class TrailerDto(val id: String? = null, val site: String? = null)

@Serializable
data class TagDto(val name: String, val rank: Int? = null, val isMediaSpoiler: Boolean = false)

@Serializable
data class FuzzyDateDto(val year: Int? = null, val month: Int? = null, val day: Int? = null)

@Serializable
data class StreamingEpisodeDto(val title: String? = null, val thumbnail: String? = null, val url: String? = null, val site: String? = null)

@Serializable
data class ExternalLinkDto(
    val site: String? = null,
    val url: String? = null,
    val type: String? = null,
    val language: String? = null,
    val isDisabled: Boolean? = null,
)

@Serializable
data class RelationEdgeDto(val relationType: String? = null, val node: MediaDto? = null)

@Serializable
data class RelationsDto(val edges: List<RelationEdgeDto?> = emptyList())

@Serializable
data class RecNodeDto(val mediaRecommendation: MediaDto? = null)

@Serializable
data class RecsDto(val nodes: List<RecNodeDto?> = emptyList())

/** One AniList `Media`. Lists ask for a few fields, the detail query for all of them, so everything past the id is optional. */
@Serializable
data class MediaDto(
    val id: Int,
    val idMal: Int? = null,
    val type: String? = null,
    val title: TitleDto = TitleDto(),
    val description: String? = null,
    val coverImage: CoverDto? = null,
    val bannerImage: String? = null,
    val genres: List<String?> = emptyList(),
    val format: String? = null,
    val status: String? = null,
    val episodes: Int? = null,
    val duration: Int? = null,
    val season: String? = null,
    val seasonYear: Int? = null,
    val averageScore: Int? = null,
    val popularity: Int? = null,
    val isAdult: Boolean = false,
    val countryOfOrigin: String? = null,
    val studios: StudiosDto? = null,
    val nextAiringEpisode: AiringDto? = null,
    val trailer: TrailerDto? = null,
    val tags: List<TagDto?> = emptyList(),
    val startDate: FuzzyDateDto? = null,
    val endDate: FuzzyDateDto? = null,
    val source: String? = null,
    val relations: RelationsDto? = null,
    val recommendations: RecsDto? = null,
    val streamingEpisodes: List<StreamingEpisodeDto?> = emptyList(),
    val externalLinks: List<ExternalLinkDto?> = emptyList(),
)

@Serializable
data class PageInfoDto(val hasNextPage: Boolean = false, val currentPage: Int = 1)

@Serializable
data class ScheduleDto(val id: Int = 0, val episode: Int, val airingAt: Long, val media: MediaDto? = null)

@Serializable
data class PageDto(
    val pageInfo: PageInfoDto? = null,
    val media: List<MediaDto?> = emptyList(),
    val airingSchedules: List<ScheduleDto?> = emptyList(),
)

@Serializable
data class GqlError(val message: String? = null, val status: Int? = null)

/** `data` is a map so one request can carry several aliased pages (Home asks for five lists at once). */
@Serializable
data class GqlResponse(
    val data: Map<String, PageDto?>? = null,
    val errors: List<GqlError>? = null,
)

@Serializable
data class GqlMediaData(@SerialName("Media") val media: MediaDto? = null)

@Serializable
data class GqlDetailResponse(val data: GqlMediaData? = null, val errors: List<GqlError>? = null)
