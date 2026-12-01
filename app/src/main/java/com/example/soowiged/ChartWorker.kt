package com.example.soowiged

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import androidx.work.Worker
import androidx.work.WorkerParameters

class ChartWorker(
    private val appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        return try {
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(
                ComponentName(appContext, SuiWidgetProvider::class.java)
            )
            val prefs = appContext.getSharedPreferences("widget_prefs", Context.MODE_PRIVATE)

            var anyFailed = false

            for (id in ids) {
                try {
                    // Is widget ka coin padho, na mile to SUIUSDT
                    val pair = prefs.getString("coin_$id", "SUIUSDT") ?: "SUIUSDT"

                    // 1. Binance se candles lao
                    val candles = BinanceApi.getCandles(pair, 60)

                    // 2. Chart banao
                    val bitmap = ChartDrawer.draw(candles, Coins.shortName(pair), 800, 400)

                    // 3. Sirf is widget par lagao
                    val views = RemoteViews(appContext.packageName, R.layout.widget_layout)
                    views.setImageViewBitmap(R.id.chart_image, bitmap)
                    manager.updateAppWidget(id, views)
                } catch (e: Exception) {
                    e.printStackTrace()
                    anyFailed = true
                }
            }

            if (anyFailed) Result.retry() else Result.success()
        } catch (e: Exception) {
            e.printStackTrace()
            Result.retry()
        }
    }
}