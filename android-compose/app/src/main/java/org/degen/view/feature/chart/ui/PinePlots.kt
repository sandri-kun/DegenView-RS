package org.degen.view.feature.chart.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import org.degen.view.feature.chart.model.ChartViewport
import org.degen.view.ffi.AndroidCandle
import org.degen.view.ffi.PineIndicatorOutput
import org.degen.view.ffi.PinePlot
import org.degen.view.ffi.PineColorSeries
import kotlin.math.max

@Composable
internal fun PineIndicatorOverlay(
    candles: List<AndroidCandle>,
    viewport: ChartViewport,
    output: PineIndicatorOutput,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        if (candles.isEmpty()) return@Canvas
        val axisWidth = 78.dp.toPx()
        val top = 12.dp.toPx()
        val bottom = 32.dp.toPx()
        val chartRight = size.width - axisWidth
        val chartBottom = size.height - bottom
        val chartHeight = chartBottom - top
        if (chartRight <= 0f || chartHeight <= 0f) return@Canvas

        val rightIndex = candles.lastIndex.toDouble() - viewport.panBars
        val leftIndex = (rightIndex - viewport.visibleCount).coerceAtLeast(0.0)
        val start = leftIndex.toInt().coerceIn(0, candles.lastIndex)
        val end = (rightIndex.toInt() + 1).coerceIn(start + 1, candles.size)
        val visible = candles.subList(start, end)
        val low = visible.minOf { it.low }
        val high = visible.maxOf { it.high }
        val range = (high - low).takeIf { it > 0.0 } ?: max(1.0, high * 0.001)
        val center = (high + low) / 2.0 + viewport.priceOffset
        val shownRange = range / viewport.priceZoom.coerceIn(0.05, 20.0)
        val paddedLow = center - shownRange * 0.56
        val paddedRange = shownRange * 1.12
        fun y(price: Double) = chartBottom - ((price - paddedLow) / paddedRange).toFloat() * chartHeight
        val slot = chartRight / viewport.visibleCount.toFloat().coerceAtLeast(1f)

        if (output.overlay) {
            drawFills(output, start, end, output.firstBarIndex.toLong(), rightIndex, slot, 0f, chartRight, ::y)
        }
        output.plots.filter { (it.display and 1u) != 0u && (output.overlay || it.forceOverlay) }.forEach { plot ->
            drawPlot(plot, output.firstBarIndex.toLong(), start, end, rightIndex, slot, ::y)
        }
        if (output.overlay) {
            output.hlines.filter { (it.display and 1u) != 0u }.forEach { line ->
                drawLine(pineColor(line.color), Offset(0f, y(line.value)), Offset(chartRight, y(line.value)), line.width.toFloat().coerceIn(1f, 8f).dp.toPx())
            }
        }
    }
}

@Composable
internal fun PineIndicatorPane(
    candles: List<AndroidCandle>,
    viewport: ChartViewport,
    output: PineIndicatorOutput,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        if (candles.isEmpty()) return@Canvas
        val plots = output.plots.filter { (it.display and 1u) != 0u && !output.overlay && !it.forceOverlay }
        val axisWidth = 78.dp.toPx()
        val left = 4.dp.toPx()
        val right = size.width - axisWidth
        val top = 10.dp.toPx()
        val bottom = size.height - 8.dp.toPx()
        if (right <= left || bottom <= top) return@Canvas
        val rightIndex = candles.lastIndex.toDouble() - viewport.panBars
        val start = (rightIndex - viewport.visibleCount).coerceAtLeast(0.0).toInt().coerceIn(0, candles.lastIndex)
        val end = (rightIndex.toInt() + 1).coerceIn(start + 1, candles.size)
        val visibleValues = plots.flatMap { plot ->
            (start until end).mapNotNull { index ->
                val plotIndex = index.toLong() - output.firstBarIndex.toLong() - plot.offset
                if (plotIndex < 0 || plotIndex >= plot.values.size) null
                else plot.values[plotIndex.toInt()].takeIf {
                    plot.valid.getOrNull(plotIndex.toInt()) == true && it.isFinite()
                }
            }
        } + output.hlines.filter { (it.display and 1u) != 0u }.map { it.value }.filter { it.isFinite() }
        val fillValues = output.fills.flatMap { fill ->
            if (fill.anchorKind == "plots") {
                listOfNotNull(
                    output.plots.firstOrNull { it.id == fill.firstAnchorId },
                    output.plots.firstOrNull { it.id == fill.secondAnchorId },
                ).flatMap { plot ->
                    (start until end).mapNotNull { candleIndex ->
                        val index = candleIndex.toLong() - output.firstBarIndex.toLong() - plot.offset
                        if (index < 0 || index >= plot.values.size) null
                        else plot.values[index.toInt()].takeIf { plot.valid.getOrNull(index.toInt()) == true && it.isFinite() }
                    }
                }
            } else {
                listOfNotNull(
                    output.hlines.firstOrNull { it.id == fill.firstAnchorId }?.value,
                    output.hlines.firstOrNull { it.id == fill.secondAnchorId }?.value,
                )
            }
        }
        val paneValues = visibleValues + fillValues
        if (paneValues.isEmpty() && output.backgrounds.isEmpty()) return@Canvas
        val low = paneValues.minOrNull() ?: 0.0
        val high = paneValues.maxOrNull() ?: 1.0
        val span = (high - low).takeIf { it > 0.0 } ?: max(1.0, kotlin.math.abs(high) * 0.01)
        val paddedLow = low - span * 0.08
        val paddedSpan = span * 1.16
        fun y(value: Double) = bottom - ((value - paddedLow) / paddedSpan).toFloat() * (bottom - top)
        val slot = (right - left) / viewport.visibleCount.toFloat().coerceAtLeast(1f)
        output.backgrounds.forEach { series ->
            for (candleIndex in start until end) {
                val outputIndex = candleIndex - output.firstBarIndex.toInt()
                if (outputIndex !in series.colors.indices || series.valid.getOrNull(outputIndex) != true) continue
                val x = right - (rightIndex - candleIndex + 0.5).toFloat() * slot
                drawRect(
                    pineColor(series.colors[outputIndex]),
                    topLeft = Offset(x - slot / 2f, top),
                    size = Size(slot, bottom - top),
                )
            }
        }
        if (!output.overlay) {
            drawFills(output, start, end, output.firstBarIndex.toLong(), rightIndex, slot, left, right, ::y)
        }
        plots.forEach { plot ->
            drawPlot(plot, output.firstBarIndex.toLong(), start, end, rightIndex, slot, ::y, left)
        }
        if (!output.overlay) {
            output.hlines.filter { (it.display and 1u) != 0u }.forEach { line ->
                drawLine(pineColor(line.color), Offset(left, y(line.value)), Offset(right, y(line.value)), line.width.toFloat().coerceIn(1f, 8f).dp.toPx())
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFills(
    output: PineIndicatorOutput,
    start: Int,
    end: Int,
    firstBarIndex: Long,
    rightIndex: Double,
    slot: Float,
    left: Float,
    right: Float,
    y: (Double) -> Float,
) {
    val plots = output.plots.associateBy { it.id }
    val hlines = output.hlines.associateBy { it.id }
    for (fill in output.fills) {
        val firstPlot = if (fill.anchorKind == "plots") plots[fill.firstAnchorId] else null
        val secondPlot = if (fill.anchorKind == "plots") plots[fill.secondAnchorId] else null
        val firstHline = if (fill.anchorKind == "hlines") hlines[fill.firstAnchorId] else null
        val secondHline = if (fill.anchorKind == "hlines") hlines[fill.secondAnchorId] else null
        val constantBounds = if (fill.constant && firstHline != null && secondHline != null) {
            minOf(firstHline.value, secondHline.value) to maxOf(firstHline.value, secondHline.value)
        } else null
        val firstIndex = (start until end).firstOrNull() ?: continue
        val lastIndex = if (firstPlot != null && secondPlot != null) end - 1 else end
        for (candleIndex in firstIndex until lastIndex) {
            val outputIndex = (candleIndex.toLong() - firstBarIndex).toInt()
            val color = fill.colors.getOrNull(outputIndex)
                ?.takeIf { fill.colorValid.getOrNull(outputIndex) == true }
                ?.let(::pineColor)
            val gradient = fill.gradients.getOrNull(outputIndex)
                ?.takeIf { fill.gradientValid.getOrNull(outputIndex) == true }
            if (color == null && gradient == null) continue
            val brush = gradient?.let { fillGradient(it.top, it.bottom, it.topColor, it.bottomColor, y) }
            if (color == null && brush == null) continue
            val paintColor = color ?: Color.Transparent
            val x1 = right - (rightIndex - candleIndex + 0.5).toFloat() * slot
            if (constantBounds != null) {
                val rect = androidx.compose.ui.geometry.Rect(
                    left = left,
                    top = y(constantBounds.second),
                    right = right,
                    bottom = y(constantBounds.first),
                )
                if (brush != null) drawRect(brush, rect.topLeft, rect.size) else drawRect(paintColor, rect.topLeft, rect.size)
                if (fill.constant) break
                continue
            }
            val firstValue = firstPlot?.let { plot ->
                val index = candleIndex.toLong() - firstBarIndex - plot.offset
                if (index >= 0 && index < plot.values.size && plot.valid.getOrNull(index.toInt()) == true) plot.values[index.toInt()] else null
            } ?: firstHline?.value
            val secondValue = secondPlot?.let { plot ->
                val index = candleIndex.toLong() - firstBarIndex - plot.offset
                if (index >= 0 && index < plot.values.size && plot.valid.getOrNull(index.toInt()) == true) plot.values[index.toInt()] else null
            } ?: secondHline?.value
            val nextFirst = firstPlot?.let { plot ->
                val index = candleIndex + 1L - firstBarIndex - plot.offset
                if (index >= 0 && index < plot.values.size && plot.valid.getOrNull(index.toInt()) == true) plot.values[index.toInt()] else null
            } ?: firstHline?.value
            val nextSecond = secondPlot?.let { plot ->
                val index = candleIndex + 1L - firstBarIndex - plot.offset
                if (index >= 0 && index < plot.values.size && plot.valid.getOrNull(index.toInt()) == true) plot.values[index.toInt()] else null
            } ?: secondHline?.value
            if (firstValue == null || secondValue == null || nextFirst == null || nextSecond == null) continue
            val x2 = right - (rightIndex - (candleIndex + 1) + 0.5).toFloat() * slot
            val path = Path().apply {
                moveTo(x1, y(firstValue))
                lineTo(x2, y(nextFirst))
                lineTo(x2, y(nextSecond))
                lineTo(x1, y(secondValue))
                close()
            }
            if (brush != null) drawPath(path, brush) else drawPath(path, paintColor)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.fillGradient(
    top: Double,
    bottom: Double,
    topColor: UInt,
    bottomColor: UInt,
    y: (Double) -> Float,
): Brush {
    val topY = y(top)
    val bottomY = y(bottom)
    return if (topY <= bottomY) {
        Brush.verticalGradient(listOf(pineColor(topColor), pineColor(bottomColor)), topY, bottomY)
    } else {
        Brush.verticalGradient(listOf(pineColor(bottomColor), pineColor(topColor)), bottomY, topY)
    }
}

internal fun pineColor(value: UInt): Color {
    val rgba = value.toInt()
    return Color(
        red = ((rgba ushr 24) and 0xff) / 255f,
        green = ((rgba ushr 16) and 0xff) / 255f,
        blue = ((rgba ushr 8) and 0xff) / 255f,
        alpha = (rgba and 0xff) / 255f,
    )
}

internal fun List<PineColorSeries>.lastNotNullColor(index: Int): Color? =
    asSequence()
        .filter { it.valid.getOrNull(index) == true && index in it.colors.indices }
        .lastOrNull()
        ?.let { pineColor(it.colors[index]) }

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPlot(
    plot: PinePlot,
    firstBarIndex: Long,
    start: Int,
    end: Int,
    rightIndex: Double,
    slot: Float,
    y: (Double) -> Float,
    left: Float = 0f,
) {
    val color = pineColor(plot.color)
    val stroke = plot.lineWidth.toFloat().coerceIn(1f, 8f).dp.toPx()
    var previous: Offset? = null
    for (candleIndex in start until end) {
        val plotIndexLong = candleIndex.toLong() - firstBarIndex - plot.offset
        if (plotIndexLong < 0 || plotIndexLong >= plot.values.size) {
            previous = null
            continue
        }
        val plotIndex = plotIndexLong.toInt()
        if (plotIndex >= plot.valid.size || !plot.valid[plotIndex]) {
            previous = null
            continue
        }
        val value = plot.values[plotIndex]
        if (!value.isFinite()) {
            previous = null
            continue
        }
        val chartRight = size.width - 78.dp.toPx()
        val point = Offset(chartRight - (rightIndex - candleIndex + 0.5).toFloat() * slot, y(value))
        val pointColor = if (plot.colorValid.getOrNull(plotIndex) == true) {
            pineColor(plot.colors[plotIndex])
        } else color
        when (plot.style) {
            "histogram" -> drawLine(pointColor, Offset(point.x, y(plot.histBase)), point, stroke)
            "columns" -> {
                val baseline = y(plot.histBase)
                val width = slot * 0.64f
                drawRect(
                    color = pointColor,
                    topLeft = Offset(point.x - width / 2f, minOf(point.y, baseline)),
                    size = Size(width, maxOf(stroke, kotlin.math.abs(baseline - point.y))),
                )
            }
            "circles" -> drawCircle(pointColor, radius = stroke * 2f, center = point)
            "cross" -> {
                drawLine(pointColor, Offset(point.x - stroke * 2f, point.y), Offset(point.x + stroke * 2f, point.y), stroke)
                drawLine(pointColor, Offset(point.x, point.y - stroke * 2f), Offset(point.x, point.y + stroke * 2f), stroke)
            }
            else -> previous?.let { prior ->
                if (plot.style.startsWith("stepline")) {
                    drawLine(pointColor, prior, Offset(point.x, prior.y), stroke)
                    drawLine(pointColor, Offset(point.x, prior.y), point, stroke)
                    if (plot.style == "stepline_diamond") {
                        drawCircle(pointColor, radius = stroke * 1.7f, center = point)
                    }
                } else {
                    if (plot.style == "area") {
                        val area = Path().apply {
                            moveTo(prior.x, y(plot.histBase))
                            lineTo(prior.x, prior.y)
                            lineTo(point.x, point.y)
                            lineTo(point.x, y(plot.histBase))
                            close()
                        }
                        drawPath(area, pointColor.copy(alpha = 0.18f))
                    }
                    drawLine(pointColor, prior, point, stroke)
                }
            }
        }
        previous = point
    }
}
