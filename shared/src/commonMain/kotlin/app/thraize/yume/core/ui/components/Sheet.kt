package app.thraize.yume.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import app.thraize.yume.core.ui.HideDockWhile
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.ui.theme.Yume
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.thraize.yume.core.ui.LocalWindowControls
import kotlin.math.roundToInt

/**
 * Bottom sheet: grab handle, full width, swipe the handle down (or tap outside) to close.
 *
 * It never grows taller than [maxHeightFraction] of the screen (92% by default) and its [content] scrolls inside
 * that, so it stays usable in landscape where a phone is barely 360dp tall. A [header] stays pinned above the
 * scrolling part and a [footer] (e.g. an Apply button) below it.
 */
@Composable
fun YumeSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** Share of the screen height the sheet may use; the content scrolls inside it. */
    maxHeightFraction: Float = 0.92f,
    /** Pinned above the scrolling part (tabs, a summary), so it stays put while the content moves. */
    header: (@Composable ColumnScope.() -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Yume.colors
    var drag by remember { mutableFloatStateOf(0f) }
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .fillMaxWidth()
                // A short sheet still gets room to be useful in landscape, where the screen is barely 360dp tall.
                .heightIn(max = maxOf(maxHeight * maxHeightFraction, minOf(maxHeight * 0.92f, 320.dp)))
                .offset { IntOffset(0, drag.roundToInt()) }
                .shadow(24.dp, shape, ambientColor = Color.Transparent, spotColor = c.ink.copy(alpha = 0.25f))
                .clip(shape)
                .background(c.surface)
                // Swallow taps so they don't fall through to whatever is behind the sheet.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
        ) {
            // The handle's whole strip is the drag target, so the scrolling content below never fights it.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (drag > 90.dp.toPx()) onDismiss()
                                drag = 0f
                            },
                            onDragCancel = { drag = 0f },
                        ) { change, dy ->
                            drag = (drag + dy).coerceAtLeast(0f)
                            change.consume()
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(c.inkSoft.copy(alpha = 0.3f)),
                )
            }
            header?.invoke(this)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                content = content,
            )
            footer?.invoke(this)
        }
    }
}

/**
 * A sheet with its dim scrim, sliding up from the bottom while [visible]. It also asks the shell to tuck the dock away
 * (the sheet's footer sits exactly where the dock floats). Place it as the last child of a full-screen Box.
 *
 * In a desktop window it is a panel in the middle instead, or a menu at the mouse (see [menu]). Esc closes either.
 */
@Composable
fun SheetHost(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** A short list of actions: on a desktop it opens as a menu where the mouse was pressed. */
    menu: Boolean = false,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalWindowControls.current != null) {
        if (visible && menu) PointerMenu(onDismiss) { header?.invoke(this); content(); footer?.invoke(this) }
        else if (visible) DesktopPanel(onDismiss, header, footer, content)
        return
    }
    HideDockWhile(visible)
    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.4f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
        }
        AnimatedVisibility(
            visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            YumeSheet(onDismiss = onDismiss, header = header, footer = footer, content = content)
        }
    }
}

/** A menu with its corner where the mouse was last pressed, moved just enough to stay inside the window. */
@Composable
fun PointerMenu(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = Yume.colors
    val window = LocalWindowControls.current
    val place = remember {
        val at = window?.lastPress
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                fun fit(wanted: Int, size: Int, room: Int) = wanted.coerceIn(EDGE, (room - size - EDGE).coerceAtLeast(EDGE))
                return IntOffset(
                    fit(at?.x?.roundToInt() ?: anchorBounds.left, popupContentSize.width, windowSize.width),
                    fit(at?.y?.roundToInt() ?: anchorBounds.top, popupContentSize.height, windowSize.height),
                )
            }
        }
    }
    val shape = RoundedCornerShape(16.dp)
    Popup(popupPositionProvider = place, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Column(
            Modifier.shadow(18.dp, shape).clip(shape).background(c.surface).border(1.dp, c.hairline, shape)
                .widthIn(min = 220.dp, max = 300.dp).verticalScroll(rememberScrollState()).padding(6.dp),
            content = content,
        )
    }
}

/** A sheet as a panel in the middle of the window. */
@Composable
private fun DesktopPanel(
    onDismiss: () -> Unit,
    header: (@Composable ColumnScope.() -> Unit)?,
    footer: (@Composable ColumnScope.() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Yume.colors
    val shape = RoundedCornerShape(22.dp)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.padding(24.dp).widthIn(max = 600.dp).fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.hairline, shape).padding(22.dp)) {
            header?.invoke(this)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)
            footer?.invoke(this)
        }
    }
}

/** How close to the window's edge a menu may come, in px. */
private const val EDGE = 8
