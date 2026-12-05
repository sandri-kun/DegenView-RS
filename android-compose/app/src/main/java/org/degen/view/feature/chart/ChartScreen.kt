package org.degen.view.feature.chart

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import org.degen.view.R
import org.degen.view.data.binance.BinanceTradeEvent
import org.degen.view.data.binance.binanceAggregateTrades
import org.degen.view.feature.chart.model.ChartViewport
import org.degen.view.feature.chart.ui.CandlestickChart
import org.degen.view.feature.chart.ui.ChartColors.AxisColor
import org.degen.view.feature.chart.ui.ChartHeader
import org.degen.view.feature.chart.ui.ChartInstrumentBar
import org.degen.view.feature.chart.ui.TimeframeSelector
import org.degen.view.feature.chart.ui.chartGestures
import org.degen.view.feature.navigation.AndroidBottomNavigationBar
import org.degen.view.feature.navigation.AndroidDestination
import org.degen.view.feature.navigation.DestinationPlaceholder
import org.degen.view.ffi.AndroidCandle
import org.degen.view.ffi.applyBinanceAggTrade
import org.degen.view.ffi.fetchBinanceCandles
import java.text.NumberFormat
import java.util.Locale

private val Timeframes = listOf("1m", "5m", "15m", "1h", "4h", "1d")

@Composable
fun ChartScreen() {
    var timeframeIndex by remember { mutableIntStateOf(2) }
    var candles by remember { mutableStateOf<List<AndroidCandle>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var liveConnected by remember { mutableStateOf(false) }
    var dataTimeframe by remember { mutableStateOf<String?>(null) }
    var requestId by remember { mutableIntStateOf(0) }
    var viewport by remember { mutableStateOf(ChartViewport()) }
    var destination by remember { mutableStateOf(AndroidDestination.Chart) }
    val timeframe = Timeframes[timeframeIndex]
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(timeframe, requestId) {
        loading = true
        error = false
        try {
            val response = withContext(Dispatchers.IO) {
                fetchBinanceCandles("BTCUSDT", timeframe, 160u)
            }
            candles = response
            dataTimeframe = timeframe
            viewport = ChartViewport()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = true
        } finally {
            loading = false
        }
    }

    LaunchedEffect(timeframe, dataTimeframe, lifecycleOwner) {
        if (dataTimeframe != timeframe) {
            liveConnected = false
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            liveConnected = false
            try {
                binanceAggregateTrades("BTCUSDT").collect { event ->
                    when (event) {
                        BinanceTradeEvent.Connected -> liveConnected = true
                        BinanceTradeEvent.Disconnected -> liveConnected = false
                        is BinanceTradeEvent.Trade -> {
                            val current = candles.lastOrNull() ?: return@collect
                            val updated = try {
                                withContext(Dispatchers.Default) {
                                    applyBinanceAggTrade(current, timeframe, event.payload)
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                return@collect
                            }
                            when {
                                updated.openTimeMs == current.openTimeMs -> {
                                    candles = candles.dropLast(1) + updated
                                }
                                updated.openTimeMs > current.openTimeMs -> {
                                    val next = candles + updated
                                    val excess = (next.size - 500).coerceAtLeast(0)
                                    candles = if (excess > 0) next.drop(excess) else next
                                    if (viewport.panBars > 0.0) {
                                        viewport = viewport.copy(
                                            panBars = (viewport.panBars + 1.0 - excess).coerceAtLeast(0.0)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } finally {
                liveConnected = false
            }
        }
    }

    val latest = candles.lastOrNull()
    val previous = candles.getOrNull(candles.lastIndex - 1)
    val change = if (latest != null && previous != null && previous.close != 0.0) {
        (latest.close - previous.close) / previous.close * 100.0
    } else 0.0
    val numberFormat = remember { NumberFormat.getNumberInstance(Locale.getDefault()).apply { maximumFractionDigits = 2 } }
    Column(
        Modifier.fillMaxSize()
            .background(ChartBackground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        if (destination == AndroidDestination.Chart) {
            ChartHeader(
                latest = latest,
                change = change,
                liveConnected = liveConnected,
                numberFormat = numberFormat,
                onRefresh = { requestId++ }
            )
            TimeframeSelector(
                timeframes = Timeframes,
                selectedIndex = timeframeIndex,
                onSelect = { timeframeIndex = it }
            )

            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (candles.isNotEmpty()) {
                    CandlestickChart(
                        candles = candles,
                        viewport = viewport,
                        numberFormat = numberFormat,
                        modifier = Modifier.fillMaxSize().chartGestures(candles, timeframe, viewport) { viewport = it }
                    )
                }
                if (loading && candles.isEmpty()) {
                    CircularProgressIndicator(
                        Modifier.align(Alignment.Center).size(28.dp),
                        color = AxisColor,
                        strokeWidth = 2.dp
                    )
                }
                if (error && candles.isEmpty()) {
                    Column(
                        Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(stringResource(R.string.android_chart_error), color = Color.White)
                        Text(stringResource(R.string.android_chart_error_detail), color = AxisColor, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { requestId++ }) {
                            Text(stringResource(R.string.android_chart_retry), color = Color.White)
                        }
                    }
                }
                if (!loading && !error && candles.isEmpty()) {
                    Text(stringResource(R.string.android_chart_empty), Modifier.align(Alignment.Center), color = AxisColor)
                }
                if (loading && candles.isNotEmpty()) {
                    CircularProgressIndicator(
                        Modifier.align(Alignment.TopEnd).padding(12.dp).size(16.dp),
                        color = AxisColor,
                        strokeWidth = 1.5.dp
                    )
                }
            }
            ChartInstrumentBar(timeframe = timeframe)
        } else {
            DestinationPlaceholder(destination = destination, modifier = Modifier.weight(1f))
        }
        AndroidBottomNavigationBar(selectedDestination = destination, onSelect = { destination = it })
    }
}

