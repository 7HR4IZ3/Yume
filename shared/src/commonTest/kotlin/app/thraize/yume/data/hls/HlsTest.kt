package app.thraize.yume.data.hls

import app.thraize.yume.core.crypto.aes128CbcDecrypt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

class HlsTest {
    @Test
    fun resolvesEveryKindOfReference() {
        val base = "https://cdn.example/path/to/index.m3u8?token=1"
        assertEquals("https://cdn.example/path/to/seg1.ts", resolveUrl(base, "seg1.ts"))
        assertEquals("https://cdn.example/root.ts", resolveUrl(base, "/root.ts"))
        assertEquals("https://other.example/x.ts", resolveUrl(base, "//other.example/x.ts"))
        assertEquals("http://abs.example/x.ts", resolveUrl(base, "http://abs.example/x.ts"))
        assertEquals("https://cdn.example/seg.ts", resolveUrl("https://cdn.example", "seg.ts"))
    }

    @Test
    fun aMasterPlaylistListsItsVariants() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=1280x720,CODECS="a"
            720/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1920x1080
            https://cdn.example/1080.m3u8
        """.trimIndent()
        val p = parsePlaylist(master, "https://cdn.example/m/master.m3u8") as ParsedPlaylist.Master
        assertEquals(listOf(720, 1080), p.variants.map { it.height })
        assertEquals("https://cdn.example/m/720/index.m3u8", p.variants[0].url)
        assertEquals(1080, pickVariant(p.variants).height)
        assertEquals(720, pickVariant(p.variants, maxHeight = 800).height)
        assertEquals(720, pickVariant(p.variants, maxHeight = 480).height, "all too tall: the smallest one")
    }

    @Test
    fun aMasterOfOneQualityReadsBackWithOrWithoutItsOwnAudio() {
        val variant = HlsVariant("https://cdn.example/1080.m3u8?t=1", 1080, 2_000_000, "a")
        val audio = AudioRendition("a", "Japanese", "ja-JP", true, "https://cdn.example/ja.m3u8")
        val with = assertIs<ParsedPlaylist.Master>(parsePlaylist(localMaster(audio, variant, variant.url, audio.url), "https://x"))
        assertEquals(variant.url, with.variants.single().url)
        assertEquals(1080, with.variants.single().height)
        assertEquals(audio.url, with.audio.single().url)
        assertEquals(with.audio.single().groupId, with.variants.single().audioGroup)
        val without = assertIs<ParsedPlaylist.Master>(parsePlaylist(localMaster(null, variant, variant.url, null), "https://x"))
        assertEquals(variant.url, without.variants.single().url)
        assertNull(without.variants.single().audioGroup)
        assertTrue(without.audio.isEmpty())
    }

    @Test
    fun aPlainMediaPlaylistHasNoKeyAndKeepsDurations() {
        val text = "#EXTM3U\n#EXT-X-TARGETDURATION:13\n#EXT-X-MEDIA-SEQUENCE:1\n#EXTINF:4.004,\na.jpg\n#EXTINF:3.5,\nb.jpg\n#EXT-X-ENDLIST\n"
        val pl = (parsePlaylist(text, "https://h/p/x.m3u8") as ParsedPlaylist.Media).playlist
        assertEquals(2, pl.segments.size)
        assertEquals(7.504, pl.duration, 0.0001)
        assertTrue(pl.ended)
        assertNull(pl.segments[0].key)
        assertNull(pl.segments[0].iv)
        assertEquals("https://h/p/b.jpg", pl.segments[1].url)
    }

    @Test
    fun theIvIsTheNumberInTheSegmentNameNotThePlaylistPosition() {
        // Checked on real kwik segments: numbering has gaps (1, 5, 6...) and the IV follows the name.
        val text = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="mon.key"
            #EXT-X-MEDIA-SEQUENCE:1
            #EXTINF:10,
            https://v/segment-1-v1-a1.jpg
            #EXTINF:10,
            https://v/segment-5-v1-a1.jpg
            #EXTINF:10,
            https://v/other.jpg
        """.trimIndent()
        val segs = (parsePlaylist(text, "https://v/i.m3u8") as ParsedPlaylist.Media).playlist.segments
        assertEquals("https://v/mon.key", segs[0].key!!.uri)
        assertEquals(1, segs[0].iv!![15].toInt())
        assertEquals(5, segs[1].iv!![15].toInt())
        assertEquals(3, segs[2].iv!![15].toInt(), "no number in the name: media sequence (1) plus position (2)")
    }

    @Test
    fun anExplicitIvWins() {
        val text = "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"k\",IV=0x000102030405060708090a0b0c0d0e0f\n#EXTINF:1,\nsegment-9.ts\n"
        val seg = (parsePlaylist(text, "https://v/i.m3u8") as ParsedPlaylist.Media).playlist.segments.single()
        assertContentEquals(hex("000102030405060708090a0b0c0d0e0f"), seg.iv)
    }

    @Test
    fun badPlaylistsFailClearly() {
        assertFailsWith<HlsException> { parsePlaylist("<html>nope</html>", "https://v/") }
        assertFailsWith<HlsException> { parsePlaylist("#EXTM3U\n#EXT-X-TARGETDURATION:1\n", "https://v/") }
        assertFailsWith<HlsException> { parsePlaylist("#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"k\"\n#EXTINF:1,\na.ts", "https://v/") }
    }

    @Test
    fun theLocalPlaylistReferencesTheSavedFilesAndNoKey() {
        val text = "#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"k\"\n#EXT-X-TARGETDURATION:2\n#EXTINF:2.5,\na\n#EXTINF:1.0,\nb\n#EXT-X-ENDLIST\n"
        val pl = (parsePlaylist(text, "https://v/i.m3u8") as ParsedPlaylist.Media).playlist
        val local = localPlaylist(pl, listOf("seg-00001.ts", "seg-00002.ts"))
        assertTrue("#EXT-X-KEY" !in local)
        assertTrue("seg-00002.ts" in local && local.trimEnd().endsWith("#EXT-X-ENDLIST"))
        assertTrue("#EXT-X-TARGETDURATION:3" in local, "rounded up to cover the longest segment")
    }

    @Test
    fun aes128MatchesAnIndependentImplementation() {
        // Ciphertext made with `openssl enc -aes-128-cbc` for 40 bytes of "B", IV = 5.
        val key = hex("bbacdcc888b5be98cd206dcb8fabbd0d")
        val iv = ByteArray(16).also { it[15] = 5 }
        val ct = hex("b09f1b3eedef375b5c377619778569ea8ca87de4e008e47e4049911ede27022f8935456a0117ed0cac4f2c9a3d899ccc")
        assertContentEquals(ByteArray(40) { 'B'.code.toByte() }, aes128CbcDecrypt(key, iv, ct))
    }
}
