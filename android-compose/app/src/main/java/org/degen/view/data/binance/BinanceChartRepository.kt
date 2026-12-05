package org.degen.view.data.binance

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.degen.view.ffi.AndroidCandle
import org.degen.view.ffi.applyBinanceAggTrade
import org.degen.view.ffi.fetchBinanceCandles
import org.degen.view.ffi.fetchBinanceCandlesBefore
import org.degen.view.ffi.historyCapacity as ffiHistoryCapacity
import org.degen.view.ffi.historyPageSize
import org.degen.view.ffi.historyRetryAfterMs as ffiHistoryRetryAfterMs

internal object BinanceChartRepository {
    suspend fun loadCandles(symbol: String, timeframe: String, count: UInt): List<AndroidCandle> =
        withContext(Dispatchers.IO) {
            fetchBinanceCandles(symbol, timeframe, count)
        }

    suspend fun loadOlderCandles(
        symbol: String,
        timeframe: String,
        beforeOpenTimeMs: Long,
    ): List<AndroidCandle> = withContext(Dispatchers.IO) {
        fetchBinanceCandlesBefore(symbol, timeframe, beforeOpenTimeMs, historyPageSize())
    }

    fun prependHistory(held: List<AndroidCandle>, page: List<AndroidCandle>): List<AndroidCandle> {
        val oldestOpenTime = held.firstOrNull()?.openTimeMs ?: return page
        val olderCandles = page.asSequence()
            .filter { it.openTimeMs < oldestOpenTime }
            .distinctBy { it.openTimeMs }
            .sortedBy { it.openTimeMs }
            .toList()
        return olderCandles + held
    }

    fun historyCapacity(): Int = ffiHistoryCapacity().toInt()

    fun historyRetryAfterMs(): Long = ffiHistoryRetryAfterMs().toLong()

    fun observeTrades(symbol: String): Flow<BinanceTradeEvent> = binanceAggregateTrades(symbol)

    suspend fun applyTrade(
        candle: AndroidCandle,
        timeframe: String,
        tradePayload: String
    ): AndroidCandle = withContext(Dispatchers.Default) {
        applyBinanceAggTrade(candle, timeframe, tradePayload)
    }
}
