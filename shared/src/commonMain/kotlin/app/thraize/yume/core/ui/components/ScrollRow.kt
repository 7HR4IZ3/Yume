package app.thraize.yume.core.ui.components

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import app.thraize.yume.core.ui.LocalWindowControls
import app.thraize.yume.core.ui.icons.YumeIcons
import app.thraize.yume.core.ui.theme.Yume
import kotlinx.coroutines.launch

/**
 * Lets a sideways row be dragged with the mouse. Compose only drags lists by touch, and a plain mouse wheel only scrolls up and
 * down, so without this most of a row could not be reached on a desktop. Does nothing on phones.
 */
@Composable
fun Modifier.mouseDragScroll(state: ScrollableState): Modifier {
    if (LocalWindowControls.current == null) return this
    val fling = ScrollableDefaults.flingBehavior()
    return draggable(
        state = rememberDraggableState { state.dispatchRawDelta(-it) },
        orientation = Orientation.Horizontal,
        onDragStopped = { velocity -> state.scroll { with(fling) { performFling(-velocity) } } },
    )
}

/** A [LazyRow] that can also be moved with a mouse: by dragging it, or with the arrows that appear at its ends while the mouse is on it. */
@Composable
fun ScrollRow(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    content: LazyListScope.() -> Unit,
) {
    val state = rememberLazyListState()
    if (LocalWindowControls.current == null) {
        LazyRow(modifier, state, contentPadding, horizontalArrangement = horizontalArrangement, verticalAlignment = verticalAlignment, content = content)
        return
    }
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val scope = rememberCoroutineScope()
    fun page(sign: Int) { scope.launch { state.animateScrollBy(sign * state.layoutInfo.viewportSize.width * 0.8f) } }
    Box(modifier.hoverable(hover)) {
        LazyRow(Modifier.mouseDragScroll(state), state, contentPadding, horizontalArrangement = horizontalArrangement, verticalAlignment = verticalAlignment, content = content)
        RowArrow(hovered && state.canScrollBackward, YumeIcons.ChevronLeft, "Earlier", Modifier.align(Alignment.CenterStart)) { page(-1) }
        RowArrow(hovered && state.canScrollForward, YumeIcons.ChevronRight, "More", Modifier.align(Alignment.CenterEnd)) { page(1) }
    }
}

@Composable
private fun RowArrow(visible: Boolean, icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val c = Yume.colors
    AnimatedVisibility(visible, modifier.padding(horizontal = 6.dp), enter = fadeIn(tween(120)), exit = fadeOut(tween(120))) {
        Box(
            Modifier.size(34.dp).shadow(8.dp, CircleShape).clip(CircleShape).background(c.surface).border(1.dp, c.hairline, CircleShape)
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = c.ink, modifier = Modifier.size(18.dp)) }
    }
}
