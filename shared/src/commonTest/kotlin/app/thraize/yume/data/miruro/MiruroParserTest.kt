package app.thraize.yume.data.miruro

import app.thraize.yume.MiruroFixtures
import app.thraize.yume.data.remote.miruro.JsParseException
import app.thraize.yume.data.remote.miruro.JsState
import app.thraize.yume.data.remote.miruro.MiruroParser
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JsStateTest {
    @Test
    fun readsLiteralsWithUnquotedKeysAndJsEscapes() {
        val v = JsState.literalAfter("""x = {a:1,b:"two \"2\" é",c:[!0,!1,null,void 0],d:{e:-3.5}}""", "x = ") as JsonObject
        assertEquals("1", v["a"]!!.jsonPrimitive.content)
        assertEquals("two \"2\" é", v["b"]!!.jsonPrimitive.content)
        assertEquals(listOf("true", "false", "null", "null"), v["c"]!!.jsonArray.map { it.toString() })
        assertEquals("-3.5", v["d"]!!.jsonObject["e"]!!.jsonPrimitive.content)
    }

    @Test
    fun resolvesHoistedValuesTheWaySvelteKitWritesThem() {
        val page = """<script>(function(a,b,c){a[0]={kind:"outro",start:1312,end:1413};b.vtt="https://x/y.vtt";c[1]={n:2};return {skip:a,files:b,list:c,again:a}}(Array(1),{},Array(2)))</script>"""
        val v = JsState.evaluate(page, "skip:") as JsonObject
        assertEquals("outro", v["skip"]!!.jsonArray[0].jsonObject["kind"]!!.jsonPrimitive.content)
        assertEquals("https://x/y.vtt", v["files"]!!.jsonObject["vtt"]!!.jsonPrimitive.content)
        assertEquals("null", v["list"]!!.jsonArray[0].toString())
        assertEquals(v["skip"], v["again"], "a name used twice resolves to the same value")
    }

    @Test
    fun aPageWithoutTheAnchorOrTheWrapperIsNullNotAnError() {
        assertNull(JsState.evaluate("<script>var x = 1</script>", "tracks:["))
        assertNull(JsState.evaluate("<script>{tracks:[1]}</script>", "tracks:["))
    }

    @Test
    fun malformedLiteralsRaiseAParseError() {
        assertFailsWith<JsParseException> { JsState.literalAfter("x = {a:", "x = ") }
    }
}

class MiruroParserTest {
    @Test
    fun searchResultsCarryTheAniListId() {
        val shows = MiruroParser.parseSearch(MiruroFixtures.SEARCH)
        assertEquals(3, shows.size)
        val first = shows.first()
        assertEquals("UrxUHcaUXSVvwFJzTn-qBQhj6ozA3p5H", first.id)
        assertEquals("BLUE LOCK", first.title.english)
        assertEquals("Blue Lock", first.title.romaji)
        assertEquals(137822, first.anilistId)
        assertEquals(24, first.episode_count)
        assertTrue(first.hasDub)
        assertEquals(listOf(137822, 163146, 163147), shows.map { it.anilistId })
    }

    @Test
    fun theEpisodeListHasTitlesThumbnailsAndAirDates() {
        val eps = MiruroParser.parseEpisodes(MiruroFixtures.EPISODES_SCRIPT)
        assertEquals((1..24).map { it.toDouble() }, eps.map { it.number })
        val e1 = eps.first()
        assertEquals("Dream", e1.title)
        assertEquals("2022-10-08", e1.airDate)
        assertEquals(1440, e1.duration)
        assertTrue(e1.image!!.startsWith("https://image.tmdb.org/"))
        assertEquals("Soccer's \"Zero\"", eps[2].title, "escaped quotes survive")
        assertTrue(eps.none { it.filler })
    }

    @Test
    fun episodesFallBackToBareNumbersWhenThereIsNoRichList() {
        val eps = MiruroParser.parseEpisodes("""foo ,number:1,number:2,{number:2.5;x}.number=3""")
        assertEquals(listOf(1.0, 2.0, 2.5, 3.0), eps.map { it.number })
        assertNull(eps.first().title)
    }

    @Test
    fun theWatchPageGivesSubDubAndSoftSubTracks() {
        val w = MiruroParser.parseWatch(MiruroFixtures.TRACKS_SCRIPT)
        assertEquals(1.0, w.episodeNumber)
        assertEquals(listOf("ssub", "dub", "sub"), w.tracks.map { it.track })
        val ssub = w.tracks.first()
        assertEquals(listOf("sun", "bee", "hop", "bun"), ssub.providers.map { it.provider })
        assertTrue(w.providerOrder.isNotEmpty())

        val server = ssub.providers.first().servers.first()
        assertEquals("https://ultracloud.cc", server.headers["Origin"])
        assertEquals("https://ultracloud.cc/", server.headers["Referer"])
        val stream = server.streams.first()
        assertEquals("hls", stream.format)
        assertTrue(stream.url.endsWith(".m3u8"))
    }

    @Test
    fun skipTimesAndSubtitlesAreResolvedFromTheHoistedValues() {
        val sun = MiruroParser.parseWatch(MiruroFixtures.TRACKS_SCRIPT).tracks.first().providers.first()
        val outro = sun.skipTimes.single()
        assertEquals("outro", outro.kind)
        assertEquals(1312.0, outro.start)
        assertEquals(1413.0, outro.end)

        val subs = sun.subtitles!!
        assertTrue(subs.size >= 9)
        val english = subs.single { it.language == "en" }
        assertEquals("English", english.label)
        assertTrue(english.default)
        assertEquals("vtt", english.format)
        assertTrue(english.file.startsWith("https://"))
    }

    @Test
    fun aPageWithoutSourcesFailsClearly() {
        assertFailsWith<JsParseException> { MiruroParser.parseWatch("<html>nothing</html>") }
    }
}
