package org.degen.view.data.binance

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.degen.view.ffi.AndroidCandle
import org.degen.view.ffi.applyBinanceAggTrade
import org.degen.view.ffi.fetchBinanceCandles

internal object BinanceChartRepository {
    suspend fun loadCandles(symbol: String, timeframe: String, count: UInt): List<AndroidCandle> =
        withContext(Dispatchers.IO) {
            fetchBinanceCandles(symbol, timeframe, count)
        }

    fun observeTrades(symbol: String): Flow<BinanceTradeEvent> = binanceAggregateTrades(symbol)

    suspend fun applyTrade(
        candle: AndroidCandle,
        timeframe: String,
        tradePayload: String
    ): AndroidCandle = withContext(Dispatchers.Default) {
        applyBinanceAggTrade(candle, timeframe, tradePayload)
    }
}
