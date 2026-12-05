package org.degen.view.feature.chart.model

internal data class ChartViewport(
    val visibleCount: Double = 70.0,
    val panBars: Double = 0.0,
    val priceZoom: Double = 1.0,
    val priceOffset: Double = 0.0
)
