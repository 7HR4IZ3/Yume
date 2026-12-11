package app.thraize.yume

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import app.thraize.yume.core.platform.ActivityBridge
import app.thraize.yume.core.platform.QuickActions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import androidx.activity.enableEdgeToEdge
import app.thraize.yume.core.util.AppLifecycle

private const val POPUP_ACTION = "app.thraize.yume.POPUP_ACTION"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        var openResult: CompletableDeferred<Uri?>? = null
        val open = registerForActivityResult(ActivityResultContracts.OpenDocument()) { openResult?.complete(it) }
        var createResult: CompletableDeferred<Uri?>? = null
        val create = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { createResult?.complete(it) }
        var notifyResult: CompletableDeferred<Boolean>? = null
        val notify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { notifyResult?.complete(it) }
        ActivityBridge.openDocument = { CompletableDeferred<Uri?>().also { openResult = it; open.launch(arrayOf("application/json", "text/*", "*/*")) } }
        ActivityBridge.createDocument = { name -> CompletableDeferred<Uri?>().also { createResult = it; create.launch(name) } }
        ActivityBridge.requestNotifications = { CompletableDeferred<Boolean>().also { notifyResult = it; notify.launch(android.Manifest.permission.POST_NOTIFICATIONS) } }

        // The popup's own buttons: skip the intro (or go back), play/pause, next episode (or go forward). They follow the session.
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            androidx.core.content.ContextCompat.registerReceiver(this, popupReceiver, android.content.IntentFilter(POPUP_ACTION), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
            val session = org.koin.mp.KoinPlatform.getKoin().get<app.thraize.yume.feature.player.PlayerSession>()
            lifecycleScope.launch { session.popup.collect { runCatching { setPictureInPictureParams(pipParams(it)) } } }
        }
        ActivityBridge.enterPip = {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                val session = org.koin.mp.KoinPlatform.getKoin().get<app.thraize.yume.feature.player.PlayerSession>()
                enterPictureInPictureMode(pipParams(session.popup.value))
            }
        }

        ActivityBridge.getBrightness = {
            val b = window.attributes.screenBrightness
            if (b >= 0f) b else (android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
        }
        ActivityBridge.setBrightness = { v -> window.attributes = window.attributes.also { it.screenBrightness = v.coerceIn(0.02f, 1f) } }
        val audio = getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
        ActivityBridge.getVolume = { audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) }
        ActivityBridge.setVolume = { v -> audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, (v.coerceIn(0f, 1f) * audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)).toInt(), 0) }

        handleQuickAction(intent)
        setContent { App() }
    }

    private val popupReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: Intent) {
            val action = intent.getStringExtra("action") ?: return
            org.koin.mp.KoinPlatform.getKoinOrNull()?.get<app.thraize.yume.feature.player.PlayerSession>()?.popupAction(action)
        }
    }

    @androidx.annotation.RequiresApi(26)
    private fun pipParams(c: app.thraize.yume.feature.player.PopupControls): android.app.PictureInPictureParams {
        fun action(key: String, icon: Int, title: String, code: Int) = android.app.RemoteAction(
            android.graphics.drawable.Icon.createWithResource(this, icon), title, title,
            android.app.PendingIntent.getBroadcast(
                this, code, Intent(POPUP_ACTION).setPackage(packageName).putExtra("action", key),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        val actions = listOf(
            c.skipLabel?.let { action("skip", R.drawable.ic_pip_skip, it, 1) } ?: action("back", android.R.drawable.ic_media_rew, "Back", 2),
            if (c.playing) action("toggle", android.R.drawable.ic_media_pause, "Pause", 3) else action("toggle", android.R.drawable.ic_media_play, "Play", 4),
            if (c.hasNext) action("next", android.R.drawable.ic_media_next, "Next episode", 5) else action("forward", android.R.drawable.ic_media_ff, "Forward", 6),
        )
        return android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).setActions(actions).build()
    }

    override fun onDestroy() {
        if (android.os.Build.VERSION.SDK_INT >= 26) runCatching { unregisterReceiver(popupReceiver) }
        super.onDestroy()
    }

    /** Leaving the app while something plays shrinks it into picture-in-picture instead of stopping the picture. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (ActivityBridge.isPlaying?.invoke() == true) ActivityBridge.enterPip?.invoke()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        AppLifecycle.inPip.value = isInPictureInPictureMode
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleQuickAction(intent)
    }

    private fun handleQuickAction(intent: Intent?) {
        intent?.getStringExtra("quick_action")?.let { QuickActions.pending.value = it }
    }

    override fun onStart() {
        super.onStart()
        AppLifecycle.inForeground.value = true
    }

    override fun onStop() {
        AppLifecycle.inForeground.value = false
        super.onStop()
    }
}
