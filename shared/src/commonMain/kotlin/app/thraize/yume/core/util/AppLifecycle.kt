package app.thraize.yume.core.util

import kotlinx.coroutines.flow.MutableStateFlow

/** Whether the app is on screen. The platform keeps it up to date (the Android activity, an iOS notification observer). */
object AppLifecycle {
    val inForeground = MutableStateFlow(true)

    /** The window is a picture-in-picture popup: only the picture and its subtitles are drawn. */
    val inPip = MutableStateFlow(false)
}
