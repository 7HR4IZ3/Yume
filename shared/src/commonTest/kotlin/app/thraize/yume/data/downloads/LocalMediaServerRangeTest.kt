package app.thraize.yume.data.downloads

import io.ktor.http.ContentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LocalMediaServerRangeTest {
    private val size = 10_000L

    @Test
    fun parsesTheRangeFormsPlayersSend() {
        assertEquals(0L to 99L, LocalMediaServer.parseRange("bytes=0-99", size))
        assertEquals(500L to 9_999L, LocalMediaServer.parseRange("bytes=500-", size))
        assertEquals(9_900L to 9_999L, LocalMediaServer.parseRange("bytes=-100", size))
        assertEquals(0L to 9_999L, LocalMediaServer.parseRange("bytes=0-99999", size), "past the end is clamped")
    }

    @Test
    fun unusableRangesFallBackToTheWholeFile() {
        assertNull(LocalMediaServer.parseRange(null, size))
        assertNull(LocalMediaServer.parseRange("bytes=20000-", size), "starts past the end")
        assertNull(LocalMediaServer.parseRange("bytes=0-1,5-9", size), "several ranges")
        assertNull(LocalMediaServer.parseRange("items=0-1", size))
        assertNull(LocalMediaServer.parseRange("bytes=abc-", size))
    }

    @Test
    fun aHugeOpenEndedRequestIsAnsweredInBoundedChunks() {
        val big = 500L * 1024 * 1024
        val (from, to) = LocalMediaServer.parseRange("bytes=0-", big)!!
        assertEquals(0L, from)
        assertEquals(LocalMediaServer.MAX_CHUNK - 1, to)
    }

    @Test
    fun contentTypesMatchWhatAvPlayerExpects() {
        assertEquals(ContentType("application", "vnd.apple.mpegurl"), LocalMediaServer.contentTypeOf("index.m3u8"))
        assertEquals(ContentType("video", "mp2t"), LocalMediaServer.contentTypeOf("seg-00001.ts"))
        assertEquals(ContentType("text", "vtt"), LocalMediaServer.contentTypeOf("sub-0-en.vtt"))
        assertEquals(ContentType("video", "mp4"), LocalMediaServer.contentTypeOf("video.MP4"))
        assertEquals(ContentType.Application.OctetStream, LocalMediaServer.contentTypeOf("x.bin"))
    }
}
