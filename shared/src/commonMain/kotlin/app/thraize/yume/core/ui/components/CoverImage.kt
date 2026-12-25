package app.thraize.yume.core.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import app.thraize.yume.core.ui.theme.Yume
import app.thraize.yume.core.ui.theme.pastelFor
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade

/** Cover art over a deterministic pastel, so cards never flash empty while images load. */
@Composable
fun CoverImage(
    url: String?,
    seed: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    /** The image's dominant color (AniList gives one), used behind it while it loads. A seeded pastel when null. */
    tint: Color? = null,
) {
    val context = LocalPlatformContext.current
    Box(modifier.background(tint?.copy(alpha = if (Yume.colors.isDark) 0.45f else 0.35f)?.compositeOver(Yume.colors.canvas) ?: Yume.colors.pastelFor(seed))) {
        if (url != null) {
            AsyncImage(
                model = ImageRequest.Builder(context).data(url).crossfade(true).build(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Gentle breathing opacity for skeleton placeholders. */
@Composable
fun Modifier.breathing(): Modifier {
    val transition = rememberInfiniteTransition()
    val a = transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
    )
    // Read while drawing, so a frame only redraws. Reading it here would recompose every skeleton on screen on every frame.
    return graphicsLayer {
        alpha = a.value
        clip = true
    }
}
