package app.thraize.yume.data.downloads

import app.thraize.yume.core.storage.AppDirs
import app.thraize.yume.core.storage.JsonStore
import app.thraize.yume.data.DocStore
import app.thraize.yume.data.source.PlaybackResolver
import app.thraize.yume.data.source.WatchSource
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AudioMode
import app.thraize.yume.domain.EpisodeMedia
import app.thraize.yume.domain.SkipKind
import app.thraize.yume.domain.SkipTime
import app.thraize.yume.domain.SourceEpisode
import app.thraize.yume.domain.StreamOption
import app.thraize.yume.domain.SubtitleTrack
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val anime = Anime(id = 137822, title = "BLUE LOCK")
private val MASTER = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1,RESOLUTION=1920x1080\nv.m3u8\n"

private class FakeSource(
    override val id: String = "fake",
    private val streams: List<StreamOption>,
    private val episodes: List<SourceEpisode> = emptyList(),
    private val fails: Boolean = false,
) : WatchSource {
    override val name = id
    override suspend fun episodes(anime: Anime): List<SourceEpisode> = if (fails) error("down") else episodes
    override suspend fun media(anime: Anime, episode: Int, mode: AudioMode): EpisodeMedia? =
        if (fails) error("down") else if (streams.isEmpty()) null else EpisodeMedia(mode, false, streams)
}

class ResolverTest {
    private val fs = FakeFileSystem()
    private val dirs = AppDirs("/data".toPath(), "/cache".toPath())
    private val asked = mutableListOf<String>()
    private val engine = MockEngine { r ->
        asked += r.url.toString()
        if ("good" in r.url.toString()) respond(MASTER, HttpStatusCode.OK) else respond("down", HttpStatusCode.InternalServerError)
    }

    private fun realTime(block: suspend (CoroutineScope) -> Unit) = runTest {
        withContext(Dispatchers.Default) {
            val scope = CoroutineScope(SupervisorJob())
            try { block(scope) } finally { scope.cancel() }
        }
    }

    private fun downloads(scope: CoroutineScope, items: List<DownloadItem> = emptyList()): DownloadManager {
        val doc = DocStore(JsonStore(FakeFileSystem(), "/data/d.json".toPath(), DownloadsDoc.serializer(), DownloadsDoc()), scope)
        if (items.isNotEmpty()) doc.update { DownloadsDoc(items) }
        return DownloadManager(doc, HttpClient(engine), fs, dirs, scope, now = { 0L }, retries = 0)
    }

    private fun stream(server: String, url: String) = StreamOption("p", server, url, mapOf("Origin" to "o"), true,
        subtitles = listOf(SubtitleTrack("en", "English", "https://s/en.vtt", true)), skipTimes = listOf(SkipTime(SkipKind.Outro, 1312, 1413)))

    private fun done(mode: AudioMode = AudioMode.Sub) = DownloadItem(
        id = downloadIdOf(137822, 1, mode), animeId = 137822, episode = 1, title = "BLUE LOCK", mode = mode, url = "https://x",
        state = DownloadState.Done, playable = "index.m3u8", episodeTitle = "Dream",
        savedSubtitles = listOf(SavedSubtitle("en", "English", "sub-en.vtt", true)), skipTimes = listOf(SkipTime(SkipKind.Outro, 1, 2)),
    )

    @Test
    fun aSavedCopyAlwaysWinsAndNeedsNoNetwork() = realTime { scope ->
        val d = downloads(scope, listOf(done()))
        val r = PlaybackResolver(listOf(FakeSource(streams = listOf(stream("a", "https://good/1.m3u8")))), d, HttpClient(engine))
        val req = r.request(anime, 1, AudioMode.Sub)!!
        assertTrue(req.media.isLocal)
        assertTrue(req.media.url.endsWith("/index.m3u8"))
        assertEquals("Episode 1 · Dream", req.subtitle)
        assertEquals(listOf("en"), req.subtitles.map { it.language })
        assertTrue(req.subtitles.single().url.startsWith("file://"))
        assertEquals(1, req.skipTimes.size)
        assertTrue(asked.none { "good" in it }, "nothing was fetched")
    }

    @Test
    fun anotherAudioModeSavedIsBetterThanNothingWhenOffline() = realTime { scope ->
        val d = downloads(scope, listOf(done(AudioMode.Dub)))
        val r = PlaybackResolver(emptyList(), d, HttpClient(engine))
        assertEquals(AudioMode.Dub, r.request(anime, 1, AudioMode.Sub, offlineOnly = true)!!.mode)
        assertNull(r.request(anime, 2, AudioMode.Sub, offlineOnly = true))
    }

    @Test
    fun aDeadServerIsSkippedForTheNextOne() = realTime { scope ->
        val r = PlaybackResolver(
            listOf(FakeSource(streams = listOf(stream("dead", "https://bad/1.m3u8"), stream("alive", "https://good/2.m3u8")))),
            downloads(scope), HttpClient(engine),
        )
        val req = r.request(anime, 3, AudioMode.Sub, "Soccer")!!
        assertEquals("https://good/2.m3u8", req.media.url)
        assertEquals(mapOf("Origin" to "o"), req.media.headers)
        assertEquals("Episode 3 · Soccer", req.subtitle)
        assertEquals(137822, req.animeId)
        assertEquals(3, req.episode)
        assertEquals(1, req.skipTimes.size)
        assertEquals(listOf("https://bad/1.m3u8", "https://good/2.m3u8"), asked)
    }

    @Test
    fun noServerAnsweringIsNull() = realTime { scope ->
        val r = PlaybackResolver(listOf(FakeSource(streams = listOf(stream("a", "https://bad/1.m3u8")))), downloads(scope), HttpClient(engine))
        assertNull(r.request(anime, 1, AudioMode.Sub))
    }

    @Test
    fun aFailingSourceIsSkippedAndTheNextAnswers() = realTime { scope ->
        val eps = listOf(SourceEpisode(1, "Dream"), SourceEpisode(2, "Monster"))
        val r = PlaybackResolver(
            listOf(FakeSource("broken", emptyList(), fails = true), FakeSource("ok", listOf(stream("a", "https://good/1.m3u8")), eps)),
            downloads(scope), HttpClient(engine),
        )
        assertEquals(listOf("Dream", "Monster"), r.episodes(anime).map { it.title })
        assertEquals("https://good/1.m3u8", r.request(anime, 1, AudioMode.Sub)!!.media.url)
    }
}
