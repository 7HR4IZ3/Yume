package app.thraize.yume.core

import androidx.compose.ui.graphics.toArgb
import app.thraize.yume.core.util.nextSeason
import app.thraize.yume.core.util.parseHexColor
import app.thraize.yume.core.util.seasonOfMonth
import app.thraize.yume.core.util.seasonYearOf
import app.thraize.yume.domain.Season
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SeasonTest {
    @Test
    fun monthsMapToSeasons() {
        assertEquals(listOf(Season.Winter, Season.Winter, Season.Spring, Season.Spring, Season.Spring, Season.Summer, Season.Summer, Season.Summer, Season.Fall, Season.Fall, Season.Fall, Season.Winter),
            (1..12).map(::seasonOfMonth))
    }

    @Test
    fun decemberBelongsToNextYearsWinter() {
        assertEquals(Season.Winter to 2027, seasonYearOf(12, 2026))
        assertEquals(Season.Winter to 2026, seasonYearOf(1, 2026))
        assertEquals(Season.Fall to 2026, seasonYearOf(10, 2026))
    }

    @Test
    fun nextSeasonRollsTheYearAfterFall() {
        assertEquals(Season.Spring to 2026, nextSeason(Season.Winter, 2026))
        assertEquals(Season.Winter to 2027, nextSeason(Season.Fall, 2026))
    }

    @Test
    fun coverColorsParse() {
        assertEquals(0xFFE4A15D.toInt(), parseHexColor("#e4a15d")!!.toArgb())
        assertNull(parseHexColor(null))
        assertNull(parseHexColor("#12"))
        assertNull(parseHexColor("#zzzzzz"))
    }
}
