package org.degen.view.feature.chart.ui

import android.graphics.DashPathEffect
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import org.degen.view.feature.chart.model.ChartViewport
import org.degen.view.ffi.AndroidCandle
import org.degen.view.ffi.PineBox
import org.degen.view.ffi.PineIndicatorOutput
import org.degen.view.ffi.PineLine
import kotlin.math.max
import kotlin.math.min

@Composable
internal fun PineIndicatorDrawings(
    candles: List<AndroidCandle>,
    viewport: ChartViewport,
    output: PineIndicatorOutput,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        if (candles.isEmpty()) return@Canvas
        val axisWidth = 78.dp.toPx()
        val top = 12.dp.toPx()
        val bottom = size.height - 32.dp.toPx()
        val chartRight = size.width - axisWidth
        if (chartRight <= 0f || bottom <= top) return@Canvas

        val rightIndex = candles.lastIndex.toDouble() - viewport.panBars
        val leftIndex = (rightIndex - viewport.visibleCount).coerceAtLeast(0.0)
        val start = leftIndex.toInt().coerceIn(0, candles.lastIndex)
        val end = (rightIndex.toInt() + 1).coerceIn(start + 1, candles.size)
        val visible = candles.subList(start, end)
        val low = visible.minOf { it.low }
        val high = visible.maxOf { it.high }
        val priceRange = (high - low).takeIf { it > 0.0 } ?: max(1.0, high * 0.001)
        val center = (high + low) / 2.0 + viewport.priceOffset
        val shownRange = priceRange / viewport.priceZoom.coerceIn(0.05, 20.0)
        val paddedLow = center - shownRange * 0.56
        val paddedRange = shownRange * 1.12
        val chartBottom = bottom
        val chartHeight = chartBottom - top
        val slot = chartRight / viewport.visibleCount.toFloat().coerceAtLeast(1f)
        fun y(price: Double) = chartBottom - ((price - paddedLow) / paddedRange).toFloat() * chartHeight

        fun timeToBarIndex(time: Long): Double {
            val found = candles.binarySearchBy(time) { it.openTimeMs.toLong() }
            if (found >= 0) return found.toDouble()
            val upper = -found - 1
            val lowIndex = when {
                upper <= 0 -> 0
                upper >= candles.size -> candles.lastIndex - 1
                else -> upper - 1
            }
            if (candles.size == 1) return 0.0
            val highIndex = lowIndex + 1
            val firstTime = candles[lowIndex].openTimeMs.toLong()
            val secondTime = candles[highIndex].openTimeMs.toLong()
            val duration = (secondTime - firstTime).takeIf { it != 0L } ?: return lowIndex.toDouble()
            return lowIndex + (time - firstTime).toDouble() / duration
        }

        fun screenX(value: Long, timeAnchored: Boolean): Float {
            val barIndex = if (timeAnchored) timeToBarIndex(value) else value.toDouble() + output.firstBarIndex.toDouble()
            return chartRight - (rightIndex - barIndex + 0.5).toFloat() * slot
        }

        fun lineEffect(style: String, width: Float): DashPathEffect? = when (style) {
            "dotted" -> DashPathEffect(floatArrayOf(width, width * 2f), 0f)
            "dashed" -> DashPathEffect(floatArrayOf(width * 4f, width * 3f), 0f)
            else -> null
        }

        val canvas = drawContext.canvas.nativeCanvas
        canvas.save()
        canvas.clipRect(0f, top, chartRight, bottom)
        if (output.overlay) {
            val lineById = output.lines.associateBy { it.id }
            output.linefills.forEach { linefill ->
                val first = lineById[linefill.line1Id] ?: return@forEach
                val second = lineById[linefill.line2Id] ?: return@forEach
                val path = android.graphics.Path().apply {
                    moveTo(screenX(first.x1, first.timeAnchored), y(first.y1))
                    lineTo(screenX(first.x2, first.timeAnchored), y(first.y2))
                    lineTo(screenX(second.x2, second.timeAnchored), y(second.y2))
                    lineTo(screenX(second.x1, second.timeAnchored), y(second.y1))
                    close()
                }
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = pineColor(linefill.color).toArgb()
                    style = Paint.Style.FILL
                }
                canvas.drawPath(path, paint)
            }
        }
        val boxes = output.boxes.filter { output.overlay || it.forceOverlay }
        boxes.forEach { box ->
            drawBox(box, ::screenX, ::y, chartRight, { style, width -> lineEffect(style, width) }, canvas)
        }
        output.lines.filter { output.overlay || it.forceOverlay }.forEach { line ->
            drawPineLine(line, ::screenX, ::y, chartRight, { style, width -> lineEffect(style, width) }, canvas)
        }
        canvas.restore()
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBox(
    box: PineBox,
    x: (Long, Boolean) -> Float,
    y: (Double) -> Float,
    chartRight: Float,
    lineEffect: (String, Float) -> DashPathEffect?,
    canvas: android.graphics.Canvas,
) {
    val left = when (box.extend) {
        "extend.left", "extend.both" -> 0f
        else -> x(box.left, box.timeAnchored)
    }
    val right = when (box.extend) {
        "extend.right", "extend.both" -> chartRight
        else -> x(box.right, box.timeAnchored)
    }
    val rect = android.graphics.RectF(
        min(left, right),
        y(max(box.top, box.bottom)),
        max(left, right),
        y(min(box.top, box.bottom)),
    )
    if (box.hasBackground) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pineColor(box.backgroundColor).toArgb()
            style = Paint.Style.FILL
        }
        canvas.drawRect(rect, fill)
    }
    if (box.hasBorder && box.borderWidth > 0u) {
        val width = box.borderWidth.toFloat().coerceIn(1f, 8f).dp.toPx()
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pineColor(box.borderColor).toArgb()
            style = Paint.Style.STROKE
            strokeWidth = width
            pathEffect = lineEffect(box.borderStyle, width)
        }
        canvas.drawRect(rect, border)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPineLine(
    line: PineLine,
    x: (Long, Boolean) -> Float,
    y: (Double) -> Float,
    chartRight: Float,
    lineEffect: (String, Float) -> DashPathEffect?,
    canvas: android.graphics.Canvas,
) {
    val x1 = when (line.extend) {
        "extend.left", "extend.both" -> 0f
        else -> x(line.x1, line.timeAnchored)
    }
    val x2 = when (line.extend) {
        "extend.right", "extend.both" -> chartRight
        else -> x(line.x2, line.timeAnchored)
    }
    val width = line.width.toFloat().coerceIn(1f, 8f).dp.toPx()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = pineColor(line.color).toArgb()
        style = Paint.Style.STROKE
        strokeWidth = width
        pathEffect = lineEffect(line.style, width)
    }
    canvas.drawLine(x1, y(line.y1), x2, y(line.y2), paint)
}
