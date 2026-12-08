package com.example.soowiged

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

class SuiWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (id in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_layout)

            // Tap on the widget refreshes it right away.
            val intent = Intent(context, SuiWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                id,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.chart_image, pendingIntent)

            // partiallyUpdate keeps the chart picture that is already showing.
            appWidgetManager.partiallyUpdateAppWidget(id, views)
        }

        enqueueRefresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            enqueueRefresh(context)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val prefs = context.getSharedPreferences("widget_prefs", Context.MODE_PRIVATE)
        val editor = prefs.edit()
        for (id in appWidgetIds) {
            editor.remove("coin_$id")
        }
        editor.apply()
        super.onDeleted(context, appWidgetIds)
    }

    override fun onEnabled(context: Context) {
        val request = PeriodicWorkRequestBuilder<ChartWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "sui_chart_refresh",
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    override fun onDisabled(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork("sui_chart_refresh")
    }

    // One refresh at a time: extra requests while one is waiting are dropped,
    // so repeated taps or updates do not make the widget redraw again and again.
    private fun enqueueRefresh(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "widget_refresh_now",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<ChartWorker>().build()
        )
    }

    companion object {
        const val ACTION_REFRESH = "com.example.soowiged.ACTION_REFRESH"
    }
}