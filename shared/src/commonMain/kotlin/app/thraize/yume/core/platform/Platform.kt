package app.thraize.yume.core.platform

import kotlinx.coroutines.flow.MutableStateFlow

/** Saving and loading a text file the user can see: the share sheet out, the document picker in. */
interface PlatformFiles {
    /** Offers [text] as a file called [fileName] to share or save. True when it was handed over. */
    suspend fun share(fileName: String, text: String): Boolean

    /** Asks the user for a text file and returns what is in it, or null when they cancel. */
    suspend fun pickText(): String?
}

/** What the device is connected through, so a download can wait for Wi-Fi. Unknown counts as metered. */
interface NetworkMonitor {
    fun isMetered(): Boolean
}

/** One local notification to show at [atSeconds] (epoch). */
data class AiringAlert(val id: String, val title: String, val body: String, val atSeconds: Long, val animeId: Int = 0)

interface AlertScheduler {
    /** Asks for permission to notify. True when it is granted. */
    suspend fun requestPermission(): Boolean

    /** Replaces everything scheduled with [alerts]. */
    fun replaceAll(alerts: List<AiringAlert>)

    fun cancelAll()
}

/** Something the system asked the app to do from outside it: a home-screen quick action or a Siri shortcut. */
object QuickActions {
    const val CONTINUE = "continue"
    const val TODAY = "today"
    const val SURPRISE = "surprise"

    /** The pending action, set by the platform when the app is opened with one and cleared once handled. */
    val pending = MutableStateFlow<String?>(null)

    fun consume() { pending.value = null }

    /** For Swift, which sees the flow as read-only. */
    fun post(action: String) { pending.value = action }
}
