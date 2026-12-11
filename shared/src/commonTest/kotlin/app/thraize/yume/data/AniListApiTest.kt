package app.thraize.yume.data

import app.thraize.yume.Fixtures
import app.thraize.yume.core.network.RateLimiter
import app.thraize.yume.data.remote.AniListApi
import app.thraize.yume.data.remote.AniListException
import app.thraize.yume.data.remote.MediaFilter
import app.thraize.yume.data.remote.MediaSort
import app.thraize.yume.data.remote.cleanDescription
import app.thraize.yume.domain.AnimeFormat
import app.thraize.yume.domain.AnimeStatus
import app.thraize.yume.domain.LinkType
import app.thraize.yume.domain.Season
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val json = headersOf(HttpHeaders.ContentType, "application/json")

/** Records every request body so a test can see what was asked. */
private class Server(vararg replies: Pair<HttpStatusCode, String>) {
    val bodies = mutableListOf<JsonObject>()
    private val queue = replies.toMutableList()
    val engine = MockEngine { request ->
        bodies += Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
        val (status, body) = if (queue.size > 1) queue.removeAt(0) else queue.first()
        respond(body, status, json)
    }
    fun api() = AniListApi(HttpClient(engine), RateLimiter(0))
    fun variables(i: Int = 0) = bodies[i]["variables"]!!.jsonObject
}

class AniListApiTest {
    @Test
    fun homeMapsTheLiveResponse() = runTest {
        val s = Server(HttpStatusCode.OK to Fixtures.HOME)
        val feed = s.api().home(Season.Fall, 2026, Season.Winter, 2027, adult = false)

        assertEquals(3, feed.trending.size)
        assertEquals(3, feed.season.size)
        assertTrue(feed.popular.isEmpty(), "lists the response does not carry come back empty, not as errors")

        val first = feed.trending.first()
        assertEquals(207329, first.id)
        assertEquals("The Laid-Off Cheat-Granting Mage Enjoys a Second Lease on Life", first.title) // English wins over romaji
        assertEquals(63431, first.malId)
        assertNotNull(first.coverUrl)
        assertTrue(first.coverColor!!.startsWith("#"))
        assertTrue(first.genres.isNotEmpty())
        assertFalse(first.description.contains("<br>"), "HTML is stripped from descriptions")
        assertEquals(Season.Fall, feed.season.first().season)
    }

    @Test
    fun homeSendsAllFiveListsInOneRequest() = runTest {
        val s = Server(HttpStatusCode.OK to Fixtures.HOME)
        s.api().home(Season.Fall, 2026, Season.Winter, 2027, adult = false)
        assertEquals(1, s.bodies.size)
        val query = s.bodies[0]["query"]!!.jsonPrimitive.content
        listOf("trending:", "season:", "popular:", "top:", "upcoming:").forEach { assertTrue(query.contains(it), it) }
        assertEquals("FALL", s.variables()["season"]!!.jsonPrimitive.content)
        assertEquals("2027", s.variables()["nextYear"]!!.jsonPrimitive.content)
    }

    @Test
    fun detailMapsBlueLock() = runTest {
        val s = Server(HttpStatusCode.OK to Fixtures.DETAIL)
        val d = s.api().detail(137822)

        assertEquals("BLUE LOCK", d.anime.title)
        assertEquals(AnimeStatus.Finished, d.anime.status)
        assertEquals(AnimeFormat.Tv, d.anime.format)
        assertEquals(24, d.anime.episodes)
        assertEquals(Season.Fall, d.anime.season)
        assertEquals(2022, d.anime.year)
        assertEquals(49596, d.anime.malId)
        assertEquals(listOf("8-bit"), d.anime.studios)
        assertEquals("https://www.youtube.com/watch?v=5YBL7fx94RU", d.anime.trailer!!.url)
        assertEquals("Manga", d.sourceMaterial)
        assertEquals("2022-10-09", d.startDate)
        assertEquals(24, d.anime.airedEpisodes, "a finished show has aired every episode")
        assertEquals(7.9, d.anime.scoreOutOf10)
    }

    @Test
    fun detailKeepsOnlyAnimeRelationsAndTheOfficialLinks() = runTest {
        val d = Server(HttpStatusCode.OK to Fixtures.DETAIL).api().detail(137822)

        val kinds = d.relations.map { it.label to it.anime.title }
        assertTrue(kinds.any { it.first == "Sequel" && it.second.contains("Season 2") }, kinds.toString())
        assertTrue(kinds.any { it.first == "Side Story" && it.second.contains("NAGI") }, kinds.toString())
        assertTrue(d.relations.none { it.type == "SOURCE" }, "the manga it is based on is not something this app opens")

        val streaming = d.links.filter { it.type == LinkType.Streaming }.map { it.site }
        assertTrue("Crunchyroll" in streaming && "Netflix" in streaming, streaming.toString())
        assertTrue(d.links.any { it.type == LinkType.Social })
        assertTrue(d.tags.zipWithNext().all { (a, b) -> a.rank >= b.rank }, "tags come highest rank first")
        assertTrue(d.recommendations.isNotEmpty())
    }

    @Test
    fun unknownIdSurfacesAnErrorWithTheStatus() = runTest {
        val s = Server(HttpStatusCode.NotFound to Fixtures.NOT_FOUND)
        val e = assertFailsWith<AniListException> { s.api().detail(4925) }
        assertEquals(404, e.status)
        assertEquals("Not Found.", e.message)
    }

    @Test
    fun scheduleDropsAdultEntries() = runTest {
        val s = Server(HttpStatusCode.OK to Fixtures.SCHEDULE)
        val items = s.api().schedule(1_000, 90_000, maxPages = 1)
        assertEquals(4, items.size, "the 18+ entry is removed")
        assertTrue(items.none { it.anime.isAdult })
        assertEquals(1, items.first().episode)
        assertEquals(1, s.bodies.size)
        assertEquals("1000", s.variables()["from"]!!.jsonPrimitive.content)
    }

    @Test
    fun scheduleFollowsHasNextPageUpToTheLimit() = runTest {
        // The captured response says hasNextPage = true, so it is asked for again, but never past maxPages.
        val s = Server(HttpStatusCode.OK to Fixtures.SCHEDULE)
        val items = s.api().schedule(1_000, 90_000, maxPages = 3)
        assertEquals(3, s.bodies.size)
        assertEquals(12, items.size)
        assertEquals(listOf("1", "2", "3"), s.bodies.map { it["variables"]!!.jsonObject["page"]!!.jsonPrimitive.content })
    }

    @Test
    fun browseSendsTheFilterAsVariables() = runTest {
        val s = Server(HttpStatusCode.OK to """{"data":{"Page":{"pageInfo":{"hasNextPage":true,"currentPage":2},"media":[]}}}""")
        val page = s.api().browse(
            MediaFilter(genre = "Sports", format = AnimeFormat.Tv, status = AnimeStatus.Airing, season = Season.Fall, year = 2026, sort = MediaSort.Score),
            page = 1,
        )
        assertTrue(page.hasNext)
        val v = s.variables()
        assertEquals("2", v["page"]!!.jsonPrimitive.content, "the app counts pages from 0, AniList from 1")
        assertEquals("Sports", v["genre"]!!.jsonPrimitive.content)
        assertEquals("TV", v["format"]!!.jsonPrimitive.content)
        assertEquals("RELEASING", v["status"]!!.jsonPrimitive.content)
        assertEquals("SCORE_DESC", v["sort"]!!.jsonArray[0].jsonPrimitive.content)
        assertEquals("false", v["adult"]!!.jsonPrimitive.content)
        assertNull(v["search"], "no search text, no search variable")
    }

    @Test
    fun aSearchSortsByMatchUnlessToldOtherwise() = runTest {
        val s = Server(HttpStatusCode.OK to """{"data":{"Page":{"pageInfo":{"hasNextPage":false},"media":[]}}}""")
        s.api().browse(MediaFilter(search = "blue lock"), page = 0)
        assertEquals("SEARCH_MATCH", s.variables()["sort"]!!.jsonArray[0].jsonPrimitive.content)
        assertEquals("blue lock", s.variables()["search"]!!.jsonPrimitive.content)
    }

    @Test
    fun adultOptInSendsNoAdultFilterAtAll() = runTest {
        val s = Server(HttpStatusCode.OK to """{"data":{"Page":{"pageInfo":{"hasNextPage":false},"media":[]}}}""")
        s.api().browse(MediaFilter(adult = null), page = 0)
        assertNull(s.variables()["adult"])
    }

    @Test
    fun aBusyServerIsRetriedThenGivesUp() = runTest {
        val busy = Server(HttpStatusCode.TooManyRequests to "{}")
        val e = assertFailsWith<AniListException> { busy.api().browse(MediaFilter(), 0) }
        assertEquals(429, e.status)
        assertEquals(3, busy.bodies.size, "one try and two retries")

        val recovers = Server(HttpStatusCode.TooManyRequests to "{}", HttpStatusCode.OK to """{"data":{"Page":{"pageInfo":{"hasNextPage":false},"media":[]}}}""")
        recovers.api().browse(MediaFilter(), 0)
        assertEquals(2, recovers.bodies.size)
    }

    @Test
    fun descriptionsBecomePlainText() {
        assertEquals("One.\nTwo & \"three\"", cleanDescription("One.<br>Two &amp; &quot;three&quot;"))
        assertEquals("a\n\nb", cleanDescription("a<br><br>\n<i>b</i>"))
        assertEquals("", cleanDescription(null))
        assertEquals("", cleanDescription("   "))
    }
}
