package app.thraize.yume.core.player

import app.thraize.yume.core.storage.fileUrl
import app.thraize.yume.core.storage.pathOfFileUrl
import app.thraize.yume.domain.SkipKind
import app.thraize.yume.domain.SkipTime
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VttTest {
    @Test
    fun readsTheRealMiruroFormat() {
        val vtt = "WEBVTT\n\n00:27.920 --> 00:29.920\nIf we win this, we go to nationals!\n\n00:38.970 --> 00:41.270\nThis is our last chance!\nWe're counting on you!\n\n00:43.890 --> 00:44.980\nthe day <i>before</i> the game.\n"
        val cues = parseVtt(vtt)
        assertEquals(3, cues.size)
        assertEquals(27_920, cues[0].startMs)
        assertEquals(29_920, cues[0].endMs)
        assertEquals("This is our last chance!\nWe're counting on you!", cues[1].text)
        assertEquals("the day before the game.", cues[2].text, "inline tags are dropped")
    }

    @Test
    fun toleratesHoursSettingsIdentifiersNotesBomAndCrlf() {
        val vtt = "﻿WEBVTT - title\r\n\r\nNOTE a comment\r\nwith --> an arrow in it\r\n\r\nSTYLE\r\n::cue { color: red }\r\n\r\ncue-1\r\n01:02:03.500 --> 01:02:05.000 align:start position:10%\r\n<i>Italic line</i>\r\n\r\n00:01,250 --> 00:02,000\r\nComma time &amp; entity\r\n"
        val cues = parseVtt(vtt)
        assertEquals(2, cues.size, cues.toString())
        // The NOTE block's "-->" has no valid times and is skipped.
        assertEquals(1_250, cues[0].startMs)
        assertEquals("Comma time & entity", cues[0].text)
        assertEquals(3_723_500, cues[1].startMs)
        assertTrue(cues[1].italic)
        assertEquals("Italic line", cues[1].text)
    }

    @Test
    fun malformedCuesAreSkippedAndOrderIsRestored() {
        val vtt = "WEBVTT\n\n00:05.000 --> 00:06.000\nsecond\n\nnot a time --> nope\nbroken\n\n00:09.000 --> 00:08.000\nends before it starts\n\n00:01.000 --> 00:02.000\nfirst\n"
        assertEquals(listOf("first", "second"), parseVtt(vtt).map { it.text })
        assertTrue(parseVtt("").isEmpty())
        assertTrue(parseVtt("<html>not vtt</html>").isEmpty())
    }

    @Test
    fun theActiveCueIsTheOneShowingAtThatMoment() {
        val cues = parseVtt("WEBVTT\n\n00:01.000 --> 00:03.000\nA\n\n00:02.000 --> 00:02.500\nB\n\n00:10.000 --> 00:12.000\nC\n")
        assertNull(activeCue(cues, 500), "before the first")
        assertEquals("A", activeCue(cues, 1_000)!!.text, "a cue starts at its start time")
        assertEquals("B", activeCue(cues, 2_200)!!.text, "the later one wins while both show")
        assertEquals("A", activeCue(cues, 2_700)!!.text, "the long cue is still on after the short one ended")
        assertNull(activeCue(cues, 3_000), "a cue ends at its end time")
        assertNull(activeCue(cues, 5_000))
        assertEquals("C", activeCue(cues, 11_999)!!.text)
        assertNull(activeCue(emptyList(), 0))
    }
}

class PlayerLogicTest {
    @Test
    fun tapZonesSplitTheScreen() {
        assertEquals(TapZone.Back, tapZone(10f, 1000f))
        assertEquals(TapZone.Center, tapZone(500f, 1000f))
        assertEquals(TapZone.Forward, tapZone(900f, 1000f))
        assertEquals(TapZone.Center, tapZone(5f, 0f))
    }

    @Test
    fun seekingStaysInsideTheEpisode() {
        assertEquals(60_000, seekTarget(50_000, 10_000, 1_400_000))
        assertEquals(0, seekTarget(4_000, -10_000, 1_400_000))
        assertEquals(1_400_000, seekTarget(1_395_000, 10_000, 1_400_000))
        assertEquals(110_000, seekTarget(100_000, 10_000, 0), "unknown duration: no upper limit")
    }

    @Test
    fun theSkipButtonShowsInsideTheStretchAndOnlyWhenEnabled() {
        val outro = SkipTime(SkipKind.Outro, 1312, 1413)
        val intro = SkipTime(SkipKind.Intro, 90, 180)
        val all = listOf(intro, outro)
        assertNull(activeSkip(all, 10.0, intro = true, outro = true))
        assertEquals(intro, activeSkip(all, 89.5, true, true), "offered a second early")
        assertEquals(intro, activeSkip(all, 120.0, true, true))
        assertNull(activeSkip(all, 179.5, true, true), "gone just before it ends")
        assertEquals(outro, activeSkip(all, 1400.0, true, true))
        assertNull(activeSkip(all, 120.0, intro = false, outro = true), "intro skipping is off")
        assertNull(activeSkip(all, 1400.0, intro = true, outro = false))
        assertNull(activeSkip(listOf(SkipTime(SkipKind.Other, 0, 100)), 50.0, true, true))
        assertEquals("Skip outro", SkipKind.Outro.buttonLabel())
    }

    @Test
    fun progressIsSavedEveryFiveSecondsOfMovement() {
        assertEquals(false, shouldSaveProgress(10_000, 12_000))
        assertEquals(true, shouldSaveProgress(10_000, 15_000))
        assertEquals(true, shouldSaveProgress(30_000, 20_000), "also after seeking back")
    }

    @Test
    fun nextEpisodeSkipsGapsAndStopsAtTheEnd() {
        assertEquals(3, nextEpisode(1, listOf(1, 3, 4)))
        assertNull(nextEpisode(4, listOf(1, 3, 4)))
        assertEquals(2, nextEpisode(0, listOf(2, 1).sorted().drop(1)))
    }

    @Test
    fun speedStepsUpTheLadderAndWraps() {
        val ladder = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        assertEquals(1.25f, nextSpeed(1f, ladder))
        assertEquals(0.5f, nextSpeed(2f, ladder))
        assertEquals(1f, nextSpeed(0.9f, ladder))
    }
}

class FileUrlTest {
    @Test
    fun spacesAndOddCharactersAreEncodedAndRoundTrip() {
        val p = "/var/mobile/Library/Application Support/media/dl/a1-e1-sub/index.m3u8".toPath()
        val url = fileUrl(p)
        assertEquals("file:///var/mobile/Library/Application%20Support/media/dl/a1-e1-sub/index.m3u8", url)
        assertEquals(p.toString(), pathOfFileUrl(url))
        val odd = "/d/50% off #1 é.mp4".toPath()
        assertTrue(' ' !in fileUrl(odd) && '#' !in fileUrl(odd) && "é" !in fileUrl(odd))
        assertEquals(odd.toString(), pathOfFileUrl(fileUrl(odd)))
    }
}
