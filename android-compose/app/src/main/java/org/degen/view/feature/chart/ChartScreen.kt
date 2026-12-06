package org.degen.view.feature.chart

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.snapshotFlow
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
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.delay
import org.degen.view.R
import org.degen.view.data.binance.BinanceChartRepository
import org.degen.view.data.binance.BinanceTradeEvent
import org.degen.view.data.pine.PineChartRepository
import org.degen.view.feature.chart.model.ChartViewport
import org.degen.view.feature.chart.model.ChartHistoryState
import org.degen.view.feature.chart.ui.CandlestickChart
import org.degen.view.feature.chart.ui.ChartPalette.axis as AxisColor
import org.degen.view.feature.chart.ui.ChartPalette.background as ChartBackground
import org.degen.view.feature.chart.ui.ChartHeader
import org.degen.view.feature.chart.ui.ChartInstrumentBar
import org.degen.view.feature.chart.ui.PineIndicatorDialog
import org.degen.view.feature.chart.ui.PineIndicatorOverlay
import org.degen.view.feature.chart.ui.PineIndicatorDrawings
import org.degen.view.feature.chart.ui.PineIndicatorMarkers
import org.degen.view.feature.chart.ui.PineIndicatorPane
import org.degen.view.feature.chart.ui.TimeframeSelector
import org.degen.view.feature.chart.ui.chartGestures
import org.degen.view.feature.navigation.AndroidBottomNavigationBar
import org.degen.view.feature.navigation.AndroidDestination
import org.degen.view.feature.navigation.DestinationPlaceholder
import org.degen.view.ffi.AndroidCandle
import org.degen.view.ffi.PineIndicatorOutput
import java.text.NumberFormat
import java.util.Locale

private val chartTimeframes = listOf("1m", "5m", "15m", "1h", "4h", "1d")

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
    var history by remember { mutableStateOf(ChartHistoryState()) }
    var destination by remember { mutableStateOf(AndroidDestination.Chart) }
    var showPineDialog by remember { mutableStateOf(false) }
    var pineSource by remember { mutableStateOf<String?>(null) }
    var pineInputsJson by remember { mutableStateOf("{}") }
    var pineOutput by remember { mutableStateOf<PineIndicatorOutput?>(null) }
    var pineError by remember { mutableStateOf<String?>(null) }
    val pineErrorFallback = stringResource(R.string.android_pine_error)
    val timeframe = chartTimeframes[timeframeIndex]
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(timeframe, requestId) {
        loading = true
        error = false
        pineOutput = null
        history = ChartHistoryState()
        dataTimeframe = null
        try {
            val response = BinanceChartRepository.loadCandles("BTCUSDT", timeframe, 160u)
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

    LaunchedEffect(timeframe, dataTimeframe, requestId) {
        if (dataTimeframe != timeframe) return@LaunchedEffect
        snapshotFlow {
            val oldest = candles.firstOrNull()?.openTimeMs
            val firstVisible = candles.lastIndex - viewport.panBars - viewport.visibleCount
            oldest to (oldest != null && firstVisible <= 24.0)
        }.distinctUntilChanged().collect { (oldest, _) ->
            if (oldest == null) return@collect
            while (true) {
                val nearOldest = nearOldestNow(candles, viewport)
                val retryAt = history.retryAtMs
                if (nearOldest && retryAt != null && System.currentTimeMillis() < retryAt) {
                    kotlinx.coroutines.delay(retryAt - System.currentTimeMillis())
                }
                if (!history.shouldRequest(
                        nearOldest = nearOldestNow(candles, viewport),
                        held = candles.size,
                        capacity = BinanceChartRepository.historyCapacity(),
                        nowMs = System.currentTimeMillis(),
                    )
                ) break
                val pageEnd = candles.firstOrNull()?.openTimeMs ?: break
                history = history.copy(inFlight = true)
                try {
                    val page = BinanceChartRepository.loadOlderCandles("BTCUSDT", timeframe, pageEnd)
                    val merged = BinanceChartRepository.prependHistory(candles, page)
                    val added = merged.size - candles.size
                    val capacity = BinanceChartRepository.historyCapacity()
                    val trimmed = (merged.size - capacity).coerceAtLeast(0)
                    candles = if (trimmed > 0) merged.drop(trimmed) else merged
                    history = history.arrived(added)
                    break
                } catch (cancelled: CancellationException) {
                    history = history.copy(inFlight = false)
                    throw cancelled
                } catch (_: Exception) {
                    history = history.failed(
                        System.currentTimeMillis(),
                        BinanceChartRepository.historyRetryAfterMs(),
                    )
                    if (!nearOldestNow(candles, viewport)) break
                    kotlinx.coroutines.delay(BinanceChartRepository.historyRetryAfterMs())
                }
            }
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
                BinanceChartRepository.observeTrades("BTCUSDT").collect { event ->
                    when (event) {
                        BinanceTradeEvent.Connected -> liveConnected = true
                        BinanceTradeEvent.Disconnected -> liveConnected = false
                        is BinanceTradeEvent.Trade -> {
                            val current = candles.lastOrNull() ?: return@collect
                            val updated = try {
                                BinanceChartRepository.applyTrade(current, timeframe, event.payload)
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
                                    val excess = (next.size - BinanceChartRepository.historyCapacity()).coerceAtLeast(0)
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

    LaunchedEffect(candles, timeframe, pineSource, pineInputsJson) {
        val source = pineSource ?: return@LaunchedEffect
        if (candles.isEmpty()) return@LaunchedEffect
        delay(150)
        try {
            pineOutput = PineChartRepository.run(source, candles, "BTCUSDT", timeframe, pineInputsJson)
            pineError = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            pineOutput = null
            pineError = failure.message ?: pineErrorFallback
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
                timeframes = chartTimeframes,
                selectedIndex = timeframeIndex,
                onSelect = { timeframeIndex = it }
            )

            Column(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (candles.isNotEmpty()) {
                        CandlestickChart(
                            candles = candles,
                            viewport = viewport,
                            numberFormat = numberFormat,
                            pineOutput = pineOutput,
                            modifier = Modifier.fillMaxSize().chartGestures(candles, timeframe, viewport) { viewport = it }
                        )
                        pineOutput?.let { output ->
                            PineIndicatorDrawings(candles, viewport, output, Modifier.fillMaxSize())
                            PineIndicatorOverlay(candles, viewport, output, Modifier.fillMaxSize())
                            PineIndicatorMarkers(candles, viewport, output, pane = false, modifier = Modifier.fillMaxSize())
                        }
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
                if (pineOutput?.overlay == false && candles.isNotEmpty()) {
                    Box(Modifier.fillMaxWidth().height(145.dp)) {
                        PineIndicatorPane(candles, viewport, pineOutput!!, Modifier.fillMaxSize())
                        PineIndicatorMarkers(candles, viewport, pineOutput!!, pane = true, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            ChartInstrumentBar(timeframe = timeframe, onIndicatorsClick = { showPineDialog = true })
            if (pineOutput != null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.android_pine_active), color = AxisColor, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        pineSource = null
                        pineOutput = null
                        pineError = null
                    }) { Text(stringResource(R.string.android_pine_remove), color = AxisColor) }
                }
            }
            pineError?.let { message ->
                Text(message, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (showPineDialog && candles.isNotEmpty()) {
                PineIndicatorDialog(
                    candles = candles,
                    timeframe = timeframe,
                    onDismiss = { showPineDialog = false },
                    onApplied = { source, inputJson ->
                        pineSource = source
                        pineInputsJson = inputJson
                        pineError = null
                        showPineDialog = false
                    }
                )
            }
        } else {
            DestinationPlaceholder(destination = destination, modifier = Modifier.weight(1f))
        }
        AndroidBottomNavigationBar(selectedDestination = destination, onSelect = { destination = it })
    }
}

private fun nearOldestNow(candles: List<AndroidCandle>, viewport: ChartViewport): Boolean =
    candles.isNotEmpty() && candles.lastIndex - viewport.panBars - viewport.visibleCount <= 24.0

