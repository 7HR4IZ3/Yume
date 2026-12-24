package app.thraize.yume.core.nav

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp

/** False for a page that is kept behind another one. */
val LocalPageShowing = compositionLocalOf { true }

/**
 * The desktop's navigation stack: pages replace each other beside the sidebar with a quick fade, where a phone slides whole
 * screens over each other (see [StackHost]). Every page stays composed, so going back returns to exactly where you were, but
 * only the top one is placed: the ones behind are neither drawn nor clickable.
 */
@Composable
fun PageStack(nav: Navigator, modifier: Modifier = Modifier, base: @Composable () -> Unit, screen: @Composable (Route) -> Unit) {
    val stack = nav.stack.toList()
    Box(modifier) {
        Page(showing = stack.isEmpty()) { base() }
        stack.forEachIndexed { i, route ->
            key(i, route) { Page(showing = i == stack.lastIndex) { screen(route) } }
        }
    }
}

@Composable
private fun Page(showing: Boolean, content: @Composable () -> Unit) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(showing) {
        if (showing) { shown.snapTo(0f); shown.animateTo(1f, tween(160)) }
    }
    Box(
        Modifier.fillMaxSize().layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
                if (showing) placeable.placeWithLayer(0, 0) {
                    alpha = shown.value
                    translationY = (1f - shown.value) * 8.dp.toPx()
                }
            }
        },
    ) { CompositionLocalProvider(LocalPageShowing provides showing) { content() } }
}
