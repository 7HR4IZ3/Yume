package app.thraize.yume.desktop

import app.thraize.yume.core.ui.ShellCommands
import app.thraize.yume.core.ui.ShellCommand
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import app.thraize.yume.core.player.PlayerCommand
import app.thraize.yume.core.player.PlayerCommands
import app.thraize.yume.core.ui.DesktopBack
import app.thraize.yume.feature.player.PlayerSession

/** The keyboard: the usual video player keys while an episode is open full size, Esc and F11 everywhere. */
object Shortcuts {
    private val tabKeys = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six)

    fun onKey(event: KeyEvent, session: PlayerSession, window: DesktopWindow): Boolean {
        val down = event.type == KeyEventType.KeyDown
        if (down) window.keyboardInUse = true
        if (event.isCtrlPressed && !event.isAltPressed && !event.isMetaPressed) {
            val command = when (event.key) {
                Key.K, Key.F -> ShellCommand.Search
                Key.R -> ShellCommand.Refresh
                Key.Q -> { if (down) window.quit(); return true }
                in tabKeys -> ShellCommand.OpenTab(tabKeys.indexOf(event.key))
                else -> return false
            }
            if (down && !window.popup) ShellCommands.send(command)
            return true
        }
        if (event.isAltPressed && event.key == Key.DirectionLeft) { if (down) DesktopBack.back(); return true }
        if (event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return false
        if (event.key == Key.F11) { if (down) window.toggleFullscreen(); return true }

        if (event.key == Key.F5) { if (down) ShellCommands.send(ShellCommand.Refresh); return true }

        // The player has no text fields, so its letters and space are free to use. Anywhere else they are for typing.
        if (session.current.value == null || session.minimized.value) return false
        if (window.popup) {
            // The small window has no controls of its own to show feedback on; the session takes the commands directly.
            val action = when (event.key) {
                Key.Spacebar, Key.K, Key.MediaPlayPause -> "toggle"
                Key.DirectionLeft, Key.J -> "back"
                Key.DirectionRight, Key.L -> "forward"
                Key.N, Key.MediaNext -> "next"
                Key.S -> "skip"
                Key.F -> { if (down) window.leavePopup(); return true }
                else -> return false
            }
            if (down) session.popupAction(action)
            return true
        }
        val command = when (event.key) {
            Key.Spacebar, Key.K, Key.MediaPlayPause -> PlayerCommand.TogglePlay
            Key.DirectionLeft, Key.J -> PlayerCommand.Back
            Key.DirectionRight, Key.L -> PlayerCommand.Forward
            Key.DirectionUp -> PlayerCommand.VolumeUp
            Key.DirectionDown -> PlayerCommand.VolumeDown
            Key.M -> PlayerCommand.Mute
            Key.N, Key.MediaNext -> PlayerCommand.Next
            Key.S -> PlayerCommand.Skip
            Key.C -> PlayerCommand.Subtitles
            Key.F -> { if (down) window.toggleFullscreen(); return true }
            else -> return false
        }
        if (down) PlayerCommands.send(command)
        return true
    }

    /** Esc leaves the small window, then full screen, then goes back one step. */
    fun onUnusedKey(event: KeyEvent, session: PlayerSession, window: DesktopWindow): Boolean {
        if (event.key == Key.MediaPlayPause && event.type == KeyEventType.KeyDown) { session.popupAction("toggle"); return true }
        if (event.key != Key.Escape || event.type != KeyEventType.KeyDown) return false
        if (window.popup) window.leavePopup()
        else if (window.fullscreen) window.toggleFullscreen()
        else return DesktopBack.back()
        return true
    }
}
