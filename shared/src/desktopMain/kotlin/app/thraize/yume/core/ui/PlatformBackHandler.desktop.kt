package app.thraize.yume.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState

/** The desktop's "back": the window calls [back] for Esc and the mouse's back button, and the newest enabled handler takes it. */
object DesktopBack {
    internal class Handler(val enabled: () -> Boolean, val run: () -> Unit)

    internal val handlers = ArrayList<Handler>()

    /** True when something on screen went back. */
    fun back(): Boolean {
        val top = handlers.lastOrNull { it.enabled() } ?: return false
        top.run()
        return true
    }
}

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val isEnabled = rememberUpdatedState(enabled)
    val run = rememberUpdatedState(onBack)
    DisposableEffect(Unit) {
        val handler = DesktopBack.Handler({ isEnabled.value }, { run.value() })
        DesktopBack.handlers += handler
        onDispose { DesktopBack.handlers -= handler }
    }
}
