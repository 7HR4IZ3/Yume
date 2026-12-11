package app.thraize.yume

import app.thraize.yume.data.downloads.LocalMediaServer
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Runs the loopback server for real, on a real socket, and talks to it the way a player does. */
class LocalMediaServerTest {
    private val fs = FakeFileSystem()
    private val root = "/data/media".toPath()
    private val server = LocalMediaServer(fs, root)
    private val client = HttpClient()

    init {
        fs.createDirectories(root / "dl" / "a1-e1-sub")
        fs.write(root / "dl" / "a1-e1-sub" / "index.m3u8") { writeUtf8("#EXTM3U\n#EXT-X-ENDLIST\n") }
        fs.write(root / "dl" / "a1-e1-sub" / "seg-00001.ts") { write(ByteArray(1000) { (it % 256).toByte() }) }
        fs.write(root / "dl" / "a1-e1-sub" / "my file.vtt") { writeUtf8("WEBVTT\n") }
        fs.write("/data/secret.txt".toPath()) { writeUtf8("outside the root") }
    }

    @AfterTest
    fun stop() {
        server.stop()
        client.close()
    }

    @Test
    fun servesPlaylistsWithTheRightTypeOnALoopbackPort() = runBlocking {
        val url = server.urlFor(root / "dl" / "a1-e1-sub" / "index.m3u8")
        assertTrue(url.startsWith("http://127.0.0.1:"), url)
        val r = client.get(url)
        assertEquals(HttpStatusCode.OK, r.status)
        assertEquals("application/vnd.apple.mpegurl", r.headers[HttpHeaders.ContentType]?.substringBefore(';'))
        assertEquals("#EXTM3U\n#EXT-X-ENDLIST\n", r.bodyAsText())
        assertEquals("bytes", r.headers[HttpHeaders.AcceptRanges])
    }

    @Test
    fun servesWholeSegmentsAndByteRanges() = runBlocking {
        val url = server.urlFor(root / "dl" / "a1-e1-sub" / "seg-00001.ts")
        val whole = client.get(url)
        assertEquals("video/mp2t", whole.headers[HttpHeaders.ContentType])
        assertEquals(1000, whole.bodyAsBytes().size)

        val part = client.get(url) { header(HttpHeaders.Range, "bytes=100-199") }
        assertEquals(HttpStatusCode.PartialContent, part.status)
        assertEquals("bytes 100-199/1000", part.headers[HttpHeaders.ContentRange])
        assertContentEquals(ByteArray(100) { ((it + 100) % 256).toByte() }, part.bodyAsBytes())

        val tail = client.get(url) { header(HttpHeaders.Range, "bytes=-50") }
        assertEquals("bytes 950-999/1000", tail.headers[HttpHeaders.ContentRange])
    }

    @Test
    fun namesWithSpacesAreEncodedAndStillFound() = runBlocking {
        val url = server.urlFor(root / "dl" / "a1-e1-sub" / "my file.vtt")
        assertTrue("my%20file.vtt" in url, url)
        assertEquals("WEBVTT\n", client.get(url).bodyAsText())
    }

    @Test
    fun missingFilesAndEscapesFromTheRootAreNotFound() = runBlocking {
        val base = server.baseUrl()
        assertEquals(HttpStatusCode.NotFound, client.get("$base/dl/nope/index.m3u8").status)
        assertEquals(HttpStatusCode.NotFound, client.get("$base/dl/a1-e1-sub/missing.ts").status)
        // `..` never reaches the file system: the client normalises it, and the server also refuses it outright.
        assertEquals(HttpStatusCode.NotFound, client.get("$base/dl/%2e%2e/%2e%2e/secret.txt").status)
        assertEquals(HttpStatusCode.NotFound, client.get("$base/secret.txt").status)
    }

    @Test
    fun theSamePortServesEveryRequest() = runBlocking {
        val a = server.baseUrl()
        val b = server.baseUrl()
        assertEquals(a, b)
    }
}
