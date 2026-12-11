package app.thraize.yume

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.thraize.yume.core.util.formatClock
import app.thraize.yume.data.ProgressStore
import org.koin.mp.KoinPlatform

/** The home-screen "Continue watching" card: the show you were last in, how far along, one tap to resume it. */
class ContinueWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) manager.updateAppWidget(id, views(context))
    }

    companion object {
        /** Redraws every placed copy; called when watching progress changes. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ContinueWidget::class.java))
            for (id in ids) manager.updateAppWidget(id, views(context))
        }

        private fun views(context: Context): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.widget_continue)
            val koin = KoinPlatform.getKoinOrNull()
            val item = koin?.get<ProgressStore>()?.let { ProgressStore.continueWatching(it.value.items, 1).firstOrNull() }
            if (item != null) {
                v.setTextViewText(R.id.widget_title, item.title)
                v.setTextViewText(R.id.widget_subtitle, listOfNotNull(item.subtitle, "${formatClock((item.durationMs - item.positionMs).coerceAtLeast(0))} left").joinToString(" · "))
                v.setProgressBar(R.id.widget_progress, 100, (item.fraction * 100).toInt(), false)
            }
            val open = Intent(context, MainActivity::class.java).putExtra("quick_action", "continue").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            v.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, 7, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            return v
        }
    }
}
