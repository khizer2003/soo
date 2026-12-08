package com.example.soowiged

// Data of one candle
data class IndicatorCandle(
    val time: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double
)

// चार्ट पर बनने वाली एक लाइन
// values में हर कैंडल के लिए एक वैल्यू होती है, जहाँ उपलब्ध नहीं वहाँ null
data class IndicatorLine(
    val name: String,
    val color: String,
    val width: Float,
    val values: List<Double?>
)

// सिग्नल का प्रकार
enum class SignalType {
    BULLISH,
    BEARISH
}

// कैंडल पर तीर वाला सिग्नल
data class IndicatorSignal(
    val index: Int,
    val type: SignalType,
    val text: String? = null
)

// इंडिकेटर कहाँ बनेगा
enum class Placement {
    OVERLAY,
    SEPARATE_PANE
}

// यूज़र के बदलने लायक सेटिंग, जैसे period
data class IndicatorInput(
    val name: String,
    val defaultValue: Double
)

// स्क्रिप्ट का पूरा नतीजा
data class IndicatorResult(
    val placement: Placement,
    val lines: List<IndicatorLine>,
    val signals: List<IndicatorSignal> = emptyList(),
    val inputs: List<IndicatorInput> = emptyList()
)