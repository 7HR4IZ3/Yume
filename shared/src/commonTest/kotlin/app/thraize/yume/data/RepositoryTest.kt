package app.thraize.yume.data

import app.thraize.yume.Fixtures
import app.thraize.yume.core.nav.BrowseSpec
import app.thraize.yume.core.network.RateLimiter
import app.thraize.yume.data.remote.AniListApi
import app.thraize.yume.data.remote.MediaSort
import app.thraize.yume.domain.AnimeStatus
import app.thraize.yume.domain.Season
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RepositoryTest {
    /** The mock engine answers on a real thread, so the repository's timeouts must run on the real clock too. */
    private fun realTime(block: suspend CoroutineScope.() -> Unit) = runTest { withContext(Dispatchers.Default) { block() } }

    private var requests = 0
    private val engine = MockEngine {
        requests++
        respond(Fixtures.DETAIL, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
    }
    private val api = AniListApi(HttpClient(engine), RateLimiter(0))

    /** 2026-12-09, as the clock said while the fixtures were captured. */
    private fun repo(adult: Boolean = false) = AnimeRepository(api, DateProvider { 2026 to 12 }, allowAdult = { adult })

    @Test
    fun decemberLooksAtNextYearsWinterAndTheSpringAfterIt() {
        val r = repo()
        val seasonFilter = r.filterFor(BrowseSpec.ThisSeason)
        assertEquals(Season.Winter, seasonFilter.season)
        assertEquals(2027, seasonFilter.year)

        val upcoming = r.filterFor(BrowseSpec.Upcoming)
        assertEquals(Season.Spring, upcoming.season)
        assertEquals(2027, upcoming.year)
        assertEquals(AnimeStatus.Upcoming, upcoming.status)
    }

    @Test
    fun browseSpecsMapToTheRightSorts() {
        val r = repo()
        assertEquals(MediaSort.Trending, r.filterFor(BrowseSpec.Trending).sort)
        assertEquals(MediaSort.Score, r.filterFor(BrowseSpec.TopRated).sort)
        assertEquals("Sports", r.filterFor(BrowseSpec.Genre("Sports")).genre)
        assertEquals("blue lock", r.filterFor(BrowseSpec.Search("blue lock")).search)
    }

    @Test
    fun adultTitlesAreHiddenUnlessTheUserOptsIn() {
        assertEquals(false, repo(adult = false).filterFor(BrowseSpec.Popular).adult)
        assertEquals(null, repo(adult = true).filterFor(BrowseSpec.Popular).adult)
    }

    @Test
    fun detailIsKeptSoRevisitingCostsNothing() = realTime {
        val r = repo()
        val a = r.detail(137822)
        val b = r.detail(137822)
        assertEquals(1, requests)
        assertEquals(a.anime.id, b.anime.id)
    }

    @Test
    fun pullToRefreshForgetsEverything() = realTime {
        val r = repo()
        r.detail(137822)
        r.forgetCaches()
        r.detail(137822)
        assertEquals(2, requests)
    }

    @Test
    fun aFixedListIsShownOnceAndNeverPaged() = realTime {
        val items = repo().detail(137822).recommendations
        val r = repo()
        val spec = BrowseSpec.Fixed("recs", "People also watched", items)
        assertEquals(items, r.browse(spec, 0).items)
        assertTrue(r.browse(spec, 1).items.isEmpty())
        assertEquals(1, requests, "only the detail call above went to the network")
    }
}
