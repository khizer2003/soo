package com.example.soowiged

object Coins {

    // The 10 coins (Binance pairs)
    val list = listOf(
        "XRPUSDT",
        "UNIUSDT",
        "ADAUSDT",
        "LINKUSDT",
        "ENAUSDT",
        "WIFUSDT",
        "DOGEUSDT",
        "DOTUSDT",
        "SUIUSDT",
        "BTCUSDT"
    )

    // Short name for the chart label, for example BTCUSDT becomes BTC
    fun shortName(pair: String): String {
        return pair.removeSuffix("USDT")
    }
}