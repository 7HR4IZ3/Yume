package app.thraize.yume.data

import app.thraize.yume.core.platform.AiringAlert
import app.thraize.yume.core.platform.AlertScheduler
import app.thraize.yume.core.util.nowSeconds
import app.thraize.yume.domain.ScheduleItem
import kotlinx.coroutines.CancellationException

/** Chooses which episodes get a notification. Pure, so it is tested. */
object AlertPlanner {
    /** iOS keeps at most 64 pending notifications; stay safely under it. */
    const val LIMIT = 60

    fun plan(schedule: List<ScheduleItem>, libraryIds: Set<Int>, nowSeconds: Long): List<AiringAlert> =
        schedule
            .filter { it.anime.id in libraryIds && it.airingAt > nowSeconds + 30 }
            .sortedBy { it.airingAt }
            .distinctBy { it.id }
            .take(LIMIT)
            .map { AiringAlert(id = "airing-${it.id}", title = it.anime.title, body = "Episode ${it.episode} is airing now", atSeconds = it.airingAt, animeId = it.anime.id) }
}

/** Keeps the scheduled notifications in step with the library and the schedule. */
class AiringAlerts(
    private val repo: AnimeRepository,
    private val library: LibraryStore,
    private val settings: SettingsStore,
    private val scheduler: AlertScheduler,
) {
    /** Schedules the next week's episodes of the shows in the library, or clears everything when alerts are off. */
    suspend fun refresh() {
        if (!settings.value.airingAlerts) { scheduler.cancelAll(); return }
        try {
            val now = nowSeconds()
            val schedule = repo.schedule(now, 7)
            scheduler.replaceAll(AlertPlanner.plan(schedule, library.value.entries.mapTo(HashSet()) { it.animeId }, now))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // offline: what is already scheduled stays
        }
    }

    /** Turns alerts on or off. Turning on asks for permission, and stays off if it is refused. Returns the resulting state. */
    suspend fun setEnabled(on: Boolean): Boolean {
        if (on && !scheduler.requestPermission()) {
            settings.update { it.copy(airingAlerts = false) }
            return false
        }
        settings.update { it.copy(airingAlerts = on) }
        refresh()
        return on
    }
}
