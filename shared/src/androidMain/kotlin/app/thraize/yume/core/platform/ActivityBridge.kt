package app.thraize.yume.core.platform

import android.net.Uri
import kotlinx.coroutines.CompletableDeferred

/** What only the Activity can do: it registers the launchers, the platform services use them. */
object ActivityBridge {
    var openDocument: (() -> CompletableDeferred<Uri?>)? = null
    var createDocument: ((String) -> CompletableDeferred<Uri?>)? = null
    var getBrightness: (() -> Float)? = null
    var setBrightness: ((Float) -> Unit)? = null
    var getVolume: (() -> Float)? = null
    var setVolume: ((Float) -> Unit)? = null

    /** True while something is playing, so leaving the app can shrink it into picture-in-picture. */
    var isPlaying: (() -> Boolean)? = null
    var enterPip: (() -> Unit)? = null
    var requestNotifications: (() -> CompletableDeferred<Boolean>)? = null
}
