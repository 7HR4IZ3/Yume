package app.thraize.yume.core.util

import app.thraize.yume.domain.Season

/** AniList's seasons: winter Jan-Mar... but anime calendars start winter in December's cour boundary. We follow AniList: Dec-Feb is Winter. */
fun seasonOfMonth(month: Int): Season = when (month) {
    12, 1, 2 -> Season.Winter
    3, 4, 5 -> Season.Spring
    6, 7, 8 -> Season.Summer
    else -> Season.Fall
}

/** The season and year [month]/[year] belongs to. December counts toward the following winter. */
fun seasonYearOf(month: Int, year: Int): Pair<Season, Int> =
    seasonOfMonth(month) to if (month == 12) year + 1 else year

/** The season after [season] [year]. */
fun nextSeason(season: Season, year: Int): Pair<Season, Int> = when (season) {
    Season.Winter -> Season.Spring to year
    Season.Spring -> Season.Summer to year
    Season.Summer -> Season.Fall to year
    Season.Fall -> Season.Winter to year + 1
}
