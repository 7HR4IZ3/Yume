package app.thraize.yume.data.miruro

import app.thraize.yume.MiruroFixtures
import app.thraize.yume.core.network.RateLimiter
import app.thraize.yume.data.remote.miruro.MiruroClient
import app.thraize.yume.data.remote.miruro.MiruroParser
import app.thraize.yume.data.remote.miruro.MiruroShow
import app.thraize.yume.data.remote.miruro.SourceException
import app.thraize.yume.data.source.MiruroSource
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AudioMode
import app.thraize.yume.domain.SkipKind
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
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val html = headersOf(HttpHeaders.ContentType, "text/html")
private val blueLock = Anime(id = 137822, title = "BLUE LOCK", titleEnglish = "BLUE LOCK", titleNative = "ブルーロック")

class MiruroMappingTest {
    private val shows = MiruroParser.parseSearch(MiruroFixtures.SEARCH)
    private val watch = MiruroParser.parseWatch(MiruroFixtures.TRACKS_SCRIPT)

    @Test
    fun aShowIsMatchedByItsAniListIdNeverByTitleAlone() {
        assertEquals("UrxUHcaUXSVvwFJzTn-qBQhj6ozA3p5H", MiruroSource.chooseShow(blueLock, shows)!!.id)
        // Season 2 shares the franchise's title words but has its own id.
        val season2 = Anime(id = 163146, title = "BLUE LOCK Season 2")
        assertEquals("2zP3S0JE_Ok05yCYkODdX5bhe2H6P7rZ", MiruroSource.chooseShow(season2, shows)!!.id)
        // An AniList id that is not among the results is "not on this source", even if a title looks close.
        assertNull(MiruroSource.chooseShow(Anime(id = 1, title = "BLUE LOCK"), shows))
    }

    @Test
    fun withoutAnyIdsAnExactTitleIsAccepted() {
        val noIds = listOf(MiruroShow(id = "x", title = app.thraize.yume.data.remote.TitleDto(english = "Some Show")))
        assertEquals("x", MiruroSource.chooseShow(Anime(id = 5, title = "some  show!"), noIds)!!.id)
        assertNull(MiruroSource.chooseShow(Anime(id = 5, title = "Another"), noIds))
    }

    @Test
    fun subtitledPrefersSoftSubsWithAllTheirFiles() {
        val media = MiruroSource.mapMedia(watch, AudioMode.Sub)!!
        assertFalse(media.hardSub)
        assertEquals(AudioMode.Sub, media.mode)
        // Providers come in the page's own order of preference.
        assertEquals(watch.providerOrder.filter { it in setOf("sun", "bee", "hop", "bun") }.first(), media.streams.first().provider)
        val first = media.streams.first { it.provider == "sun" }
        assertTrue(first.hls)
        assertEquals("https://ultracloud.cc", first.headers["Origin"])
        assertTrue(first.subtitles.any { it.language == "en" && it.default && it.url.startsWith("https://") })
        val outro = first.skipTimes.single()
        assertEquals(SkipKind.Outro, outro.kind)
        assertEquals(1312, outro.startSec)
        assertEquals(1413, outro.endSec)
    }

    @Test
    fun dubbedUsesTheDubTrack() {
        val media = MiruroSource.mapMedia(watch, AudioMode.Dub)!!
        assertEquals(AudioMode.Dub, media.mode)
        assertTrue(media.streams.isNotEmpty())
    }

    @Test
    fun noSuitableTrackIsNull() {
        assertNull(MiruroSource.mapMedia(watch.copy(tracks = emptyList()), AudioMode.Sub))
        assertNull(MiruroSource.mapMedia(watch.copy(tracks = watch.tracks.filter { it.track != "dub" }), AudioMode.Dub))
    }

    @Test
    fun hardSubsAreTheFallbackAndAreFlagged() {
        val onlyHard = watch.copy(tracks = watch.tracks.filter { it.track == "sub" })
        val media = MiruroSource.mapMedia(onlyHard, AudioMode.Sub)!!
        assertTrue(media.hardSub)
    }

    @Test
    fun episodesKeepTheirTitlesAndSkipRecapNumbers() {
        val eps = MiruroSource.mapEpisodes(MiruroParser.parseEpisodes(MiruroFixtures.EPISODES_SCRIPT))
        assertEquals(24, eps.size)
        assertEquals("Dream", eps.first().title)
        assertEquals(1440, eps.first().durationSec)
        val withRecap = MiruroSource.mapEpisodes(MiruroParser.parseEpisodes("foo ,number:1,number:2.5,number:3"))
        assertEquals(listOf(1, 3), withRecap.map { it.number })
    }
}

class MiruroSourceTest {
    private val requests = mutableListOf<String>()
    private val engine = MockEngine { request ->
        requests += request.url.toString()
        val path = request.url.encodedPath
        when {
            path.endsWith("/search") -> respond(MiruroFixtures.SEARCH, HttpStatusCode.OK, html)
            path.contains("/watch/") -> respond(MiruroFixtures.EPISODES_SCRIPT + MiruroFixtures.TRACKS_SCRIPT, HttpStatusCode.OK, html)
            else -> respond("", HttpStatusCode.NotFound, html)
        }
    }

    /** Mock responses arrive on a real thread, so the caches' timing must use the real clock. */
    private fun realTime(block: suspend CoroutineScope.() -> Unit) = runTest { withContext(Dispatchers.Default) { block() } }

    private fun source() = MiruroSource(MiruroClient(HttpClient(engine), RateLimiter(0), base = "https://miruro.test"))

    @Test
    fun findsTheShowListsEpisodesAndSourcesThroughTheClient() = realTime {
        val s = source()
        assertEquals("UrxUHcaUXSVvwFJzTn-qBQhj6ozA3p5H", s.findShow(blueLock)!!.id)
        assertEquals(24, s.episodes(blueLock).size)
        val media = assertNotNull(s.media(blueLock, 1, AudioMode.Sub))
        assertTrue(media.streams.isNotEmpty())
        assertEquals(setOf(AudioMode.Sub, AudioMode.Dub), s.modes(blueLock))
        assertTrue(requests.any { it.startsWith("https://miruro.test/search?q=") })
        assertTrue(requests.any { it.contains("/watch/UrxUHcaUXSVvwFJzTn-qBQhj6ozA3p5H/x?ep=1") })
    }

    @Test
    fun theShowAndPagesAreKeptSoRepeatedAsksAreFree() = realTime {
        val s = source()
        s.episodes(blueLock); s.media(blueLock, 1, AudioMode.Sub); s.media(blueLock, 1, AudioMode.Dub)
        assertEquals(1, requests.count { "/search" in it }, "one search for the show")
        assertEquals(1, requests.count { "/watch/" in it }, "one page serves the episode list and both modes")
    }

    @Test
    fun aShowTheSourceDoesNotHaveIsEmptyNotAnError() = realTime {
        val s = source()
        val other = Anime(id = 999999, title = "Not On Miruro")
        assertTrue(s.episodes(other).isEmpty())
        assertNull(s.media(other, 1, AudioMode.Sub))
        assertTrue(s.modes(other).isEmpty())
    }

    @Test
    fun aCloudflareChallengeIsReportedNotWorkedAround() = realTime {
        val blocked = MockEngine { respond("<title>Just a moment...</title>", HttpStatusCode.Forbidden, html) }
        val s = MiruroSource(MiruroClient(HttpClient(blocked), RateLimiter(0), base = "https://miruro.test"))
        val e = assertFailsWith<SourceException> { s.findShow(blueLock) }
        assertTrue(e.blocked)
    }
}
