package app.thraize.yume.core.ui

import kotlinx.coroutines.flow.MutableSharedFlow

/** What a desktop window's keyboard asks of the app outside the player. */
sealed interface ShellCommand {
    data object Search : ShellCommand
    data object Refresh : ShellCommand
    data class OpenTab(val index: Int) : ShellCommand
}

/** Keyboard commands on their way to the shell and to the page that is showing. */
object ShellCommands {
    val flow = MutableSharedFlow<ShellCommand>(extraBufferCapacity = 16)

    fun send(command: ShellCommand) { flow.tryEmit(command) }
}

/** The keys of the desktop app, as Settings lists them. */
val KeyboardShortcuts: List<Pair<String, List<Pair<String, String>>>> = listOf(
    "Anywhere" to listOf(
        "Search" to "Ctrl K",
        "Go to a section" to "Ctrl 1 – 6",
        "Refresh the page" to "F5",
        "Back" to "Esc",
        "Full screen" to "F11",
        "Quit" to "Ctrl Q",
    ),
    "While watching" to listOf(
        "Play or pause" to "Space",
        "Back, forward" to "← →",
        "Volume" to "↑ ↓",
        "Mute" to "M",
        "Subtitles" to "C",
        "Skip the intro or outro" to "S",
        "Next episode" to "N",
        "Full screen" to "F",
    ),
)
