package com.example.soowiged

import app.cash.quickjs.QuickJs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

/** Error shown to the user when a script fails. */
class IndicatorScriptException(message: String, val line: Int? = null) : Exception(message)

object IndicatorEngine {

    private const val TIMEOUT_MS = 2000L

    /**
     * Runs a script on the given candles. Always runs on a background thread.
     * New format: function indicator(open, high, low, close, volume, time, inputs) { ... }
     * Old format (still supported): top-level code that uses `candles` and ends with `return {...}`.
     */
    suspend fun run(
        code: String,
        candles: List<IndicatorCandle>,
        inputValues: Map<String, Double> = emptyMap()
    ): IndicatorResult = withContext(Dispatchers.Default) {
        try {
            withTimeout(TIMEOUT_MS) {
                execute(code, candles, inputValues)
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw IndicatorScriptException("Script took too long (more than 2 seconds)")
        }
    }

    private fun execute(
        code: String,
        candles: List<IndicatorCandle>,
        inputValues: Map<String, Double>
    ): IndicatorResult {
        val engine = QuickJs.create()
        try {
            val resultJson: String = try {
                engine.evaluate(buildPrelude(), "prelude.js")
                engine.evaluate(buildCandlesGlobal(candles), "candles.js")

                val isNewFormat = Regex("function\\s+indicator\\s*\\(").containsMatchIn(code)
                if (isNewFormat) {
                    engine.evaluate(code, "indicator.js")
                    val payload = buildPayload(candles, inputValues)
                    val call = "JSON.stringify(indicator.apply(null, $payload));"
                    engine.evaluate(call, "run.js") as? String
                        ?: throw IndicatorScriptException("Script returned nothing")
                } else {
                    // Old format: wrap the top-level code in a function so `return` works.
                    val wrapped = "function __legacy() {\n$code\n}\n" +
                            "JSON.stringify(__legacy());"
                    engine.evaluate(wrapped, "indicator.js") as? String
                        ?: throw IndicatorScriptException("Script returned nothing")
                }
            } catch (e: IndicatorScriptException) {
                throw e
            } catch (e: Exception) {
                throw toFriendlyError(e)
            }
            return parseResult(resultJson, candles.size)
        } finally {
            engine.close()
        }
    }

    // JS helpers available to every script. Same maths as IndicatorHelpers (TradingView style).
    private fun buildPrelude(): String = """
        function nz(v, d) { return (v === null || v === undefined || isNaN(v)) ? (d === undefined ? 0 : d) : v; }
        function na(v) { return v === null || v === undefined || isNaN(v); }
        function _nul(n) { var o = new Array(n); for (var i = 0; i < n; i++) o[i] = null; return o; }
        function sma(src, len) {
          var out = _nul(src.length), sum = 0, cnt = 0;
          for (var i = 0; i < src.length; i++) {
            var v = src[i];
            if (na(v)) { sum = 0; cnt = 0; continue; }
            sum += v; cnt++;
            if (cnt > len) { sum -= src[i - len]; cnt = len; }
            if (cnt === len) out[i] = sum / len;
          }
          return out;
        }
        function _ma(src, len, alpha) {
          var out = _nul(src.length), prev = null, sum = 0, cnt = 0;
          for (var i = 0; i < src.length; i++) {
            var v = src[i];
            if (na(v)) continue;
            if (prev === null) {
              sum += v; cnt++;
              if (cnt === len) { prev = sum / len; out[i] = prev; }
            } else {
              prev = alpha * v + (1 - alpha) * prev; out[i] = prev;
            }
          }
          return out;
        }
        function ema(src, len) { return _ma(src, len, 2 / (len + 1)); }
        function rma(src, len) { return _ma(src, len, 1 / len); }
        function wma(src, len) {
          var out = _nul(src.length), norm = len * (len + 1) / 2;
          for (var i = len - 1; i < src.length; i++) {
            var s = 0, ok = true;
            for (var j = 0; j < len; j++) { var v = src[i - j]; if (na(v)) { ok = false; break; } s += v * (len - j); }
            if (ok) out[i] = s / norm;
          }
          return out;
        }
        function change(src) {
          var out = _nul(src.length);
          for (var i = 1; i < src.length; i++) if (!na(src[i]) && !na(src[i-1])) out[i] = src[i] - src[i-1];
          return out;
        }
        function rsi(src, len) {
          var ch = change(src), up = [], dn = [];
          for (var i = 0; i < ch.length; i++) {
            up.push(na(ch[i]) ? null : Math.max(ch[i], 0));
            dn.push(na(ch[i]) ? null : Math.max(-ch[i], 0));
          }
          var au = rma(up, len), ad = rma(dn, len), out = _nul(src.length);
          for (var k = 0; k < src.length; k++) {
            if (au[k] === null || ad[k] === null) continue;
            if (ad[k] === 0) out[k] = 100;
            else if (au[k] === 0) out[k] = 0;
            else out[k] = 100 - 100 / (1 + au[k] / ad[k]);
          }
          return out;
        }
        function macd(src, fast, slow, sig) {
          fast = fast || 12; slow = slow || 26; sig = sig || 9;
          var f = ema(src, fast), s = ema(src, slow), line = _nul(src.length);
          for (var i = 0; i < src.length; i++) if (f[i] !== null && s[i] !== null) line[i] = f[i] - s[i];
          var signal = ema(line, sig), hist = _nul(src.length);
          for (var j = 0; j < src.length; j++) if (line[j] !== null && signal[j] !== null) hist[j] = line[j] - signal[j];
          return { macd: line, signal: signal, histogram: hist };
        }
        function stdev(src, len) {
          var out = _nul(src.length);
          for (var i = len - 1; i < src.length; i++) {
            var s = 0, ok = true;
            for (var j = 0; j < len; j++) { var v = src[i - j]; if (na(v)) { ok = false; break; } s += v; }
            if (!ok) continue;
            var m = s / len, q = 0;
            for (var k = 0; k < len; k++) { var d = src[i - k] - m; q += d * d; }
            out[i] = Math.sqrt(q / len);
          }
          return out;
        }
        function bollinger(src, len, mult) {
          len = len || 20; mult = (mult === undefined) ? 2 : mult;
          var b = sma(src, len), d = stdev(src, len), u = _nul(src.length), l = _nul(src.length);
          for (var i = 0; i < src.length; i++) if (b[i] !== null && d[i] !== null) { u[i] = b[i] + mult * d[i]; l[i] = b[i] - mult * d[i]; }
          return { basis: b, upper: u, lower: l };
        }
        function highest(src, len) {
          var out = _nul(src.length);
          for (var i = len - 1; i < src.length; i++) {
            var best = -Infinity, ok = true;
            for (var j = 0; j < len; j++) { var v = src[i - j]; if (na(v)) { ok = false; break; } if (v > best) best = v; }
            if (ok) out[i] = best;
          }
          return out;
        }
        function lowest(src, len) {
          var out = _nul(src.length);
          for (var i = len - 1; i < src.length; i++) {
            var best = Infinity, ok = true;
            for (var j = 0; j < len; j++) { var v = src[i - j]; if (na(v)) { ok = false; break; } if (v < best) best = v; }
            if (ok) out[i] = best;
          }
          return out;
        }
        function trueRange(high, low, close) {
          var out = [];
          for (var i = 0; i < high.length; i++) {
            if (i === 0) out.push(high[i] - low[i]);
            else out.push(Math.max(high[i] - low[i], Math.abs(high[i] - close[i-1]), Math.abs(low[i] - close[i-1])));
          }
          return out;
        }
        function atr(high, low, close, len) { return rma(trueRange(high, low, close), len); }
        function crossover(a, b) {
          var out = [false];
          for (var i = 1; i < a.length; i++) out.push(!na(a[i]) && !na(a[i-1]) && !na(b[i]) && !na(b[i-1]) && a[i] > b[i] && a[i-1] <= b[i-1]);
          return out;
        }
        function crossunder(a, b) {
          var out = [false];
          for (var i = 1; i < a.length; i++) out.push(!na(a[i]) && !na(a[i-1]) && !na(b[i]) && !na(b[i-1]) && a[i] < b[i] && a[i-1] >= b[i-1]);
          return out;
        }
    """.trimIndent()

    // Global `candles` array, used by old-format scripts: candles.map(c => c.close)
    private fun buildCandlesGlobal(candles: List<IndicatorCandle>): String {
        val arr = JSONArray()
        candles.forEach {
            val o = JSONObject()
            o.put("time", it.time)
            o.put("open", it.open)
            o.put("high", it.high)
            o.put("low", it.low)
            o.put("close", it.close)
            o.put("volume", it.volume)
            arr.put(o)
        }
        return "var candles = $arr;"
    }

    // Builds the argument list: [open, high, low, close, volume, time, inputs]
    private fun buildPayload(
        candles: List<IndicatorCandle>,
        inputValues: Map<String, Double>
    ): String {
        fun arr(f: (IndicatorCandle) -> Number): JSONArray {
            val a = JSONArray()
            candles.forEach { a.put(f(it)) }
            return a
        }
        val inputs = JSONObject()
        inputValues.forEach { (k, v) -> inputs.put(k, v) }

        val args = JSONArray()
        args.put(arr { it.open })
        args.put(arr { it.high })
        args.put(arr { it.low })
        args.put(arr { it.close })
        args.put(arr { it.volume })
        args.put(arr { it.time })
        args.put(inputs)
        return args.toString()
    }

    private fun parseResult(json: String, candleCount: Int): IndicatorResult {
        val root = try {
            JSONObject(json)
        } catch (e: Exception) {
            throw IndicatorScriptException("Script must return an object")
        }

        // Accepts placement: "overlay" / "separate" (new) or overlay: true / false (old).
        val placement = when {
            root.has("placement") -> when (root.optString("placement", "overlay").lowercase()) {
                "separate", "separate_pane", "pane" -> Placement.SEPARATE_PANE
                else -> Placement.OVERLAY
            }
            root.has("overlay") ->
                if (root.optBoolean("overlay", true)) Placement.OVERLAY else Placement.SEPARATE_PANE
            else -> Placement.OVERLAY
        }

        val lines = mutableListOf<IndicatorLine>()
        val linesJson = root.optJSONArray("lines") ?: JSONArray()
        for (i in 0 until linesJson.length()) {
            val l = linesJson.getJSONObject(i)
            val name = l.optString("name", "Line ${i + 1}")
            val valuesJson = l.optJSONArray("values")
                ?: throw IndicatorScriptException("Line \"$name\" has no values array")
            if (valuesJson.length() != candleCount) {
                throw IndicatorScriptException(
                    "Line \"$name\" has ${valuesJson.length()} values but there are $candleCount candles"
                )
            }
            val values = ArrayList<Double?>(candleCount)
            for (j in 0 until candleCount) {
                if (valuesJson.isNull(j)) {
                    values.add(null)
                } else {
                    val d = valuesJson.optDouble(j, Double.NaN)
                    if (d.isNaN() || d.isInfinite()) values.add(null) else values.add(d)
                }
            }
            lines.add(
                IndicatorLine(
                    name = name,
                    color = l.optString("color", "#2196F3"),
                    width = l.optDouble("width", 2.0).toFloat(),
                    values = values
                )
            )
        }

        val signals = mutableListOf<IndicatorSignal>()
        val signalsJson = root.optJSONArray("signals") ?: JSONArray()
        for (i in 0 until signalsJson.length()) {
            val s = signalsJson.getJSONObject(i)
            val index = s.optInt("index", -1)
            if (index < 0 || index >= candleCount) continue
            val type = if (s.optString("type", "bullish").lowercase() == "bearish")
                SignalType.BEARISH else SignalType.BULLISH
            val text = if (s.has("text") && !s.isNull("text")) s.getString("text") else null
            signals.add(IndicatorSignal(index, type, text))
        }

        val inputs = mutableListOf<IndicatorInput>()
        val inputsJson = root.optJSONArray("inputs") ?: JSONArray()
        for (i in 0 until inputsJson.length()) {
            val o = inputsJson.getJSONObject(i)
            inputs.add(IndicatorInput(o.optString("name", "input$i"), o.optDouble("defaultValue", 0.0)))
        }

        return IndicatorResult(placement, lines, signals, inputs)
    }

    // Turns a QuickJS error into a readable message with a line number when possible.
    private fun toFriendlyError(e: Exception): IndicatorScriptException {
        val raw = e.message ?: "Unknown script error"
        val lineMatch = Regex("indicator\\.js:(\\d+)").find(raw)
            ?: Regex("line (\\d+)", RegexOption.IGNORE_CASE).find(raw)
        val line = lineMatch?.groupValues?.get(1)?.toIntOrNull()
        val firstLine = raw.lines().firstOrNull()?.trim().orEmpty()
        val msg = if (line != null) "Line $line: $firstLine" else firstLine
        return IndicatorScriptException(msg, line)
    }
}