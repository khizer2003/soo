package com.example.soowiged

import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

data class NewsItem(
    val id: String,
    val direction: String,
    val confidence: Int,
    val title: String,
    val summary: String,
    val why: String,
    val coins: List<String>,
    val source: String,
    val link: String,
    val duration: String,
    val published: Long
)

object NewsRepository {

    private const val NEWS_URL =
        "https://raw.githubusercontent.com/khizer2003/soo/refs/heads/master/news/news.json"

    // Blocking call: run it on Dispatchers.IO
    fun fetch(): List<NewsItem> {
        val conn = URL(NEWS_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        try {
            val text = conn.inputStream.bufferedReader().readText()
            val arr = JSONArray(text)
            val list = mutableListOf<NewsItem>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val coins = mutableListOf<String>()
                val coinsArr = o.optJSONArray("coins")
                if (coinsArr != null) {
                    for (j in 0 until coinsArr.length()) {
                        coins.add(coinsArr.optString(j))
                    }
                }
                list.add(
                    NewsItem(
                        id = o.optString("id"),
                        direction = o.optString("direction", "neutral"),
                        confidence = o.optDouble("confidence", 0.0).toInt(),
                        title = o.optString("title"),
                        summary = o.optString("summary"),
                        why = o.optString("why"),
                        coins = coins,
                        source = o.optString("source"),
                        link = o.optString("link"),
                        duration = o.optString("duration", ""),
                        published = o.optLong("published", 0L)
                    )
                )
            }
            return list
        } finally {
            conn.disconnect()
        }
    }

    // Weighted bullish percentage: each news counts by its confidence.
    // Returns a value from 0 to 100, or null if there is no news.
    fun bullishPercent(items: List<NewsItem>): Int? {
        var bullish = 0.0
        var total = 0.0
        for (n in items) {
            if (n.direction == "bullish") bullish += n.confidence
            if (n.direction == "bullish" || n.direction == "bearish") total += n.confidence
        }
        if (total <= 0.0) return null
        return Math.round(bullish * 100.0 / total).toInt()
    }
}