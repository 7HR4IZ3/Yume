package app.thraize.yume.data

import app.thraize.yume.core.player.Cue
import app.thraize.yume.domain.SubtitleTrack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SubtitleWrapperTest {
    private val master = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,AUDIO="a"
        low/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2000000,SUBTITLES="old"
        https://cdn.example/high.m3u8
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Japanese",URI="audio/ja.m3u8"
    """.trimIndent()

    @Test fun masterGetsAbsoluteAddressesAndTheSubtitleGroup() {
        val out = SubtitleWrapper.rewriteMaster(master, "https://host.example/path/master.m3u8")
        assertTrue("https://host.example/path/low/index.m3u8" in out)
        assertTrue("https://host.example/path/audio/ja.m3u8" in out)
        assertTrue("https://cdn.example/high.m3u8" in out)
        assertEquals(2, Regex("SUBTITLES=\"subs\"").findAll(out).count())
        assertTrue("SUBTITLES=\"old\"" !in out)
    }

    @Test fun renditionIsAddedOffByDefault() {
        val out = SubtitleWrapper.addSubtitleRendition("#EXTM3U\n#EXT-X-VERSION:4\nx", SubtitleTrack("en", "English", "u"), "http://127.0.0.1:1/sub.m3u8")
        val lines = out.lines()
        assertEquals("#EXTM3U", lines[0])
        assertTrue(lines[1].startsWith("#EXT-X-MEDIA:TYPE=SUBTITLES"))
        assertTrue("DEFAULT=NO,AUTOSELECT=NO" in lines[1])
    }

    @Test fun vttCarriesTheTimestampMapAndTheDelay() {
        val vtt = SubtitleWrapper.toVtt(listOf(Cue(1_500, 3_000, "A & B")), delayMs = 500, ptsTicks = 126_000)
        assertTrue("X-TIMESTAMP-MAP=MPEGTS:126000,LOCAL:00:00:00.000" in vtt)
        assertTrue("00:00:02.000 --> 00:00:03.500" in vtt)
        assertTrue("A &amp; B" in vtt)
    }

    @Test fun readsTheFirstVideoTimestampFromATransportStream() {
        // One TS packet: a video PES header with PTS = 900000 (10 s).
        val pts = 900_000L
        val packet = ByteArray(188) { 0xFF.toByte() }
        packet[0] = 0x47; packet[1] = 0x40; packet[2] = 0x11; packet[3] = 0x10
        val p = 4
        packet[p] = 0; packet[p + 1] = 0; packet[p + 2] = 1; packet[p + 3] = 0xE0.toByte()
        packet[p + 4] = 0; packet[p + 5] = 0; packet[p + 6] = 0x80.toByte(); packet[p + 7] = 0x80.toByte(); packet[p + 8] = 5
        packet[p + 9] = (0x21 or (((pts shr 30) and 7).toInt() shl 1)).toByte()
        packet[p + 10] = ((pts shr 22) and 0xFF).toByte()
        packet[p + 11] = ((((pts shr 15) and 0x7F).toInt() shl 1) or 1).toByte()
        packet[p + 12] = ((pts shr 7) and 0xFF).toByte()
        packet[p + 13] = (((pts and 0x7F).toInt() shl 1) or 1).toByte()
        val data = packet + packet.copyOf().also { it[1] = 0x00 } + packet
        assertEquals(900_000L, TsPts.firstVideoPts(data))
    }
}
