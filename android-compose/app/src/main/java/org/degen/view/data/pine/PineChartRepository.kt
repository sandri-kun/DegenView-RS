package org.degen.view.data.pine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.degen.view.ffi.AndroidCandle
import org.degen.view.ffi.PineIndicatorOutput
import org.degen.view.ffi.PineInput
import org.degen.view.ffi.pineIndicatorInputs
import org.degen.view.ffi.runPineIndicator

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
        runPineIndicator(
            source = source,
            candles = candles,
            symbol = symbol,
            timeframe = timeframe,
            inputJson = inputsJson,
            nowMs = System.currentTimeMillis(),
        )
    }
}
