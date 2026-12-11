package app.thraize.yume.core.platform

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class AndroidNetworkMonitor(private val context: Context) : NetworkMonitor {
    override fun isMetered(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        return cm.isActiveNetworkMetered
    }
}

class AndroidPlatformFiles(private val context: Context) : PlatformFiles {
    override suspend fun share(fileName: String, text: String): Boolean {
        val create = ActivityBridge.createDocument ?: return false
        val uri = create(fileName).await() ?: return false
        return try {
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.encodeToByteArray()) } != null
        } catch (e: Exception) { false }
    }

    override suspend fun pickText(): String? {
        val open = ActivityBridge.openDocument ?: return null
        val uri = open().await() ?: return null
        return try {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
        } catch (e: Exception) { null }
    }
}

private const val CHANNEL = "airing"

class AndroidAlertScheduler(private val context: Context) : AlertScheduler {
    private val prefs = context.getSharedPreferences("airing-alerts", Context.MODE_PRIVATE)

    override suspend fun requestPermission(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return true
        return ActivityBridge.requestNotifications?.invoke()?.await() ?: false
    }

    override fun replaceAll(alerts: List<AiringAlert>) {
        cancelAll()
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val ids = HashSet<String>()
        for (a in alerts) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.atSeconds * 1000, pending(a.id, a.title, a.body, a.animeId))
            ids += a.id
        }
        prefs.edit().putStringSet("ids", ids).putStringSet("titles", alerts.mapTo(HashSet()) { "${it.id}\u0001${it.title}\u0001${it.body}\u0001${it.animeId}" }).apply()
    }

    override fun cancelAll() {
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (entry in prefs.getStringSet("titles", emptySet()).orEmpty()) {
            val parts = entry.split('\u0001')
            if (parts.size >= 3) alarms.cancel(pending(parts[0], parts[1], parts[2], parts.getOrNull(3)?.toIntOrNull() ?: 0))
        }
        prefs.edit().clear().apply()
    }

    private fun pending(id: String, title: String, body: String, animeId: Int): PendingIntent {
        val intent = Intent(context, AlertReceiver::class.java).putExtra("id", id).putExtra("title", title).putExtra("body", body).putExtra("animeId", animeId)
        return PendingIntent.getBroadcast(context, id.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

/** Shows the notification when an alarm fires. Declared in the app manifest. */
class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel(CHANNEL, "New episodes", NotificationManager.IMPORTANCE_DEFAULT))
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.putExtra("quick_action", intent.getIntExtra("animeId", 0).let { if (it > 0) "anime:$it" else QuickActions.TODAY })
        val tap = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(context.applicationInfo.icon)
            .setContentTitle(intent.getStringExtra("title"))
            .setContentText(intent.getStringExtra("body"))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        manager.notify(intent.getStringExtra("id").hashCode(), n)
    }
}
