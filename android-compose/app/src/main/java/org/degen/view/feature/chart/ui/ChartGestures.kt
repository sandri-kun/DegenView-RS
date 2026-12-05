package org.degen.view.feature.chart.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import org.degen.view.feature.chart.model.ChartViewport
import org.degen.view.ffi.AndroidCandle
import kotlin.math.max

@Composable
internal fun Modifier.chartGestures(
    candles: List<AndroidCandle>,
    timeframe: String,
    viewport: ChartViewport,
    onViewportChange: (ChartViewport) -> Unit
): Modifier {
    val latestCandles = rememberUpdatedState(candles)
    val latestViewport = rememberUpdatedState(viewport)
    val latestOnViewportChange = rememberUpdatedState(onViewportChange)

    return pointerInput(timeframe) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val plotWidth = size.width - 82.dp.toPx()
            val plotHeight = size.height - 56.dp.toPx()
            if (plotWidth <= 0f || plotHeight <= 0f) return@awaitEachGesture

            val priceAxis = down.position.x >= plotWidth
            val timeAxis = down.position.y >= plotHeight
            val origin = latestViewport.value
            var pinchActive = false
            var pinchStartSpan = 0f
            var pinchStartCentroid = down.position
            var pinchStart = origin
            var dragging = false
            val dragOrigin = down.position

            do {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size >= 2) {
                    val centroid = (pressed[0].position + pressed[1].position) / 2f
                    val span = (pressed[0].position - pressed[1].position).getDistance().coerceAtLeast(1f)
                    if (!pinchActive) {
                        pinchActive = true
                        pinchStartSpan = span.coerceAtLeast(24.dp.toPx())
                        pinchStartCentroid = centroid
                        pinchStart = latestViewport.value
                    }

                    val zoom = span / pinchStartSpan.coerceAtLeast(1f)
                    val centroidDelta = centroid - pinchStartCentroid
                    var next = latestViewport.value
                    if (priceAxis) {
                        next = next.copy(priceZoom = (pinchStart.priceZoom * zoom).coerceIn(0.25, 20.0))
                    } else {
                        val newVisible = (pinchStart.visibleCount / zoom.toDouble()).coerceIn(20.0, 2000.0)
                        val anchor = (pinchStartCentroid.x / plotWidth).coerceIn(0f, 1f)
                        val offsetAfterZoom = pinchStart.panBars +
                            (1.0 - anchor) * (pinchStart.visibleCount - newVisible)
                        val maxOffset = max(0, latestCandles.value.size - 20).toDouble()
                        val panBars = (offsetAfterZoom + centroidDelta.x / plotWidth * newVisible)
                            .coerceIn(-(newVisible - 2.0).coerceAtLeast(0.0), maxOffset)
                        next = next.copy(visibleCount = newVisible, panBars = panBars)
                    }
                    if (!priceAxis && !timeAxis && latestCandles.value.isNotEmpty()) {
                        val visible = latestCandles.value
                        val priceSpan = visible.maxOf { it.high } - visible.minOf { it.low }
                        next = next.copy(
                            priceOffset = pinchStart.priceOffset + centroidDelta.y / plotHeight * priceSpan
                        )
                    }
                    latestOnViewportChange.value(next)
                    event.changes.forEach { it.consume() }
                } else if (pressed.size == 1) {
                    val change = pressed.single()
                    val totalDelta = change.position - down.position
                    if (!pinchActive && !dragging && totalDelta.getDistance() >= viewConfiguration.touchSlop) {
                        dragging = true
                    }
                    if (dragging && !pinchActive) {
                        val dragDelta = change.position - dragOrigin
                        var next = origin
                        when {
                            priceAxis -> next = next.copy(
                                priceZoom = (origin.priceZoom * kotlin.math.exp(-dragDelta.y / 120f))
                                    .coerceIn(0.25, 20.0)
                            )
                            timeAxis -> next = next.copy(
                                visibleCount = (origin.visibleCount * kotlin.math.exp(-dragDelta.x / 160f))
                                    .coerceIn(20.0, 2000.0)
                            )
                            else -> {
                                val count = origin.visibleCount.coerceAtLeast(1.0)
                                val maxOffset = max(0, latestCandles.value.size - 20).toDouble()
                                val panBars = (origin.panBars + dragDelta.x / plotWidth * count).coerceIn(
                                    -(count - 2.0).coerceAtLeast(0.0),
                                    maxOffset
                                )
                                next = next.copy(panBars = panBars)
                                if (kotlin.math.abs(dragDelta.y) >= viewConfiguration.touchSlop &&
                                    latestCandles.value.isNotEmpty()
                                ) {
                                    val current = latestCandles.value
                                    val span = current.maxOf { it.high } - current.minOf { it.low }
                                    next = next.copy(
                                        priceOffset = origin.priceOffset +
                                            dragDelta.y / plotHeight * span / origin.priceZoom
                                    )
                                }
                            }
                        }
                        latestOnViewportChange.value(next)
                        change.consume()
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }
}
