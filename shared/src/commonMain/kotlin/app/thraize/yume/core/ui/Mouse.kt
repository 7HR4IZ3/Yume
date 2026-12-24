package app.thraize.yume.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.YumeType
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/*
 * What a mouse adds: names that show while it rests on an icon, menus on the right button, and scrollbars. All of it does
 * nothing on a phone, so screens can use it without asking where they run.
 */

/** The one name shown at a time. */
@Stable
class TipController {
    internal class Tip(val text: String, val anchor: Rect, val beside: Boolean)

    internal var tip by mutableStateOf<Tip?>(null)
}

/** Set by the desktop shell. */
val LocalTips = staticCompositionLocalOf<TipController?> { null }

/** Shows [text] under this item, or [beside] it, once the mouse has rested on it for a moment. */
@Composable
fun Modifier.tip(text: String, beside: Boolean = false): Modifier {
    val tips = LocalTips.current ?: return this
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    LaunchedEffect(hovered, text) {
        if (!hovered || text.isEmpty()) return@LaunchedEffect
        delay(500)
        val at = place[0]?.takeIf { it.isAttached } ?: return@LaunchedEffect
        val mine = TipController.Tip(text, at.boundsInWindow(), beside)
        tips.tip = mine
        try { awaitCancellation() } finally { if (tips.tip === mine) tips.tip = null }
    }
    return hoverable(source).onGloballyPositioned { place[0] = it }
}

/** Draws the name asked for with [tip], under its item or above it near the bottom of the window. Goes last, over everything. */
@Composable
fun TipLayer(controller: TipController) {
    val tip = controller.tip ?: return
    val c = Yume.colors
    val shape = RoundedCornerShape(8.dp)
    Layout(
        content = {
            Text(
                tip.text, style = YumeType.small, color = c.canvas, maxLines = 1,
                modifier = Modifier.clip(shape).background(c.ink).padding(horizontal = 9.dp, vertical = 5.dp),
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val label = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val gap = 8.dp.roundToPx()
        layout(constraints.maxWidth, constraints.maxHeight) {
            if (tip.beside) {
                label.place(tip.anchor.right.roundToInt() + gap, (tip.anchor.center.y - label.height / 2f).roundToInt())
                return@layout
            }
            val x = (tip.anchor.center.x - label.width / 2f).roundToInt().coerceIn(gap, (constraints.maxWidth - label.width - gap).coerceAtLeast(gap))
            val below = tip.anchor.bottom.roundToInt() + gap
            val y = if (below + label.height + gap <= constraints.maxHeight) below else tip.anchor.top.roundToInt() - gap - label.height
            label.place(x, y)
        }
    }
}

/** Runs [onMenu] on a right click. */
@Composable
fun Modifier.rightClick(onMenu: (() -> Unit)?): Modifier {
    if (onMenu == null || LocalWindowControls.current == null) return this
    val run by rememberUpdatedState(onMenu)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed && event.changes.none { it.isConsumed }) {
                    event.changes.forEach { it.consume() }
                    run()
                }
            }
        }
    }
}

/** The page's scrollbar, for the end edge of a Box. */
@Composable
fun PageScrollbar(state: ScrollableState, modifier: Modifier = Modifier) {
    LocalWindowControls.current?.Scrollbar(state, modifier.fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp))
}
