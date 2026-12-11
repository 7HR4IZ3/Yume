package app.thraize.yume.core.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import app.thraize.yume.data.downloads.DownloadManager
import app.thraize.yume.data.downloads.DownloadState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val CHANNEL = "downloads"
private const val NOTIFICATION_ID = 4107

/**
 * Keeps the process alive while episodes are being saved, so a download carries on after the app is closed or the screen goes
 * off. The work itself still runs in the app's download manager; this only holds a foreground notification open for it.
 */
class DownloadService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val count = intent?.getIntExtra("count", 1) ?: 1
        val percent = intent?.getIntExtra("percent", -1) ?: -1
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        val open = packageManager.getLaunchIntentForPackage(packageName)
        val tap = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle(if (count == 1) "Saving an episode" else "Saving $count episodes")
            .setContentText(if (percent in 0..100) "$percent%" else "Starting…")
            .setProgress(100, percent.coerceAtLeast(0), percent < 0)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(tap)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(NOTIFICATION_ID, n)
        return START_NOT_STICKY
    }
}

/** Starts and stops [DownloadService] as saving begins and ends, and keeps its progress line current. */
class DownloadKeepAlive(private val context: Context, private val downloads: DownloadManager, scope: CoroutineScope) {
    init {
        scope.launch {
            combine(downloads.state, downloads.progress) { doc, live ->
                val active = doc.items.filter { it.state == DownloadState.Queued || it.state == DownloadState.Downloading }
                val running = active.firstOrNull { it.state == DownloadState.Downloading }
                val fraction = running?.let { live[it.id] ?: it.fraction }
                active.size to (fraction?.let { (it * 100).toInt() / 5 * 5 } ?: -1)
            }.distinctUntilChanged().collect { (count, percent) ->
                val intent = Intent(context, DownloadService::class.java)
                try {
                    if (count > 0) {
                        intent.putExtra("count", count).putExtra("percent", percent)
                        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
                    } else context.stopService(intent)
                } catch (e: Exception) {
                    // the system refused a foreground start (app in the background at that instant): the download carries on while it can
                }
            }
        }
    }
}
