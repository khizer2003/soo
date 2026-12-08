package com.example.soowiged

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * TradingView-matching helper functions.
 * All series are List<Double?> with one value per candle, null where not available.
 */
object IndicatorHelpers {

    // ---------- Simple Moving Average ----------
    fun sma(src: List<Double?>, length: Int): List<Double?> {
        val out = MutableList<Double?>(src.size) { null }
        if (length <= 0) return out
        var sum = 0.0
        var count = 0
        for (i in src.indices) {
            val v = src[i]
            if (v == null) {
                sum = 0.0
                count = 0
                continue
            }
            sum += v
            count++
            if (count > length) {
                sum -= src[i - length]!!
                count = length
            }
            if (count == length) out[i] = sum / length
        }
        return out
    }

    // ---------- Exponential Moving Average ----------
    // TradingView seeds EMA with the SMA of the first `length` values.
    fun ema(src: List<Double?>, length: Int): List<Double?> {
        val out = MutableList<Double?>(src.size) { null }
        if (length <= 0) return out
        val alpha = 2.0 / (length + 1)
        var prev: Double? = null
        var sum = 0.0
        var count = 0
        for (i in src.indices) {
            val v = src[i] ?: continue
            if (prev == null) {
                sum += v
                count++
                if (count == length) {
                    prev = sum / length
                    out[i] = prev
                }
            } else {
                prev = alpha * v + (1 - alpha) * prev
                out[i] = prev
            }
        }
        return out
    }

    // ---------- RMA (Wilder's smoothing) ----------
    fun rma(src: List<Double?>, length: Int): List<Double?> {
        val out = MutableList<Double?>(src.size) { null }
        if (length <= 0) return out
        val alpha = 1.0 / length
        var prev: Double? = null
        var sum = 0.0
        var count = 0
        for (i in src.indices) {
            val v = src[i] ?: continue
            if (prev == null) {
                sum += v
                count++
                if (count == length) {
                    prev = sum / length
                    out[i] = prev
                }
            } else {
                prev = alpha * v + (1 - alpha) * prev
                out[i] = prev
            }
        }
        return out
    }

    // ---------- Weighted Moving Average ----------
    fun wma(src: List<Double?>, length: Int): List<Double?> {
        val out = MutableList<Double?>(src.size) { null }
        if (length <= 0) return out
        val norm = length * (length + 1) / 2.0
        for (i in length - 1 until src.size) {
            var sum = 0.0
            var ok = true
            for (j in 0 until length) {
                val v = src[i - j]
                if (v == null) { ok = false; break }
                sum += v * (length - j)
            }
            if (ok) out[i] = sum / norm
        }
        return out
    }

    // ---------- Change helpers ----------
    fun change(src: List<Double?>): List<Double?> {
        val out = MutableList<Double?>(src.size) { null }
        for (i in 1 until src.size) {
            val a = src[i]
            val b = src[i - 1]
            if (a != null && b != null) out[i] = a - b
        }
        return out
    }

    // ---------- RSI ----------
    fun rsi(src: List<Double?>, length: Int): List<Double?> {
        val ch = change(src)
        val up = ch.map { it?.let { c -> max(c, 0.0) } }
        val down = ch.map { it?.let { c -> max(-c, 0.0) } }
        val avgUp = rma(up, length)
        val avgDown = rma(down, length)
        return List(src.size) { i ->
            val u = avgUp[i]
            val d = avgDown[i]
            if (u == null || d == null) null
            else if (d == 0.0) 100.0
            else if (u == 0.0) 0.0
            else 100.0 - 100.0 / (1.0 + u / d)
        }
    }

    // ---------- True Range and ATR ----------
    fun trueRange(high: List<Double>, low: List<Double>, close: List<Double>): List<Double?> {
        return List(high.size) { i ->
            if (i == 0) high[i] - low[i]
            else maxOf(
                high[i] - low[i],
                abs(high[i] - close[i - 1]),
                abs(low[i] - close[i - 1])
            )
        }
    }

    fun atr(high: List<Double>, low: List<Double>, close: List<Double>, length: Int): List<Double?> {
        return rma(trueRange(high, low, close), length)
    }

    // ---------- MACD ----------
    data class MacdResult(
        val macd: List<Double?>,
        val signal: List<Double?>,
        val histogram: List<Double?>
    )

    fun macd(src: List<Double?>, fast: Int = 12, slow: Int = 26, signalLen: Int = 9): MacdResult {
        val fastEma = ema(src, fast)
        val slowEma = ema(src, slow)
        val macdLine = List(src.size) { i ->
            val f = fastEma[i]
            val s = slowEma[i]
            if (f != null && s != null) f - s else null
        }
        val signal = ema(macdLine, signalLen)
        val hist = List(src.size) { i ->
            val m = macdLine[i]
            val s = signal[i]
            if (m != null && s != null) m - s else null
        }
        return MacdResult(macdLine, signal, hist)
    }

    // ---------- Standard deviation (population, like ta.stdev) ----------
    fun stdev(src: List<Double?>, length: Int): List<Double?> {
        val out = MutableList<Double?>(src.size) { null }
        if (length <= 0) return out
        for (i in length - 1 until src.size) {
            var sum = 0.0
            var ok = true
            for (j in 0 until length) {
                val v = src[i - j]
                if (v == null) { ok = false; break }
                sum += v
            }
            if (!ok) continue
            val mean = sum / length
            var sq = 0.0
            for (j in 0 until length) {
                val d = src[i - j]!! - mean
                sq += d * d
            }
            out[i] = sqrt(sq / length)
        }
        return out
    }

    // ---------- Bollinger Bands ----------
    data class BollingerResult(
        val basis: List<Double?>,
        val upper: List<Double?>,
        val lower: List<Double?>
    )

    fun bollinger(src: List<Double?>, length: Int = 20, mult: Double = 2.0): BollingerResult {
        val basis = sma(src, length)
        val dev = stdev(src, length)
        val upper = List(src.size) { i ->
            val b = basis[i]; val d = dev[i]
            if (b != null && d != null) b + mult * d else null
        }
        val lower = List(src.size) { i ->
            val b = basis[i]; val d = dev[i]
            if (b != null && d != null) b - mult * d else null
        }
        return BollingerResult(basis, upper, lower)
    }

    // ---------- Highest / Lowest ----------
    fun highest(src: List<Double?>, length: Int): List<Double?> {
        val out = MutableList<Double?>(src.size) { null }
        if (length <= 0) return out
        for (i in length - 1 until src.size) {
            var best = Double.NEGATIVE_INFINITY
            var ok = true
            for (j in 0 until length) {
                val v = src[i - j]
                if (v == null) { ok = false; break }
                if (v > best) best = v
            }
            if (ok) out[i] = best
        }
        return out
    }

    fun lowest(src: List<Double?>, length: Int): List<Double?> {
        val out = MutableList<Double?>(src.size) { null }
        if (length <= 0) return out
        for (i in length - 1 until src.size) {
            var best = Double.POSITIVE_INFINITY
            var ok = true
            for (j in 0 until length) {
                val v = src[i - j]
                if (v == null) { ok = false; break }
                if (v < best) best = v
            }
            if (ok) out[i] = best
        }
        return out
    }

    // ---------- Stochastic ----------
    data class StochResult(val k: List<Double?>, val d: List<Double?>)

    fun stochastic(
        high: List<Double>,
        low: List<Double>,
        close: List<Double>,
        kLength: Int = 14,
        kSmooth: Int = 1,
        dSmooth: Int = 3
    ): StochResult {
        val hh = highest(high, kLength)
        val ll = lowest(low, kLength)
        val raw = List(close.size) { i ->
            val h = hh[i]; val l = ll[i]
            if (h == null || l == null) null
            else if (h == l) 0.0
            else 100.0 * (close[i] - l) / (h - l)
        }
        val k = if (kSmooth > 1) sma(raw, kSmooth) else raw
        val d = sma(k, dSmooth)
        return StochResult(k, d)
    }

    // ---------- Crossover / Crossunder ----------
    fun crossover(a: List<Double?>, b: List<Double?>): List<Boolean> {
        return List(a.size) { i ->
            if (i == 0) false
            else {
                val a0 = a[i]; val a1 = a[i - 1]
                val b0 = b[i]; val b1 = b[i - 1]
                a0 != null && a1 != null && b0 != null && b1 != null &&
                        a0 > b0 && a1 <= b1
            }
        }
    }

    fun crossunder(a: List<Double?>, b: List<Double?>): List<Boolean> {
        return List(a.size) { i ->
            if (i == 0) false
            else {
                val a0 = a[i]; val a1 = a[i - 1]
                val b0 = b[i]; val b1 = b[i - 1]
                a0 != null && a1 != null && b0 != null && b1 != null &&
                        a0 < b0 && a1 >= b1
            }
        }
    }
}