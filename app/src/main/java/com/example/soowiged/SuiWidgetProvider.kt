package com.example.soowiged

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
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

            // Widget par tap karne se turant refresh
            val intent = Intent(context, SuiWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.chart_image, pendingIntent)

            appWidgetManager.updateAppWidget(id, views)
        }

        // Ek baar abhi chart banao
        WorkManager.getInstance(context).enqueue(
            OneTimeWorkRequestBuilder<ChartWorker>().build()
        )
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            WorkManager.getInstance(context).enqueue(
                OneTimeWorkRequestBuilder<ChartWorker>().build()
            )
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        // Delete hue widget ka saved coin hata do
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

    companion object {
        const val ACTION_REFRESH = "com.example.soowiged.ACTION_REFRESH"
    }
}