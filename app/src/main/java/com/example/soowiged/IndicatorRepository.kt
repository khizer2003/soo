package com.example.soowiged

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class IndicatorRepository(private val dao: IndicatorDao) {

    // ---------- Observe ----------

    fun observeAll(): Flow<List<IndicatorEntity>> = dao.observeAll()

    fun observeEnabledIds(symbol: String): Flow<List<Long>> =
        dao.observeEnabledIds(symbol)

    suspend fun getEnabledForCoin(symbol: String): List<IndicatorEntity> =
        dao.getEnabledForCoin(symbol)

    // ---------- Enable / disable per coin ----------

    suspend fun setEnabled(symbol: String, indicatorId: Long, enabled: Boolean) {
        dao.setCoinIndicator(
            CoinIndicatorEntity(
                symbol = symbol,
                indicatorId = indicatorId,
                enabled = enabled
            )
        )
    }

    // ---------- CRUD ----------

    suspend fun add(name: String, code: String): Long =
        dao.insert(
            IndicatorEntity(
                name = name.trim(),
                code = code,
                isBuiltIn = false
            )
        )

    suspend fun update(id: Long, name: String, code: String) {
        val existing = dao.getById(id) ?: return
        dao.update(
            existing.copy(
                name = name.trim(),
                code = code,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun rename(id: Long, newName: String) {
        dao.rename(id, newName.trim())
    }

    suspend fun duplicate(id: Long): Long? {
        val existing = dao.getById(id) ?: return null
        val now = System.currentTimeMillis()
        return dao.insert(
            existing.copy(
                id = 0,
                name = existing.name + " (copy)",
                isBuiltIn = false,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    // Link rows are removed automatically by the Room cascade.
    suspend fun delete(id: Long) {
        dao.delete(id)
    }

    suspend fun getById(id: Long): IndicatorEntity? = dao.getById(id)

    // ---------- First-run seeding ----------

    suspend fun seedBuiltInsIfNeeded() {
        val hasBuiltIns = dao.observeAll().first().any { it.isBuiltIn }
        if (hasBuiltIns) return
        BUILT_INS.forEach { (name, code) ->
            dao.insert(
                IndicatorEntity(
                    name = name,
                    code = code,
                    isBuiltIn = true
                )
            )
        }
    }

    companion object {
        // Format: function indicator(open, high, low, close, volume, time, inputs) { return {...} }
        private val BUILT_INS: List<Pair<String, String>> = listOf(
            "SMA 20" to """
                function indicator(open, high, low, close, volume, time, inputs) {
                  return {
                    placement: "overlay",
                    lines: [{ name: "SMA 20", values: sma(close, 20), color: "#2962FF", width: 2 }]
                  };
                }
            """.trimIndent(),

            "EMA 50" to """
                function indicator(open, high, low, close, volume, time, inputs) {
                  return {
                    placement: "overlay",
                    lines: [{ name: "EMA 50", values: ema(close, 50), color: "#FF9800", width: 2 }]
                  };
                }
            """.trimIndent(),

            "RSI 14" to """
                function indicator(open, high, low, close, volume, time, inputs) {
                  return {
                    placement: "separate",
                    lines: [{ name: "RSI 14", values: rsi(close, 14), color: "#7E57C2", width: 2 }]
                  };
                }
            """.trimIndent(),

            "MACD 12 26 9" to """
                function indicator(open, high, low, close, volume, time, inputs) {
                  var m = macd(close, 12, 26, 9);
                  return {
                    placement: "separate",
                    lines: [
                      { name: "MACD", values: m.macd, color: "#2962FF", width: 2 },
                      { name: "Signal", values: m.signal, color: "#FF6D00", width: 2 }
                    ]
                  };
                }
            """.trimIndent()
        )
    }
}