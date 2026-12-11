package app.thraize.yume.feature.schedule

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.thraize.yume.core.util.localDateOf
import app.thraize.yume.core.util.nowSeconds
import app.thraize.yume.core.util.startOfDaySeconds
import app.thraize.yume.core.util.todayDate
import app.thraize.yume.core.util.weekdayLabel
import app.thraize.yume.data.AnimeRepository
import app.thraize.yume.domain.ScheduleItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus

/** One tab of the week strip: "Today", "Tomorrow", "Wed". */
data class ScheduleDay(val date: LocalDate, val label: String, val dayOfMonth: Int)

data class ScheduleUiState(
    val loading: Boolean = true,
    val error: Boolean = false,
    val days: List<ScheduleDay> = emptyList(),
    /** Items for each of [days], soonest first. */
    val byDay: List<List<ScheduleItem>> = emptyList(),
    val selected: Int = 0,
)

/** Puts each item under the calendar day it airs on, for [count] days starting at [first]. Items outside that range are dropped. */
fun groupByDay(items: List<ScheduleItem>, first: LocalDate, count: Int, tz: TimeZone): List<List<ScheduleItem>> {
    val buckets = List(count) { mutableListOf<ScheduleItem>() }
    for (item in items.sortedBy { it.airingAt }) {
        val offset = localDateOf(item.airingAt, tz).toEpochDays() - first.toEpochDays()
        if (offset in 0 until count) buckets[offset.toInt()] += item
    }
    return buckets
}

fun dayLabels(first: LocalDate, count: Int): List<ScheduleDay> = List(count) { i ->
    val d = first.plus(DatePeriod(days = i))
    ScheduleDay(d, when (i) { 0 -> "Today"; 1 -> "Tomorrow"; else -> weekdayLabel(d) }, d.day)
}

class ScheduleViewModel(private val repo: AnimeRepository) : ViewModel() {
    private val _state = MutableStateFlow(ScheduleUiState())
    val state: StateFlow<ScheduleUiState> = _state

    init { load() }

    fun select(index: Int) = _state.update { it.copy(selected = index) }

    fun load() {
        _state.update { it.copy(loading = true, error = false) }
        viewModelScope.launch {
            val tz = TimeZone.currentSystemDefault()
            val first = todayDate(tz)
            try {
                // From the start of today, so episodes that aired earlier today still show.
                val items = repo.schedule(startOfDaySeconds(first, tz), DAYS)
                _state.update {
                    it.copy(loading = false, days = dayLabels(first, DAYS), byDay = groupByDay(items, first, DAYS, tz))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = it.byDay.isEmpty()) }
            }
        }
    }

    fun refresh() {
        repo.forgetCaches()
        load()
    }

    val now: Long get() = nowSeconds()

    companion object { const val DAYS = 7 }
}
