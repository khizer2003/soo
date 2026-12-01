package com.example.soowiged

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path

object ChartDrawer {

    // coinName example: "SUI", "BTC"
    fun draw(
        candles: List<Candle>,
        coinName: String = "SUI",
        width: Int = 800,
        height: Int = 400
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor("#131722"))

        if (candles.size < 2) return bitmap

        val closes = candles.map { it.close }
        val ema9 = MA.ema(closes, 9)
        val ema21 = MA.ema(closes, 21)

        // upar-neeche ki range nikalo
        var maxPrice = candles.maxOf { it.high }
        var minPrice = candles.minOf { it.low }
        val pad = (maxPrice - minPrice) * 0.08
        maxPrice += pad
        minPrice -= pad
        val range = maxPrice - minPrice

        val topSpace = 30f
        val chartHeight = height - topSpace - 10f

        // Right side khali jagah: 3 candle ke barabar
        val emptySlots = 3
        val slot = width.toFloat() / (candles.size + emptySlots)

        fun yOf(price: Double): Float {
            return (topSpace + ((maxPrice - price) / range * chartHeight)).toFloat()
        }

        fun xOf(i: Int): Float = slot * i + slot / 2

        val green = Paint().apply { color = Color.parseColor("#26A69A"); strokeWidth = 2f; isAntiAlias = true }
        val red = Paint().apply { color = Color.parseColor("#EF5350"); strokeWidth = 2f; isAntiAlias = true }

        // candles
        for (i in candles.indices) {
            val c = candles[i]
            val paint = if (c.close >= c.open) green else red
            val x = xOf(i)
            canvas.drawLine(x, yOf(c.high), x, yOf(c.low), paint)
            val top = yOf(maxOf(c.open, c.close))
            var bottom = yOf(minOf(c.open, c.close))
            if (bottom - top < 1.5f) bottom = top + 1.5f
            canvas.drawRect(x - slot * 0.35f, top, x + slot * 0.35f, bottom, paint)
        }

        // moving average lines
        fun drawLine(values: List<Double?>, colorHex: String) {
            val linePaint = Paint().apply {
                color = Color.parseColor(colorHex)
                strokeWidth = 3f
                style = Paint.Style.STROKE
                isAntiAlias = true
            }
            val path = Path()
            var started = false
            for (i in values.indices) {
                val v = values[i] ?: continue
                if (!started) {
                    path.moveTo(xOf(i), yOf(v))
                    started = true
                } else {
                    path.lineTo(xOf(i), yOf(v))
                }
            }
            canvas.drawPath(path, linePaint)
        }

        drawLine(ema9, "#FFD54F")   // peela = EMA 9
        drawLine(ema21, "#42A5F5")  // neela = EMA 21

        // upar likha hua text
        val textPaint = Paint().apply {
            color = Color.WHITE
            textSize = 24f
            isAntiAlias = true
        }
        val last = candles.last().close
        canvas.drawText("$coinName 1h $last", 10f, 24f, textPaint)

        return bitmap
    }
}