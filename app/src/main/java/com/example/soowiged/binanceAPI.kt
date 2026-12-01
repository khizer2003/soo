package com.example.soowiged

import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

data class Candle(
    val time: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double
)

object BinanceApi {
    fun getCandles(symbol: String, limit: Int = 60): List<Candle> {
        val url = URL("https://api.binance.com/api/v3/klines?symbol=$symbol&interval=1h&limit=$limit")
        val conn = url.openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        try {
            val text = conn.inputStream.bufferedReader().readText()
            val arr = JSONArray(text)
            val list = mutableListOf<Candle>()
            for (i in 0 until arr.length()) {
                val k = arr.getJSONArray(i)
                list.add(
                    Candle(
                        time = k.getLong(0),
                        open = k.getString(1).toDouble(),
                        high = k.getString(2).toDouble(),
                        low = k.getString(3).toDouble(),
                        close = k.getString(4).toDouble()
                    )
                )
            }
            return list
        } finally {
            conn.disconnect()
        }
    }
}