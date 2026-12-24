package app.thraize.yume.desktop

import app.thraize.yume.core.ui.theme.Yume
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import app.thraize.yume.core.ui.WindowControls
import app.thraize.yume.core.util.AppLifecycle
import java.awt.Dimension
import java.awt.Point
import java.awt.Toolkit
import java.awt.Window
import java.awt.image.BufferedImage

/** The smallest the full window gets: a phone's layout still fits. */
internal const val MIN_WIDTH = 420
internal const val MIN_HEIGHT = 600

/** The one window: normal, full screen, or shrunk to a small player that floats above the other windows. */
@Stable
class DesktopWindow(private val state: WindowState) : WindowControls {
    private class Before(val placement: WindowPlacement, val size: DpSize, val position: WindowPosition)

    private var window: Window? = null
    private var beforeFullscreen = WindowPlacement.Floating
    private var beforePopup: Before? = null

    /** The window is the small floating player (this app's picture-in-picture). */
    var popup by mutableStateOf(false)
        private set

    /** Saves everything and closes the app. */
    var quit: () -> Unit = {}

    override val fullscreen: Boolean get() = state.placement == WindowPlacement.Fullscreen

    override fun toggleFullscreen() {
        if (popup) { leavePopup(); return }
        if (fullscreen) state.placement = beforeFullscreen
        else { beforeFullscreen = state.placement; state.placement = WindowPlacement.Fullscreen }
    }

    fun attach(window: Window) {
        this.window = window
        window.minimumSize = Dimension(MIN_WIDTH, MIN_HEIGHT)
    }

    fun enterPopup() {
        val window = window ?: return
        if (popup) return
        window.minimumSize = Dimension(280, 200) // before resizing, or the window refuses to get this small
        val placement = if (fullscreen) beforeFullscreen else state.placement
        beforePopup = Before(placement, state.size, state.position)
        popup = true
        AppLifecycle.inPip.value = true
        // Bottom right of the screen the window is on, clear of the taskbar.
        val screen = window.graphicsConfiguration.bounds
        val taken = Toolkit.getDefaultToolkit().getScreenInsets(window.graphicsConfiguration)
        val size = DpSize(480.dp, 300.dp)
        state.placement = WindowPlacement.Floating
        state.size = size
        state.position = WindowPosition(
            (screen.x + screen.width - taken.right).dp - size.width - 24.dp,
            (screen.y + screen.height - taken.bottom).dp - size.height - 24.dp,
        )
    }

    fun leavePopup() {
        val before = beforePopup ?: return
        beforePopup = null
        popup = false
        AppLifecycle.inPip.value = false
        // The size goes to the window itself first: raising the minimum resizes a smaller window at once, and that size would
        // come back through [state] in place of the one being restored.
        window?.setSize(before.size.width.value.toInt(), before.size.height.value.toInt())
        window?.minimumSize = Dimension(MIN_WIDTH, MIN_HEIGHT)
        state.size = before.size
        state.position = before.position
        state.placement = before.placement
    }

    /** The size to open with next time: the full window's, even while it is the small player. */
    fun normalSize(): DpSize = beforePopup?.size ?: state.size

    override val hiddenPointer: PointerIcon = PointerIcon(
        Toolkit.getDefaultToolkit().createCustomCursor(BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), Point(0, 0), "hidden"),
    )

    override var lastPress = Offset.Zero
    override var keyboardInUse by mutableStateOf(false)

    @Composable
    override fun Scrollbar(state: ScrollableState, modifier: Modifier) {
        val c = Yume.colors
        val style = ScrollbarStyle(
            minimalHeight = 40.dp, thickness = 8.dp, shape = CircleShape, hoverDurationMillis = 200,
            unhoverColor = c.ink.copy(alpha = 0.16f), hoverColor = c.ink.copy(alpha = 0.42f),
        )
        when (state) {
            is LazyListState -> VerticalScrollbar(rememberScrollbarAdapter(state), modifier, style = style)
            is LazyGridState -> VerticalScrollbar(rememberScrollbarAdapter(state), modifier, style = style)
            is ScrollState -> VerticalScrollbar(rememberScrollbarAdapter(state), modifier, style = style)
        }
    }
}
