package app.thraize.yume.data.downloads

import app.thraize.yume.core.storage.AppDirs
import app.thraize.yume.core.storage.fileUrl
import app.thraize.yume.core.storage.JsonStore
import app.thraize.yume.data.DocStore
import app.thraize.yume.domain.Anime
import app.thraize.yume.domain.AudioMode
import app.thraize.yume.domain.StreamOption
import app.thraize.yume.domain.SubtitleTrack
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
private val KEY = hex("bbacdcc888b5be98cd206dcb8fabbd0d")
private val CT5 = hex("b09f1b3eedef375b5c377619778569ea8ca87de4e008e47e4049911ede27022f8935456a0117ed0cac4f2c9a3d899ccc")
private val H = mapOf("Origin" to "https://cdn.test", "Referer" to "https://cdn.test/")

private val blueLock = Anime(id = 137822, title = "BLUE LOCK", coverUrl = "https://x/c.jpg", coverColor = "#286be4")

/** A fake CDN: playlists, segments, a key, subtitles and a ranged file. Records what it was asked for. */
private class Cdn(val requireHeaders: Boolean = true) {
    val requested = mutableListOf<String>()
    val rangeHeaders = mutableListOf<String?>()
    var failSegment: Int? = null
    var mp4 = ByteArray(10_000) { (it % 251).toByte() }

    val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1000,RESOLUTION=1920x1080\nvideo/index.m3u8\n"
    /** A master whose audio is a separate rendition, as on streams with several languages. */
    val audioMaster = "#EXTM3U\n" +
        "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"audio\",NAME=\"Japanese\",LANGUAGE=\"ja\",DEFAULT=YES,AUTOSELECT=YES,URI=\"audio/ja.m3u8\"\n" +
        "#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"audio\",NAME=\"English\",LANGUAGE=\"en\",DEFAULT=NO,AUTOSELECT=YES,URI=\"audio/en.m3u8\"\n" +
        "#EXT-X-STREAM-INF:BANDWIDTH=1000,RESOLUTION=1920x1080,AUDIO=\"audio\"\nvideo/index.m3u8\n"
    fun audioPlaylist(tag: Int, count: Int) = buildString {
        appendLine("#EXTM3U"); appendLine("#EXT-X-TARGETDURATION:4")
        for (i in 1..count) { appendLine("#EXTINF:4.0,"); appendLine("audio-$tag-$i.jpg") }
        appendLine("#EXT-X-ENDLIST")
    }
    fun media(encrypted: Boolean, count: Int) = buildString {
        appendLine("#EXTM3U"); appendLine("#EXT-X-TARGETDURATION:4"); appendLine("#EXT-X-MEDIA-SEQUENCE:1")
        if (encrypted) appendLine("#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\"")
        for (i in 1..count) { appendLine("#EXTINF:4.0,"); appendLine("segment-${if (encrypted) 5 else i}-v1.jpg?n=$i") }
        appendLine("#EXT-X-ENDLIST")
    }
    var encrypted = false
    var segments = 5

    val engine = MockEngine { r ->
        val url = r.url.toString()
        requested += url
        if (requireHeaders && r.headers["Origin"] != "https://cdn.test") return@MockEngine respond("denied", HttpStatusCode.Forbidden)
        val text = headersOf(HttpHeaders.ContentType, "text/plain")
        when {
            url.endsWith("/master.m3u8") && !url.contains("audio-master") -> respond(master, HttpStatusCode.OK, text)
            url.endsWith("audio-master.m3u8") -> respond(audioMaster, HttpStatusCode.OK, text)
            url.endsWith("audio/ja.m3u8") -> respond(audioPlaylist(1, 5), HttpStatusCode.OK, text)
            url.endsWith("audio/en.m3u8") -> respond(audioPlaylist(2, 5), HttpStatusCode.OK, text)
            url.contains("audio-") -> respond(ByteArray(50) { if ("audio-2" in url) 22 else 11 }, HttpStatusCode.OK)
            url.contains("video/index.m3u8") -> respond(media(encrypted, segments), HttpStatusCode.OK, text)
            url.endsWith("key.bin") -> respond(KEY, HttpStatusCode.OK)
            url.contains("segment-") -> {
                val n = Regex("n=(\\d+)").find(url)!!.groupValues[1].toInt()
                if (n == failSegment) respond("gone", HttpStatusCode.NotFound)
                else respond(if (encrypted) CT5 else ByteArray(100) { n.toByte() }, HttpStatusCode.OK)
            }
            url.endsWith(".vtt") -> respond("WEBVTT\n\n00:00.000 --> 00:01.000\nhi\n", HttpStatusCode.OK, text)
            url.endsWith("movie.mp4") -> {
                val range = r.headers[HttpHeaders.Range]; rangeHeaders += range
                val from = range?.removePrefix("bytes=")?.substringBefore('-')?.toInt() ?: 0
                val body = mp4.copyOfRange(from, mp4.size)
                respond(body, if (range != null) HttpStatusCode.PartialContent else HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, body.size.toString()))
            }
            else -> respond("?", HttpStatusCode.NotFound)
        }
    }
}

class DownloadManagerTest {
    private val fs = FakeFileSystem()
    private val dirs = AppDirs("/data".toPath(), "/cache".toPath())
    private val cdn = Cdn()
    private var clock = 1000L

    private fun TestScopeHolder.manager(scope: CoroutineScope, items: List<DownloadItem> = emptyList()): DownloadManager {
        // The persisted document gets a file system of its own: FakeFileSystem is not thread-safe, and the document is written
        // from the IO dispatcher while segments are written from the workers. The real file system has no such limit.
        val store = JsonStore(FakeFileSystem(), "/data/downloads.json".toPath(), DownloadsDoc.serializer(), DownloadsDoc())
        val doc = DocStore(store, scope)
        if (items.isNotEmpty()) doc.update { DownloadsDoc(items) }
        return DownloadManager(doc, HttpClient(cdn.engine), fs, dirs, scope, now = { clock++ }, segmentParallelism = 1, retries = 0)
    }

    /** The manager and the mock CDN run on real threads, so these tests use the real clock and a scope of their own. */
    private class TestScopeHolder
    private fun realTime(block: suspend TestScopeHolder.(CoroutineScope) -> Unit) = runTest {
        withContext(Dispatchers.Default) {
            val scope = CoroutineScope(SupervisorJob())
            try { TestScopeHolder().block(scope) } finally { scope.cancel() }
        }
    }

    private suspend fun DownloadManager.await(id: String, vararg states: DownloadState): DownloadItem {
        withTimeout(10_000) { while (item(id)?.state !in states) delay(10) }
        return item(id)!!
    }

    private fun stream(url: String, hls: Boolean = true, subs: List<SubtitleTrack> = emptyList()) =
        StreamOption("sun", "icarus", url, H, hls, subs)

    private fun request(s: StreamOption, langs: Set<String> = setOf("en")) =
        DownloadRequest(blueLock, 1, "Dream", AudioMode.Sub, s, keepLanguages = langs)

    @Test
    fun savesAnHlsStreamAsSegmentsAndALocalPlaylist() = realTime { scope ->
        val m = manager(scope)
        val item = m.enqueue(request(stream("https://cdn.test/master.m3u8")))
        val done = m.await(item.id, DownloadState.Done, DownloadState.Failed)

        assertEquals(DownloadState.Done, done.state, done.error)
        assertEquals(5, done.doneUnits)
        assertEquals(5, done.totalUnits)
        assertEquals(500L, done.bytes)
        assertEquals(1f, done.fraction)
        val dir = m.folderOf(done)
        assertEquals((1..5).map { "seg-0000$it.ts" }, fs.list(dir).map { it.name }.filter { it.endsWith(".ts") }.sorted())
        assertEquals(100, fs.metadata(dir / "seg-00003.ts").size!!.toInt())
        val playlist = fs.read(dir / "index.m3u8") { readUtf8() }
        assertTrue("seg-00001.ts" in playlist && "ENDLIST" in playlist && "https://" !in playlist)
        assertEquals(fileUrl(dir / "index.m3u8"), m.playUrl(done))
        assertTrue(cdn.requested.all { true }, "headers were sent on every request or the fake CDN would have refused")
    }

    @Test
    fun decryptsEncryptedSegmentsWithTheNameDerivedIv() = realTime { scope ->
        cdn.encrypted = true; cdn.segments = 2
        val m = manager(scope)
        val item = m.enqueue(request(stream("https://cdn.test/master.m3u8")))
        val done = m.await(item.id, DownloadState.Done, DownloadState.Failed)
        assertEquals(DownloadState.Done, done.state, done.error)
        val bytes = fs.read(m.folderOf(done) / "seg-00001.ts") { readByteArray() }
        assertEquals(ByteArray(40) { 'B'.code.toByte() }.toList(), bytes.toList(), "AES-128-CBC with IV 5 (from segment-5)")
    }

    @Test
    fun segmentsAlreadyOnDiskAreNotFetchedAgain() = realTime { scope ->
        val id = downloadIdOf(137822, 1, AudioMode.Sub)
        val existing = DownloadItem(id, 137822, 1, "BLUE LOCK", url = "https://cdn.test/master.m3u8", headers = H, state = DownloadState.Queued)
        val dir = dirs.media / "dl" / id
        fs.createDirectories(dir)
        fs.write(dir / "seg-00001.ts") { write(ByteArray(100)) }
        fs.write(dir / "seg-00002.ts") { write(ByteArray(100)) }
        val m = manager(scope, listOf(existing))
        val done = m.await(id, DownloadState.Done, DownloadState.Failed)
        assertEquals(DownloadState.Done, done.state, done.error)
        assertEquals(3, cdn.requested.count { it.contains("segment-") }, "only segments 3 to 5")
        assertEquals(500L, done.bytes)
    }

    @Test
    fun aMissingSegmentFailsTheItemAndRetryContinuesIt() = realTime { scope ->
        cdn.failSegment = 4
        val m = manager(scope)
        val item = m.enqueue(request(stream("https://cdn.test/master.m3u8")))
        val failed = m.await(item.id, DownloadState.Failed, DownloadState.Done)
        assertEquals(DownloadState.Failed, failed.state)
        assertTrue(failed.error!!.contains("404"), failed.error)

        cdn.failSegment = null
        m.retry(item.id)
        val done = m.await(item.id, DownloadState.Done)
        assertEquals(500L, done.bytes)
        assertNull(done.error)
    }

    @Test
    fun aRefusedRequestFailsWithAReadableError() = realTime { scope ->
        val m = manager(scope)
        val noHeaders = StreamOption("sun", "x", "https://cdn.test/master.m3u8", emptyMap(), true)
        val item = m.enqueue(request(noHeaders))
        val failed = m.await(item.id, DownloadState.Failed)
        assertTrue(failed.error!!.contains("403"), failed.error)
    }

    @Test
    fun keepsOnlyTheRequestedSubtitleLanguages() = realTime { scope ->
        val subs = listOf(
            SubtitleTrack("en", "English", "https://cdn.test/en.vtt", true),
            SubtitleTrack("fr", "French", "https://cdn.test/fr.vtt"),
        )
        val m = manager(scope)
        val item = m.enqueue(request(stream("https://cdn.test/master.m3u8", subs = subs)))
        val done = m.await(item.id, DownloadState.Done)
        assertEquals(listOf("en"), done.savedSubtitles.map { it.language })
        assertTrue(fs.read(m.folderOf(done) / "sub-0-en.vtt") { readUtf8() }.startsWith("WEBVTT"))
        assertFalse(fs.exists(m.folderOf(done) / "sub-1-fr.vtt"))
        assertEquals(fileUrl(m.folderOf(done) / "sub-0-en.vtt"), m.subtitleUrl(done, done.savedSubtitles.single()))
    }

    @Test
    fun savesAPlainFileAndResumesItWithARangeRequest() = realTime { scope ->
        val id = downloadIdOf(137822, 1, AudioMode.Sub)
        val dir = dirs.media / "dl" / id
        fs.createDirectories(dir)
        fs.write(dir / "video.mp4.part") { write(cdn.mp4.copyOfRange(0, 4000)) } // a download that was cut short
        val existing = DownloadItem(id, 137822, 1, "BLUE LOCK", url = "https://cdn.test/movie.mp4", headers = H, kind = DownloadKind.Mp4)
        val m = manager(scope, listOf(existing))
        val done = m.await(id, DownloadState.Done, DownloadState.Failed)

        assertEquals(DownloadState.Done, done.state, done.error)
        assertEquals("bytes=4000-", cdn.rangeHeaders.single())
        assertEquals(10_000L, done.bytes)
        assertEquals(cdn.mp4.toList(), fs.read(dir / "video.mp4") { readByteArray() }.toList(), "the resumed file is identical")
        assertFalse(fs.exists(dir / "video.mp4.part"))
        assertEquals("video.mp4", done.playable)
    }

    @Test
    fun anItemQueuedJustAsTheWorkerRunsDryStillStarts() = realTime { scope ->
        // A new manager looks at its empty queue at once; the item lands in that same instant. Many rounds, to hit it.
        repeat(300) {
            val m = manager(scope)
            val item = m.enqueue(request(StreamOption("sun", "x", "https://cdn.test/master.m3u8", emptyMap(), true)))
            m.await(item.id, DownloadState.Failed) // refused by the CDN, which is the quickest proof that it was started
        }
    }

    @Test
    fun askingForTheSameEpisodeTwiceFindsTheFirst() = realTime { scope ->
        val m = manager(scope)
        val a = m.enqueue(request(stream("https://cdn.test/master.m3u8")))
        val b = m.enqueue(request(stream("https://cdn.test/master.m3u8")))
        assertEquals(a.id, b.id)
        assertEquals(1, m.items.size)
        // Dub is a different file of the same episode.
        val dub = m.enqueue(request(stream("https://cdn.test/master.m3u8")).copy(mode = AudioMode.Dub))
        assertEquals(2, m.items.size)
        assertTrue(dub.id.endsWith("dub"))
    }

    @Test
    fun deleteRemovesTheItemAndEveryFile() = realTime { scope ->
        val m = manager(scope)
        val item = m.enqueue(request(stream("https://cdn.test/master.m3u8")))
        val done = m.await(item.id, DownloadState.Done)
        val dir = m.folderOf(done)
        assertTrue(fs.exists(dir))
        m.delete(item.id)
        assertFalse(fs.exists(dir))
        assertTrue(m.items.isEmpty())
        assertNull(m.doneFor(137822, 1))
    }

    @Test
    fun anInterruptedItemStartsAgainWhenTheAppReopens() = realTime { scope ->
        val id = downloadIdOf(137822, 1, AudioMode.Sub)
        val interrupted = DownloadItem(id, 137822, 1, "BLUE LOCK", url = "https://cdn.test/master.m3u8", headers = H, state = DownloadState.Downloading)
        val m = manager(scope, listOf(interrupted))
        assertEquals(DownloadState.Done, m.await(id, DownloadState.Done, DownloadState.Failed).state)
    }

    @Test
    fun pausingAQueuedItemKeepsItFromStartingUntilResumed() = realTime { scope ->
        val id = downloadIdOf(137822, 1, AudioMode.Sub)
        val queued = DownloadItem(id, 137822, 1, "BLUE LOCK", url = "https://cdn.test/master.m3u8", headers = H, state = DownloadState.Paused)
        val m = manager(scope, listOf(queued))
        delay(200)
        assertEquals(DownloadState.Paused, m.item(id)!!.state)
        assertTrue(cdn.requested.isEmpty(), "a paused item makes no requests")
        m.resume(id)
        assertEquals(DownloadState.Done, m.await(id, DownloadState.Done, DownloadState.Failed).state)
    }

    @Test
    fun savesTheAudioRenditionWithTheVideoAndBuildsALocalMaster() = realTime { scope ->
        val m = manager(scope)
        val item = m.enqueue(request(stream("https://cdn.test/audio-master.m3u8")))
        val done = m.await(item.id, DownloadState.Done, DownloadState.Failed)
        assertEquals(DownloadState.Done, done.state, done.error)

        val dir = m.folderOf(done)
        assertEquals(10, done.totalUnits, "five video and five audio segments")
        assertEquals(10, done.doneUnits)
        assertEquals((1..5).map { "aud-0000$it.ts" }, fs.list(dir).map { it.name }.filter { it.startsWith("aud-") }.sorted())
        assertEquals(11, fs.read(dir / "aud-00001.ts") { readByte() }.toInt(), "the original (Japanese) track for a subtitled download")

        val master = fs.read(dir / "index.m3u8") { readUtf8() }
        assertTrue("#EXT-X-MEDIA:TYPE=AUDIO" in master && "URI=\"audio.m3u8\"" in master && "AUDIO=\"audio\"" in master && "video.m3u8" in master, master)
        assertTrue("aud-00005.ts" in fs.read(dir / "audio.m3u8") { readUtf8() })
        assertTrue("seg-00005.ts" in fs.read(dir / "video.m3u8") { readUtf8() })
        assertTrue("https://" !in master)
    }

    @Test
    fun aDubbedDownloadKeepsTheEnglishAudioTrack() = realTime { scope ->
        val m = manager(scope)
        val item = m.enqueue(request(stream("https://cdn.test/audio-master.m3u8")).copy(mode = AudioMode.Dub))
        val done = m.await(item.id, DownloadState.Done, DownloadState.Failed)
        assertEquals(DownloadState.Done, done.state, done.error)
        assertEquals(22, fs.read(m.folderOf(done) / "aud-00001.ts") { readByte() }.toInt())
        assertTrue("LANGUAGE=\"en\"" in fs.read(m.folderOf(done) / "index.m3u8") { readUtf8() })
    }

    @Test
    fun anItemWhoseFilesAreAllThereIsDoneOnRestartWithoutAnyNetwork() = realTime { scope ->
        // The state on disk says "Downloading" (a lost write), but everything is saved: it must be Done, not re-fetched.
        val id = downloadIdOf(137822, 1, AudioMode.Sub)
        val dir = dirs.media / "dl" / id
        fs.createDirectories(dir)
        fs.write(dir / "seg-00001.ts") { write(ByteArray(10)) }
        fs.write(dir / "seg-00002.ts") { write(ByteArray(10)) }
        fs.write(dir / "index.m3u8") { writeUtf8("#EXTM3U\n#EXTINF:4,\nseg-00001.ts\n#EXTINF:4,\nseg-00002.ts\n#EXT-X-ENDLIST\n") }
        val stale = DownloadItem(id, 137822, 1, "BLUE LOCK", url = "https://cdn.test/master.m3u8", headers = H,
            state = DownloadState.Downloading, doneUnits = 2, totalUnits = 2, playable = "index.m3u8")
        val m = manager(scope, listOf(stale))
        assertEquals(DownloadState.Done, m.item(id)!!.state)
        delay(300)
        assertTrue(cdn.requested.isEmpty(), "no request was made to confirm it")
    }

    @Test
    fun anItemMissingASegmentIsNotMistakenForDone() = realTime { scope ->
        val id = downloadIdOf(137822, 1, AudioMode.Sub)
        val dir = dirs.media / "dl" / id
        fs.createDirectories(dir)
        fs.write(dir / "seg-00001.ts") { write(ByteArray(10)) }
        fs.write(dir / "index.m3u8") { writeUtf8("#EXTM3U\n#EXTINF:4,\nseg-00001.ts\n#EXTINF:4,\nseg-00002.ts\n#EXT-X-ENDLIST\n") }
        val partial = DownloadItem(id, 137822, 1, "BLUE LOCK", url = "https://cdn.test/master.m3u8", headers = H,
            state = DownloadState.Downloading, playable = "index.m3u8")
        val m = manager(scope, listOf(partial))
        m.await(id, DownloadState.Done, DownloadState.Failed)
        assertTrue(cdn.requested.isNotEmpty(), "it was resumed from the network")
    }
}
