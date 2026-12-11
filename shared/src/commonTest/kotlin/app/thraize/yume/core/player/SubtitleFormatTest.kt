package app.thraize.yume.core.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SubtitleFormatTest {
    private val ass = """
        [Script Info]
        Title: test

        [Events]
        Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
        Dialogue: 0,0:00:12.34,0:00:15.00,Default,,0,0,0,,{\i1}Hello, world{\i0}\NSecond line
        Dialogue: 0,0:00:16.00,0:00:18.50,Default,,0,0,0,,{\pos(100,200)}Sign text
        Dialogue: 0,0:00:20.00,0:00:19.00,Default,,0,0,0,,Backwards
        Dialogue: 0,1:02:03.05,1:02:04.00,Default,,0,0,0,,Late, with commas, kept
    """.trimIndent()

    @Test fun readsSpokenLinesFromAss() {
        val cues = parseSubtitles(ass)
        assertEquals(2, cues.size)
        assertEquals(12_340, cues[0].startMs)
        assertEquals(15_000, cues[0].endMs)
        assertEquals("Hello, world\nSecond line", cues[0].text)
        assertEquals(3_723_050, cues[1].startMs)
        assertEquals("Late, with commas, kept", cues[1].text)
    }

    @Test fun stillReadsWebVttAndSrt() {
        val vtt = "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nHi\n"
        val srt = "1\n00:00:01,000 --> 00:00:02,000\nHi\n"
        assertEquals("Hi", parseSubtitles(vtt).single().text)
        assertEquals("Hi", parseSubtitles(srt).single().text)
        assertTrue(parseSubtitles("").isEmpty())
    }
}
