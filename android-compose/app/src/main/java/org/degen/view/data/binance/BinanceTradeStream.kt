package org.degen.view.data.binance

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

internal sealed interface BinanceTradeEvent {
    data object Connected : BinanceTradeEvent
    data object Disconnected : BinanceTradeEvent
    data class Trade(val payload: String) : BinanceTradeEvent
}

private val binanceWebSocketClient = OkHttpClient.Builder()
    .pingInterval(20, TimeUnit.SECONDS)
    .build()

internal fun binanceAggregateTrades(symbol: String): Flow<BinanceTradeEvent> = flow {
    while (currentCoroutineContext().isActive) {
        try {
            binanceConnection(symbol).collect { emit(it) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emit(BinanceTradeEvent.Disconnected)
        }
        if (currentCoroutineContext().isActive) {
            emit(BinanceTradeEvent.Disconnected)
            delay(1_500)
        }
    }
}

private fun binanceConnection(symbol: String): Flow<BinanceTradeEvent> = callbackFlow {
    val request = Request.Builder()
        .url("wss://stream.binance.com:9443/ws/${symbol.lowercase()}@aggTrade")
        .build()
    val socket = binanceWebSocketClient.newWebSocket(request, object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            trySend(BinanceTradeEvent.Connected)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            trySend(BinanceTradeEvent.Trade(text))
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            trySend(BinanceTradeEvent.Disconnected)
            close()
        }

        override fun onFailure(webSocket: WebSocket, failure: Throwable, response: Response?) {
            trySend(BinanceTradeEvent.Disconnected)
            close(failure)
        }
    })
    awaitClose { socket.cancel() }
}.buffer(Channel.UNLIMITED)
