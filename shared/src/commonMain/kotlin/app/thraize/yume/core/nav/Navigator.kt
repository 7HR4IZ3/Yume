package app.thraize.yume.core.nav

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf

/** Screens that open on top of the tab bar. */
sealed interface Route {
    data class Detail(val animeId: Int) : Route

    /** A list that loads more as you scroll, or a row opened as a page. */
    data class Browse(val spec: BrowseSpec) : Route

    /** Your year: totals, streaks and a bar for each month. */
    data object Stats : Route

    /** One page of settings, opened from the You tab. */
    data class Settings(val page: SettingsPage) : Route
}

/** The pages the You tab opens. */
enum class SettingsPage { Playback, Downloads, About }

/** A minimal back stack. Tabs live underneath it and keep their state. */
@Stable
class Navigator {
    val stack = mutableStateListOf<Route>()

    val top: Route? get() = stack.lastOrNull()

    fun push(route: Route) {
        if (top != route) stack.add(route)
    }

    /** Swap the top screen (used for next episode so Back returns to the title). */
    fun replaceTop(route: Route) {
        if (stack.isNotEmpty()) stack[stack.lastIndex] = route else stack.add(route)
    }

    fun pop(): Boolean = stack.isNotEmpty().also { if (it) stack.removeAt(stack.lastIndex) }
}
