package app.thraize.yume.core.player

import app.thraize.yume.data.hls.ParsedPlaylist
import app.thraize.yume.data.hls.parsePlaylist
import app.thraize.yume.domain.MediaSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class ChosenStreamTest {
    private fun master(text: String) = parsePlaylist(text.trimIndent(), "https://cdn.example/a/master.m3u8") as ParsedPlaylist.Master

    private val dubs = master(
        """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="hi",NAME="English (United States)",LANGUAGE="en-US",DEFAULT=NO,URI="en.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="hi",NAME="Spanish (Spain, Español Castellano - Spanish Spain)",LANGUAGE="es-ES",DEFAULT=NO,URI="es.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="hi",NAME="Spanish (Latin America, Español Latino - Spanish Latin America)",LANGUAGE="es-419",DEFAULT=NO,URI="es-419.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="hi",NAME="Japanese",LANGUAGE="ja-JP",DEFAULT=YES,URI="ja.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="lo",NAME="English (United States)",LANGUAGE="en-US",DEFAULT=NO,URI="lo-en.m3u8"
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="lo",NAME="Japanese",LANGUAGE="ja-JP",DEFAULT=YES,URI="lo-ja.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=854x480,AUDIO="lo"
        480.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080,AUDIO="hi"
        1080.m3u8
        """,
    )

    @Test
    fun startsWithTheBestPictureInTheWantedLanguage() {
        val s = ChosenStream.of(MediaSpec("https://x"), dubs, "en")
        assertEquals(1080, s.variant.height)
        assertEquals("https://cdn.example/a/en.m3u8", s.audio?.url)
        assertEquals("https://cdn.example/a/ja.m3u8", ChosenStream.of(MediaSpec("https://x"), dubs, "ko").audio?.url, "the default when it has none")
        val given = parsePlaylist(s.playlist, "") as ParsedPlaylist.Master
        assertEquals(listOf("https://cdn.example/a/1080.m3u8"), given.variants.map { it.url })
        assertEquals(listOf("https://cdn.example/a/en.m3u8"), given.audio.map { it.url })
    }

    @Test
    fun anotherQualityKeepsTheLanguage() {
        val s = ChosenStream.of(MediaSpec("https://x"), dubs, "en").with(480)
        assertEquals(480, s.variant.height)
        assertEquals("https://cdn.example/a/lo-en.m3u8", s.audio?.url)
        assertSame(s.variant, s.with(480).variant, "nothing to open again")
        assertEquals("https://cdn.example/a/en.m3u8", s.with(null).audio?.url)
    }

    @Test
    fun languagesAreNamedShortlyAndToldApart() {
        val s = ChosenStream.of(MediaSpec("https://x"), dubs, "ja")
        assertEquals(listOf("English", "Spanish Spain", "Spanish Latin America", "Japanese"), s.audioTracks().map { it.label })
        assertEquals(listOf("en", "es", "es", "ja"), s.audioTracks().map { it.language })
    }

    @Test
    fun aStreamWithItsSoundInThePictureHasNoTracksToChoose() {
        val s = ChosenStream.of(MediaSpec("https://x"), master("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1,RESOLUTION=1280x720\n720.m3u8"), "ja")
        assertNull(s.audio)
        assertEquals(emptyList(), s.audioTracks())
    }
}
