@file:OptIn(ExperimentalTime::class)

package app.thraize.yume.core.util

import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()

fun nowSeconds(): Long = Clock.System.now().epochSeconds

/** Today's `year` to `month` (1-12) in the device's time zone. */
fun todayYearMonth(): Pair<Int, Int> {
    val d = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    return d.year to d.monthNumber
}

/** The calendar day an instant falls on in [tz]. */
fun localDateOf(epochSeconds: Long, tz: TimeZone = TimeZone.currentSystemDefault()): kotlinx.datetime.LocalDate =
    Instant.fromEpochSeconds(epochSeconds).toLocalDateTime(tz).date

fun todayDate(tz: TimeZone = TimeZone.currentSystemDefault()): kotlinx.datetime.LocalDate =
    Clock.System.now().toLocalDateTime(tz).date

/** The first second of [date] in [tz]. */
fun startOfDaySeconds(date: kotlinx.datetime.LocalDate, tz: TimeZone = TimeZone.currentSystemDefault()): Long =
    date.atStartOfDayIn(tz).epochSeconds

/** "21:30" in [tz]. */
fun timeOfDay(epochSeconds: Long, tz: TimeZone = TimeZone.currentSystemDefault()): String {
    val t = Instant.fromEpochSeconds(epochSeconds).toLocalDateTime(tz)
    return "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
}

/** "Mon", "Tue"... */
fun weekdayLabel(date: kotlinx.datetime.LocalDate): String =
    date.dayOfWeek.name.take(3).lowercase().replaceFirstChar(Char::uppercase)
