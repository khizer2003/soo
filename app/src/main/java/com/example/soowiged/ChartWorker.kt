package com.example.soowiged

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException

class ChartWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, SuiWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return Result.success()

            val prefs = context.getSharedPreferences("widget_prefs", Context.MODE_PRIVATE)
            val dao = AppDatabase.get(context).indicatorDao()

            // Same coin on several widgets: download candles and run indicators only once.
            val cache = HashMap<String, Pair<List<Candle>, List<IndicatorResult>>>()
            var failed = false

            for (id in ids) {
                // Saved coin of this widget; falls back to SUI if nothing is saved.
                val symbol = prefs.getString("coin_$id", null) ?: "SUIUSDT"

                val data = cache.getOrPut(symbol) {
                    try {
                        // 300 candles so that indicators have enough history;
                        // only the last 60 are drawn on the widget.
                        val candles = BinanceApi.getCandles(symbol, 300)
                        val indicatorCandles = candles.map {
                            IndicatorCandle(it.time, it.open, it.high, it.low, it.close, 0.0)
                        }
                        val results = mutableListOf<IndicatorResult>()
                        val enabled = try {
                            dao.getEnabledForCoin(symbol)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            emptyList()
                        }
                        for (ind in enabled) {
                            try {
                                results.add(IndicatorEngine.run(ind.code, indicatorCandles))
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                // A broken indicator must not stop the widget.
                            }
                        }
                        Pair(candles, results)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failed = true
                        Pair(emptyList(), emptyList())
                    }
                }

                val candles = data.first
                if (candles.size < 2) continue

                val visible = 60
                val start = (candles.size - visible).coerceAtLeast(0)
                val count = candles.size - start
                val bitmap = ChartDrawer.draw(
                    candles, Coins.shortName(symbol), 800, 400,
                    data.second, start, count
                )

                // Only the picture changes, so the widget does not flicker.
                val views = RemoteViews(context.packageName, R.layout.widget_layout)
                views.setImageViewBitmap(R.id.chart_image, bitmap)
                manager.partiallyUpdateAppWidget(id, views)
            }

            if (failed) Result.retry() else Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.retry()
        }
    }
}