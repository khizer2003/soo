package com.example.soowiged

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput

@Composable
fun ZoomableChart(
    candles: List<Candle>,
    coinName: String,
    modifier: Modifier = Modifier
) {
    var visibleCount by remember(coinName) { mutableFloatStateOf(60f) }
    var scrollBack by remember(coinName) { mutableFloatStateOf(0f) }
    var widthPx by remember { mutableFloatStateOf(1f) }

    val green = Color(0xFF26A69A)
    val red = Color(0xFFEF5350)
    val yellow = Color(0xFFFFD54F)
    val blue = Color(0xFF42A5F5)

    val closes = remember(candles) { candles.map { it.close } }
    val ema9 = remember(candles) { MA.ema(closes, 9) }
    val ema21 = remember(candles) { MA.ema(closes, 21) }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(candles.size) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val total = candles.size.toFloat()
                    visibleCount = (visibleCount / zoom).coerceIn(10f, total)
                    val candlesPerPixel = visibleCount / widthPx
                    scrollBack = (scrollBack + pan.x * candlesPerPixel)
                        .coerceIn(0f, (total - visibleCount).coerceAtLeast(0f))
                }
            }
    ) {
        widthPx = size.width
        drawRect(Color(0xFF131722))
        if (candles.size < 2) return@Canvas

        val emptySlots = 3
        val count = visibleCount.toInt().coerceAtLeast(10)
        val endIndex = (candles.size - scrollBack.toInt()).coerceIn(2, candles.size)
        val startIndex = (endIndex - count).coerceAtLeast(0)
        val visible = candles.subList(startIndex, endIndex)

        var maxPrice = visible.maxOf { it.high }
        var minPrice = visible.minOf { it.low }
        val pad = (maxPrice - minPrice) * 0.08
        maxPrice += pad
        minPrice -= pad
        val range = (maxPrice - minPrice).coerceAtLeast(1e-9)

        val topSpace = 40f
        val chartHeight = size.height - topSpace - 10f
        val slot = size.width / (visible.size + emptySlots)

        fun yOf(price: Double): Float =
            (topSpace + ((maxPrice - price) / range * chartHeight)).toFloat()

        fun xOf(i: Int): Float = slot * i + slot / 2

        for (i in visible.indices) {
            val c = visible[i]
            val color = if (c.close >= c.open) green else red
            val x = xOf(i)
            drawLine(color, Offset(x, yOf(c.high)), Offset(x, yOf(c.low)), strokeWidth = 2f)
            val top = yOf(maxOf(c.open, c.close))
            var bottom = yOf(minOf(c.open, c.close))
            if (bottom - top < 1.5f) bottom = top + 1.5f
            drawRect(
                color = color,
                topLeft = Offset(x - slot * 0.35f, top),
                size = Size(slot * 0.7f, bottom - top)
            )
        }

        fun drawMA(values: List<Double?>, color: Color) {
            val path = Path()
            var started = false
            for (i in visible.indices) {
                val v = values.getOrNull(startIndex + i) ?: continue
                if (!started) {
                    path.moveTo(xOf(i), yOf(v))
                    started = true
                } else {
                    path.lineTo(xOf(i), yOf(v))
                }
            }
            drawPath(path, color, style = Stroke(width = 3f))
        }
        drawMA(ema9, yellow)
        drawMA(ema21, blue)

        val paint = android.graphics.Paint().apply {
            this.color = android.graphics.Color.WHITE
            textSize = 32f
            isAntiAlias = true
        }
        drawContext.canvas.nativeCanvas.drawText(
            "$coinName 1h  ${candles.last().close}", 12f, 30f, paint
        )
    }
}