package app.thraize.yume.core.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerIcon

/** What the app can do with its own window on a desktop. */
@Stable
interface WindowControls {
    val fullscreen: Boolean
    fun toggleFullscreen()

    /** An invisible mouse pointer, for while a video plays untouched. */
    val hiddenPointer: PointerIcon

    /** Where the mouse was last pressed, in the window: menus open there. */
    val lastPress: Offset

    /** The keyboard, not the mouse, was used last: the focused item then gets a ring. */
    val keyboardInUse: Boolean

    /** A scrollbar for [state], along the edge it is placed at. */
    @Composable
    fun Scrollbar(state: ScrollableState, modifier: Modifier)
}

/** Set on desktop only. Its presence also means there is a mouse, so clicks and hovering behave the way a desktop player's do. */
val LocalWindowControls = staticCompositionLocalOf<WindowControls?> { null }
