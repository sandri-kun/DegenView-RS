package org.degen.view.data.pine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.degen.view.ffi.AndroidCandle
import org.degen.view.ffi.PineIndicatorOutput
import org.degen.view.ffi.PineInput
import org.degen.view.ffi.pineIndicatorInputs
import org.degen.view.ffi.runPineIndicator
import org.json.JSONArray
import org.json.JSONObject

internal object PineChartRepository {
    suspend fun inputs(source: String): List<PineInput> = withContext(Dispatchers.Default) {
        pineIndicatorInputs(source)
    }

    suspend fun run(
        source: String,
        candles: List<AndroidCandle>,
        symbol: String,
        timeframe: String,
        inputsJson: String,
    ): PineIndicatorOutput = withContext(Dispatchers.Default) {
        val candlesJson = JSONArray().apply {
            candles.forEach { candle ->
                put(JSONObject().apply {
                    put("open_time_ms", candle.openTimeMs)
                    put("open", candle.open)
                    put("high", candle.high)
                    put("low", candle.low)
                    put("close", candle.close)
                    put("volume", candle.volume)
                })
            }
        }.toString()
        runPineIndicator(
            source = source,
            candlesJson = candlesJson,
            symbol = symbol,
            timeframe = timeframe,
            inputJson = inputsJson,
            nowMs = System.currentTimeMillis(),
        )
    }
}
