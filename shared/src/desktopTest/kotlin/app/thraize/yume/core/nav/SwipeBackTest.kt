package app.thraize.yume.core.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals

/** Real touches on a 400dp wide phone with a sharp (3x) screen. Two screens are open, so one swipe too many shows as well. */
@OptIn(ExperimentalComposeUiApi::class)
class SwipeBackTest {

    /** Drags from ([fromX], 400) by ([dx], [dy]) dp at an even [speed] in dp/s, and tells how many screens are left open. */
    private fun screensLeftAfter(dx: Float, dy: Float = 0f, speed: Float, fromX: Float = 6f, takenAway: Boolean = false): Int {
        val nav = Navigator().apply { push(Route.Detail(1)); push(Route.Detail(2)) }
        val density = 3f
        val scene = ImageComposeScene(1200, 2400, Density(density), Dispatchers.Unconfined) {
            // The system taking a touch over reaches the app as a release that is already used up.
            val system = Modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { if (takenAway && !it.pressed) it.consume() }
                }
            }
            Box(Modifier.fillMaxSize().then(system)) {
                StackHost(nav, edgeSwipe = { true }, base = { Box(Modifier.fillMaxSize()) }) { Box(Modifier.fillMaxSize()) }
            }
        }
        try {
            var now = 0L
            fun frame() = scene.render(now * 1_000_000).close()
            fun touch(type: PointerEventType, part: Float) {
                scene.sendPointerEvent(type, Offset(fromX + dx * part, 400f + dy * part) * density, timeMillis = now, type = PointerType.Touch)
                frame()
            }
            frame()
            touch(PointerEventType.Press, 0f)
            val steps = (kotlin.math.hypot(dx, dy) / speed * 1000 / STEP_MS).roundToInt().coerceAtLeast(3)
            for (i in 1..steps) { now += STEP_MS; touch(PointerEventType.Move, i / steps.toFloat()) }
            now += 1
            touch(PointerEventType.Release, 1f)
            repeat(80) { now += 16; frame() }
            return nav.stack.size
        } finally {
            scene.close()
        }
    }

    @Test fun draggingPastTheMiddleGoesBack() = assertEquals(1, screensLeftAfter(dx = 240f, speed = 300f))

    @Test fun aFlickGoesBack() = assertEquals(1, screensLeftAfter(dx = 130f, speed = 1300f))

    @Test fun aSlowShortDragStays() = assertEquals(2, screensLeftAfter(dx = 60f, speed = 400f))

    @Test fun aSlowDragShortOfTheMiddleStays() = assertEquals(2, screensLeftAfter(dx = 160f, speed = 250f))

    @Test fun aTinyFastTwitchStays() = assertEquals(2, screensLeftAfter(dx = 45f, speed = 1500f))

    @Test fun aSlantedScrollStays() = assertEquals(2, screensLeftAfter(dx = 260f, dy = 200f, speed = 1300f))

    @Test fun aSwipeInsideThePageStays() = assertEquals(2, screensLeftAfter(dx = 260f, speed = 1300f, fromX = 22f))

    @Test fun aTouchTheSystemTookOverStays() = assertEquals(2, screensLeftAfter(dx = 260f, speed = 1300f, takenAway = true))

    private companion object { const val STEP_MS = 8L }
}
