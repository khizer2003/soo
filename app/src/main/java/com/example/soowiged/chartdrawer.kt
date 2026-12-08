package com.example.soowiged

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path

object ChartDrawer {

    fun draw(
        candles: List<Candle>,
        coinName: String = "SUI",
        width: Int = 800,
        height: Int = 400,
        results: List<IndicatorResult> = emptyList(),
        startIndex: Int = 0,
        visibleCount: Int = candles.size
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor("#131722"))

        if (candles.size < 2) return bitmap

        // Visible window: [from, to)
        val count = visibleCount.coerceIn(5, candles.size)
        val from = startIndex.coerceIn(0, candles.size - count)
        val to = from + count

        val overlays = results.filter { it.placement == Placement.OVERLAY }
        val panes = results.filter { it.placement == Placement.SEPARATE_PANE }

        val topSpace = 30f
        val bottomPad = 10f
        val paneGap = 6f
        val paneHeight = if (panes.isEmpty()) 0f else minOf(height * 0.22f, 110f)
        val panesTotal = panes.size * (paneHeight + paneGap)
        val priceHeight = height - topSpace - bottomPad - panesTotal

        // CHANGED: was (count + 3). The extra slots are the empty space right of the last candle.
        val slot = width.toFloat() / (count + 8)

        // x position of a candle, relative to the visible window
        fun xOf(i: Int): Float = slot * (i - from) + slot / 2

        // ---------- Price range (visible candles + visible overlay values) ----------
        var maxPrice = Double.NEGATIVE_INFINITY
        var minPrice = Double.POSITIVE_INFINITY
        for (i in from until to) {
            val c = candles[i]
            if (c.high > maxPrice) maxPrice = c.high
            if (c.low < minPrice) minPrice = c.low
        }
        for (r in overlays) for (line in r.lines) {
            for (i in from until minOf(to, line.values.size)) {
                val v = line.values[i]
                if (v != null) {
                    if (v > maxPrice) maxPrice = v
                    if (v < minPrice) minPrice = v
                }
            }
        }
        val pad = (maxPrice - minPrice) * 0.08
        maxPrice += pad
        minPrice -= pad
        val range = (maxPrice - minPrice).coerceAtLeast(1e-9)

        fun yOf(price: Double): Float =
            (topSpace + ((maxPrice - price) / range * priceHeight)).toFloat()

        val green = Paint().apply { color = Color.parseColor("#26A69A"); strokeWidth = 2f; isAntiAlias = true }
        val red = Paint().apply { color = Color.parseColor("#EF5350"); strokeWidth = 2f; isAntiAlias = true }

        // ---------- Candles ----------
        for (i in from until to) {
            val c = candles[i]
            val paint = if (c.close >= c.open) green else red
            val x = xOf(i)
            canvas.drawLine(x, yOf(c.high), x, yOf(c.low), paint)
            val top = yOf(maxOf(c.open, c.close))
            var bottom = yOf(minOf(c.open, c.close))
            if (bottom - top < 1.5f) bottom = top + 1.5f
            canvas.drawRect(x - slot * 0.35f, top, x + slot * 0.35f, bottom, paint)
        }

        // ---------- Overlay lines ----------
        for (r in overlays) {
            for (line in r.lines) {
                drawSeries(canvas, line, from, to, ::xOf, ::yOf)
            }
        }

        // ---------- Signals (arrows) ----------
        for (r in overlays) {
            for (s in r.signals) {
                if (s.index < from || s.index >= to) continue
                val c = candles[s.index]
                val x = xOf(s.index)
                val size = (slot * 0.9f).coerceIn(8f, 18f)
                val p = Paint().apply { isAntiAlias = true; style = Paint.Style.FILL }
                val path = Path()
                if (s.type == SignalType.BULLISH) {
                    p.color = Color.parseColor("#26A69A")
                    val tipY = yOf(c.low) + 6f
                    path.moveTo(x, tipY)
                    path.lineTo(x - size / 2, tipY + size)
                    path.lineTo(x + size / 2, tipY + size)
                } else {
                    p.color = Color.parseColor("#EF5350")
                    val tipY = yOf(c.high) - 6f
                    path.moveTo(x, tipY)
                    path.lineTo(x - size / 2, tipY - size)
                    path.lineTo(x + size / 2, tipY - size)
                }
                path.close()
                canvas.drawPath(path, p)
            }
        }

        // ---------- Separate panes ----------
        val labelPaint = Paint().apply {
            color = Color.parseColor("#B2B5BE")
            textSize = 18f
            isAntiAlias = true
        }
        val borderPaint = Paint().apply {
            color = Color.parseColor("#2A2E39")
            strokeWidth = 1.5f
            style = Paint.Style.STROKE
        }
        var paneTop = topSpace + priceHeight + paneGap
        for (r in panes) {
            val paneBottom = paneTop + paneHeight
            canvas.drawRect(0f, paneTop, width.toFloat(), paneBottom, borderPaint)

            var pMax = Double.NEGATIVE_INFINITY
            var pMin = Double.POSITIVE_INFINITY
            for (line in r.lines) {
                for (i in from until minOf(to, line.values.size)) {
                    val v = line.values[i]
                    if (v != null) {
                        if (v > pMax) pMax = v
                        if (v < pMin) pMin = v
                    }
                }
            }
            if (pMax.isInfinite() || pMin.isInfinite()) {
                paneTop = paneBottom + paneGap
                continue
            }
            val pPad = ((pMax - pMin) * 0.1).coerceAtLeast(1e-9)
            pMax += pPad
            pMin -= pPad
            val pRange = (pMax - pMin).coerceAtLeast(1e-9)
            val top = paneTop
            val h = paneHeight
            fun paneY(v: Double): Float = (top + ((pMax - v) / pRange * h)).toFloat()

            for (line in r.lines) {
                drawSeries(canvas, line, from, to, ::xOf, ::paneY)
            }

            val label = r.lines.joinToString(" ") { it.name }
            canvas.drawText(label, 8f, paneTop + 20f, labelPaint)

            paneTop = paneBottom + paneGap
        }

        // ---------- Title ----------
        val textPaint = Paint().apply {
            color = Color.WHITE
            textSize = 24f
            isAntiAlias = true
        }
        canvas.drawText("$coinName 1h ${candles.last().close}", 10f, 24f, textPaint)

        return bitmap
    }

    private fun drawSeries(
        canvas: Canvas,
        line: IndicatorLine,
        from: Int,
        to: Int,
        xOf: (Int) -> Float,
        yOf: (Double) -> Float
    ) {
        val linePaint = Paint().apply {
            color = try {
                Color.parseColor(line.color)
            } catch (e: IllegalArgumentException) {
                Color.parseColor("#2196F3")
            }
            strokeWidth = line.width.coerceAtLeast(1f) * 1.5f
            style = Paint.Style.STROKE
            isAntiAlias = true
        }
        val path = Path()
        var started = false
        // Start one candle before the window so the line enters from the left edge.
        val begin = maxOf(0, from - 1)
        val end = minOf(to + 1, line.values.size)
        for (i in begin until end) {
            val v = line.values[i]
            if (v == null) {
                started = false
                continue
            }
            if (!started) {
                path.moveTo(xOf(i), yOf(v))
                started = true
            } else {
                path.lineTo(xOf(i), yOf(v))
            }
        }
        canvas.drawPath(path, linePaint)
    }
}