package app.thraize.yume

import app.thraize.yume.core.network.RateLimiter
import app.thraize.yume.core.network.createMiruroClient
import app.thraize.yume.data.hls.ParsedPlaylist
import app.thraize.yume.data.hls.parsePlaylist
import app.thraize.yume.data.remote.miruro.MiruroClient
import app.thraize.yume.data.source.MiruroSource
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AudioMode
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Talks to the real site, so it only runs when asked: `YUME_LIVE=1 ./gradlew :shared:testDebugUnitTest --tests '*LiveMiruro*'`.
 * It reads two pages and two playlists; it downloads no video.
 */
class LiveMiruroTest {
    private val live = System.getenv("YUME_LIVE") == "1"

    @Test
    fun blueLockResolvesFromAniListIdToAPlayableHlsStream() {
        if (!live) return
        runBlocking {
            val http = createMiruroClient()
            val source = MiruroSource(MiruroClient(http, RateLimiter(800)))
            val blueLock = Anime(id = 137822, title = "BLUE LOCK", titleEnglish = "BLUE LOCK")

            val show = source.findShow(blueLock)!!
            println("LIVE show=${show.id} anilist=${show.anilistId} dub=${show.hasDub}")
            assertEquals(137822, show.anilistId)

            val episodes = source.episodes(blueLock)
            println("LIVE episodes=${episodes.size} first=${episodes.first().title} thumb=${episodes.first().thumbnail?.take(40)}")
            assertEquals(24, episodes.size)

            for (mode in listOf(AudioMode.Sub, AudioMode.Dub)) {
                val media = source.media(blueLock, 1, mode)!!
                println("LIVE $mode hardSub=${media.hardSub} servers=${media.streams.map { it.provider + "/" + it.server.take(14) }}")
                val stream = media.streams.first()
                println("LIVE $mode skip=${stream.skipTimes} subtitles=${stream.subtitles.map { it.language }}")

                // The master playlist, then its best variant, exactly as the downloader will read them.
                suspend fun fetch(url: String) = http.get(url) { stream.headers.forEach { (k, v) -> header(k, v) } }.also { println("LIVE   GET ${url.substringBefore('?').takeLast(36)} -> ${it.status.value}") }
                val master = parsePlaylist(fetch(stream.url).bodyAsText(), stream.url) as ParsedPlaylist.Master
                val best = master.variants.maxBy { it.height ?: 0 }
                println("LIVE $mode variants=${master.variants.map { "${it.height}p" }}")
                val media2 = parsePlaylist(fetch(best.url).bodyAsText(), best.url) as ParsedPlaylist.Media
                val pl = media2.playlist
                println("LIVE $mode segments=${pl.segments.size} seconds=${pl.duration.toInt()} encrypted=${pl.segments.first().key != null} ended=${pl.ended}")
                assertTrue(pl.segments.size > 100 && pl.ended)
            }
        }
    }
}
