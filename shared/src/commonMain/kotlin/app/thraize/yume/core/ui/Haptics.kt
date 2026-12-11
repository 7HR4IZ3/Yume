package app.thraize.yume.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * A small, consistent set of physical feedback. Kept to two weights so the app never buzzes like a
 * pager: [tick] for ordinary selections, [soft] for something that completes. Turning a page is never felt.
 */
class YumeHaptics(private val feedback: HapticFeedback) {
    fun tick() = feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)

    fun soft() = feedback.performHapticFeedback(HapticFeedbackType.LongPress)
}

@Composable
fun rememberHaptics(): YumeHaptics = YumeHaptics(LocalHapticFeedback.current)
