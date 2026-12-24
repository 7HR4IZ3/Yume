package app.thraize.yume.core.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** True when the window is wider than it is tall. Screens use it to tighten vertical layouts. */
val LocalLandscape = staticCompositionLocalOf { false }

/**
 * True on tablets and iPads: the window's short side is at least 600dp. Wide layouts trade the bottom
 * dock for a side rail and give content a comfortable maximum width.
 */
val LocalWide = staticCompositionLocalOf { false }

/**
 * True in a desktop window with room for the desktop layout: a sidebar and a toolbar in place of the dock, and pages that open
 * beside them. A narrower window gets the phone's layout.
 */
val LocalDesktop = staticCompositionLocalOf { false }

/** The narrowest window that gets the desktop layout. */
val DESKTOP_MIN_WIDTH = 760.dp

/** Keeps a page of rows and cards to a width that reads well, in the middle of a wide desktop page. Nothing changes elsewhere. */
@Composable
fun Modifier.readableWidth(max: Dp = 860.dp): Modifier =
    if (LocalDesktop.current) wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max).fillMaxWidth() else this

/** In landscape the notch sits on the left or right edge; keep content out from under it. */
@Composable
fun Modifier.horizontalSafeArea(): Modifier =
    windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))

