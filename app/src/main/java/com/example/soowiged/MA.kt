package com.example.soowiged

object MA {

    // Simple Moving Average (SMA)
    fun sma(values: List<Double>, period: Int): List<Double?> {
        val result = MutableList<Double?>(values.size) { null }
        for (i in values.indices) {
            if (i >= period - 1) {
                var sum = 0.0
                for (j in (i - period + 1)..i) {
                    sum += values[j]
                }
                result[i] = sum / period
            }
        }
        return result
    }

    // Exponential Moving Average (EMA)
    fun ema(values: List<Double>, period: Int): List<Double?> {
        val result = MutableList<Double?>(values.size) { null }
        if (values.size < period) return result

        val k = 2.0 / (period + 1)

        var sum = 0.0
        for (i in 0 until period) {
            sum += values[i]
        }
        var prev = sum / period
        result[period - 1] = prev

        for (i in period until values.size) {
            prev = values[i] * k + prev * (1 - k)
            result[i] = prev
        }
        return result
    }
}