package app.thraize.yume.data.remote

import app.thraize.yume.core.config.YumeConfig
import app.thraize.yume.core.network.YumeJson
import app.thraize.yume.core.network.RateLimiter
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AnimeDetail
import app.thraize.yume.domain.AnimeFormat
import app.thraize.yume.domain.AnimeStatus
import app.thraize.yume.domain.Paged
import app.thraize.yume.domain.ScheduleItem
import app.thraize.yume.domain.Season
import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.TextContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class AniListException(message: String, val status: Int? = null) : Exception(message)

enum class MediaSort(val api: String, val label: String) {
    Trending("TRENDING_DESC", "Trending"),
    Popularity("POPULARITY_DESC", "Popular"),
    Score("SCORE_DESC", "Top rated"),
    Newest("START_DATE_DESC", "Newest"),
    Title("TITLE_ROMAJI", "A to Z"),
    SearchMatch("SEARCH_MATCH", "Best match"),
}

/** Everything Browse and Explore can filter by. `adult = false` hides 18+ titles, `null` lets them through. */
data class MediaFilter(
    val search: String? = null,
    val sort: MediaSort = MediaSort.Popularity,
    val genre: String? = null,
    val format: AnimeFormat? = null,
    val status: AnimeStatus? = null,
    val season: Season? = null,
    val year: Int? = null,
    val adult: Boolean? = false,
    /** Any one of these genres (a mood often spans several). */
    val genreIn: List<String> = emptyList(),
    /** A tag by name, such as `Iyashikei`. */
    val tag: String? = null,
    val episodesLesser: Int? = null,
    val episodesGreater: Int? = null,
    /** Average score above this, out of 100. */
    val minScore: Int? = null,
)

/** What Home shows: five lists from one request. */
data class HomeFeed(
    val trending: List<Anime>,
    val season: List<Anime>,
    val popular: List<Anime>,
    val topRated: List<Anime>,
    val upcoming: List<Anime>,
)

/**
 * AniList's public GraphQL API, read-only and without an account. It allows 30 requests a minute, so Home asks for its
 * five lists in one request and everything is spaced by a [RateLimiter].
 */
class AniListApi(
    private val http: HttpClient,
    private val limiter: RateLimiter,
) {
    suspend fun home(season: Season, year: Int, nextSeason: Season, nextYear: Int, adult: Boolean?): HomeFeed {
        val vars = buildJsonObject {
            put("season", season.api); put("year", year); put("nextSeason", nextSeason.api); put("nextYear", nextYear)
        }
        val data = post(AniListQueries.HOME, vars).data ?: throw AniListException("Empty response")
        fun list(key: String) = data[key]?.media.orEmpty().mapNotNull { it }.filter { adult != false || !it.isAdult }.map { it.toAnime() }
        return HomeFeed(list("trending"), list("season"), list("popular"), list("top"), list("upcoming"))
    }

    suspend fun browse(filter: MediaFilter, page: Int, perPage: Int = 24): Paged<Anime> {
        val sort = if (!filter.search.isNullOrBlank() && filter.sort == MediaSort.Popularity) MediaSort.SearchMatch else filter.sort
        val vars = buildJsonObject {
            put("page", page + 1); put("perPage", perPage)
            put("sort", JsonArray(listOf(JsonPrimitive(sort.api))))
            filter.search?.takeIf { it.isNotBlank() }?.let { put("search", it) }
            filter.genre?.let { put("genre", it) }
            filter.format?.takeIf { it.api.isNotEmpty() }?.let { put("format", it.api) }
            filter.status?.let { s -> statusApi(s)?.let { put("status", it) } }
            filter.season?.let { put("season", it.api) }
            filter.year?.let { put("year", it) }
            filter.adult?.let { put("adult", it) }
            if (filter.genreIn.isNotEmpty()) put("genreIn", JsonArray(filter.genreIn.map { JsonPrimitive(it) }))
            filter.tag?.let { put("tag", it) }
            filter.episodesLesser?.let { put("epsLess", it) }
            filter.episodesGreater?.let { put("epsMore", it) }
            filter.minScore?.let { put("minScore", it) }
        }
        val page0 = post(AniListQueries.BROWSE, vars).data?.get("Page") ?: throw AniListException("Empty response")
        val items = page0.media.mapNotNull { it }.filter { filter.adult != false || !it.isAdult }.map { it.toAnime() }
        return Paged(items, page0.pageInfo?.hasNextPage ?: false)
    }

    suspend fun detail(id: Int): AnimeDetail {
        val body = request(AniListQueries.DETAIL, buildJsonObject { put("id", id) })
        val parsed = YumeJson.decodeFromString(GqlDetailResponse.serializer(), body)
        val media = parsed.data?.media ?: throw AniListException(parsed.errors?.firstOrNull()?.message ?: "Not found", parsed.errors?.firstOrNull()?.status)
        return media.toDetail()
    }

    /** Every episode airing between [from] and [to] (epoch seconds), soonest first. Reads at most [maxPages] pages. */
    suspend fun schedule(from: Long, to: Long, maxPages: Int = 3): List<ScheduleItem> {
        val out = mutableListOf<ScheduleItem>()
        for (page in 1..maxPages) {
            val vars = buildJsonObject { put("page", page); put("from", from); put("to", to) }
            val p = post(AniListQueries.SCHEDULE, vars).data?.get("Page") ?: break
            out += p.airingSchedules.mapNotNull { it?.toItem() }
            if (p.pageInfo?.hasNextPage != true) break
        }
        return out
    }

    private fun statusApi(s: AnimeStatus): String? = when (s) {
        AnimeStatus.Airing -> "RELEASING"
        AnimeStatus.Finished -> "FINISHED"
        AnimeStatus.Upcoming -> "NOT_YET_RELEASED"
        AnimeStatus.Cancelled -> "CANCELLED"
        AnimeStatus.Hiatus -> "HIATUS"
        AnimeStatus.Unknown -> null
    }

    private suspend fun post(query: String, variables: JsonObject): GqlResponse {
        val parsed = YumeJson.decodeFromString(GqlResponse.serializer(), request(query, variables))
        if (parsed.data == null && !parsed.errors.isNullOrEmpty()) {
            throw AniListException(parsed.errors.first().message ?: "Request failed", parsed.errors.first().status)
        }
        return parsed
    }

    /** One request with spacing, and a short backoff on 429 / 5xx. Returns the response body. */
    private suspend fun request(query: String, variables: JsonObject): String {
        val payload = buildJsonObject {
            put("query", query)
            put("variables", variables)
        }.toString()
        var attempt = 0
        while (true) {
            limiter.acquire()
            val response = try {
                http.post {
                    setBody(TextContent(payload, ContentType.Application.Json))
                    headers.append(HttpHeaders.Accept, "application/json")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt++ >= YumeConfig.MAX_RETRIES) throw AniListException(e.message ?: "Network error")
                delay(600L * attempt)
                continue
            }
            val status = response.status.value
            when {
                status == 429 || status >= 500 -> {
                    val wait = (response.headers[HttpHeaders.RetryAfter]?.toLongOrNull() ?: 5L).coerceIn(1L, 60L) * 1000L
                    limiter.penalize(wait)
                    if (attempt++ >= YumeConfig.MAX_RETRIES) throw AniListException("AniList is busy (HTTP $status)", status)
                }
                status in 200..299 -> return response.bodyAsText()
                // GraphQL reports 4xx (like a 404 for an unknown id) with a JSON body that carries the message.
                else -> return response.bodyAsText().takeIf { it.contains("\"errors\"") } ?: throw AniListException("HTTP $status", status)
            }
        }
    }
}
