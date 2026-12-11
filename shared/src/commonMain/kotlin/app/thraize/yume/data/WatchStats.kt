package app.thraize.yume.data

import app.thraize.yume.core.util.localDateOf
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus

/** What the You tab and the recap show, worked out from watch progress. Pure, so it is tested. */
data class WatchStatsResult(
    /** Days in a row, ending today (or yesterday, when today has nothing yet), on which something was watched. */
    val streakDays: Int,
    val longestStreakDays: Int,
    val episodesWatched: Int,
    val hoursWatched: Double,
    val hoursThisWeek: Double,
    val episodesThisYear: Int,
    val hoursThisYear: Double,
    /** Episodes finished in each month of the year, January first. */
    val episodesByMonth: List<Int>,
    /** 1-12, or null when nothing was watched this year. */
    val busiestMonth: Int?,
    val showsThisYear: Int,
)

object WatchStats {
    fun compute(items: Collection<WatchProgress>, nowMillis: Long, tz: TimeZone): WatchStatsResult {
        val today = localDateOf(nowMillis / 1000, tz)
        val touched = items.filter { it.positionMs > 0 && it.updatedAt > 0 }
        val days = touched.map { localDateOf(it.updatedAt / 1000, tz) }.distinct().sorted().toSet()

        // Current streak: walk back from today, or from yesterday if today is still empty.
        var streak = 0
        var cursor = if (today in days) today else today.minus(DatePeriod(days = 1))
        while (cursor in days) { streak++; cursor = cursor.minus(DatePeriod(days = 1)) }

        var longest = 0
        var run = 0
        var previous: LocalDate? = null
        for (d in days) {
            run = if (previous != null && previous.plus1() == d) run + 1 else 1
            longest = maxOf(longest, run)
            previous = d
        }

        val watched = items.filter { it.watched && it.animeId != null }
        val thisYear = touched.filter { localDateOf(it.updatedAt / 1000, tz).year == today.year }
        val watchedThisYear = watched.filter { it.updatedAt > 0 && localDateOf(it.updatedAt / 1000, tz).year == today.year }
        val byMonth = IntArray(12)
        for (p in watchedThisYear) byMonth[localDateOf(p.updatedAt / 1000, tz).month.ordinal]++
        val weekStart = today.minus(DatePeriod(days = 6))
        fun hours(list: Collection<WatchProgress>) = list.sumOf { it.positionMs } / 3_600_000.0
        return WatchStatsResult(
            streakDays = streak,
            longestStreakDays = longest,
            episodesWatched = watched.size,
            hoursWatched = hours(touched),
            hoursThisWeek = hours(touched.filter { localDateOf(it.updatedAt / 1000, tz) >= weekStart }),
            episodesThisYear = watchedThisYear.size,
            hoursThisYear = hours(thisYear),
            episodesByMonth = byMonth.toList(),
            busiestMonth = byMonth.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }?.index?.plus(1),
            showsThisYear = thisYear.mapNotNull { it.animeId }.distinct().size,
        )
    }

    private fun LocalDate.plus1(): LocalDate = this.plus(DatePeriod(days = 1))
}

private fun LocalDate.plus(p: DatePeriod): LocalDate = kotlinx.datetime.LocalDate.fromEpochDays(this.toEpochDays() + p.days)
