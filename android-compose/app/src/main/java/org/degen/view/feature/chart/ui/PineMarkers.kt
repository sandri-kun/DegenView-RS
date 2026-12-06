package org.degen.view.feature.chart.ui

import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import org.degen.view.feature.chart.model.ChartViewport
import org.degen.view.ffi.AndroidCandle
import org.degen.view.ffi.PineArrow
import org.degen.view.ffi.PineIndicatorOutput
import org.degen.view.ffi.PineMarker
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@Composable
internal fun PineIndicatorMarkers(
    candles: List<AndroidCandle>,
    viewport: ChartViewport,
    output: PineIndicatorOutput,
    pane: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        if (candles.isEmpty()) return@Canvas
        val axisWidth = 78.dp.toPx()
        val left = if (pane) 4.dp.toPx() else 0f
        val right = size.width - axisWidth
        val top = if (pane) 10.dp.toPx() else 12.dp.toPx()
        val bottom = size.height - if (pane) 8.dp.toPx() else 32.dp.toPx()
        if (right <= left || bottom <= top) return@Canvas

        val markers = output.markers.filter {
            (it.display and 1u) != 0u && markerBelongsIn(it.forceOverlay, output.overlay, pane)
        }
        val arrows = output.arrows.filter {
            (it.display and 1u) != 0u && markerBelongsIn(it.forceOverlay, output.overlay, pane)
        }
        if (markers.isEmpty() && arrows.isEmpty()) return@Canvas

        val rightIndex = candles.lastIndex.toDouble() - viewport.panBars
        val start = (rightIndex - viewport.visibleCount).coerceAtLeast(0.0).toInt().coerceIn(0, candles.lastIndex)
        val end = (rightIndex.toInt() + 1).coerceIn(start + 1, candles.size)
        val visible = candles.subList(start, end)
        val plotValues = if (pane) {
            output.plots.asSequence()
                .filter { (it.display and 1u) != 0u && !it.forceOverlay }
                .flatMap { plot ->
                    (start until end).asSequence().mapNotNull { candleIndex ->
                        val index = candleIndex.toLong() - output.firstBarIndex.toLong() - plot.offset
                        if (index < 0 || index >= plot.values.size) null
                        else plot.values[index.toInt()].takeIf { plot.valid.getOrNull(index.toInt()) == true && it.isFinite() }
                    }
                }
                .toList() + output.hlines.filter { (it.display and 1u) != 0u }.map { it.value } +
                output.fills.flatMap { fill ->
                    if (fill.anchorKind == "plots") {
                        listOfNotNull(
                            output.plots.firstOrNull { it.id == fill.firstAnchorId },
                            output.plots.firstOrNull { it.id == fill.secondAnchorId },
                        ).flatMap { plot ->
                            (start until end).mapNotNull { candleIndex ->
                                val index = candleIndex.toLong() - output.firstBarIndex.toLong() - plot.offset
                                if (index < 0 || index >= plot.values.size) null
                                else plot.values[index.toInt()].takeIf {
                                    plot.valid.getOrNull(index.toInt()) == true && it.isFinite()
                                }
                            }
                        }
                    } else {
                        listOfNotNull(
                            output.hlines.firstOrNull { it.id == fill.firstAnchorId }?.value,
                            output.hlines.firstOrNull { it.id == fill.secondAnchorId }?.value,
                        )
                    }
                }
        } else {
            visible.flatMap { listOf(it.low, it.high) }
        }
        val absoluteMarkerPrices = markers.asSequence()
            .filter { it.location == "location.absolute" }
            .flatMap { marker ->
                (start until end).asSequence().mapNotNull { candleIndex ->
                    val index = candleIndex - output.firstBarIndex.toInt()
                    marker.prices.getOrNull(index)?.takeIf {
                        marker.priceValid.getOrNull(index) == true && it.isFinite()
                    }
                }
            }
            .toList()
        val values = plotValues + absoluteMarkerPrices
        val low = values.minOrNull() ?: 0.0
        val high = values.maxOrNull() ?: 1.0
        val range = (high - low).takeIf { it > 0.0 } ?: max(1.0, abs(high) * 0.01)
        val paddedLow: Double
        val paddedRange: Double
        if (pane) {
            paddedLow = low - range * 0.08
            paddedRange = range * 1.16
        } else {
            val center = (high + low) / 2.0 + viewport.priceOffset
            val shownRange = range / viewport.priceZoom.coerceIn(0.05, 20.0)
            paddedLow = center - shownRange * 0.56
            paddedRange = shownRange * 1.12
        }
        fun y(price: Double) = bottom - ((price - paddedLow) / paddedRange).toFloat() * (bottom - top)
        val slot = (right - left) / viewport.visibleCount.toFloat().coerceAtLeast(1f)
        val native = drawContext.canvas.nativeCanvas
        native.save()
        native.clipRect(left, top, right, bottom)

        markers.forEach { marker ->
            for (candleIndex in start until end) {
                val index = candleIndex - output.firstBarIndex.toInt()
                if (index !in marker.values.indices || !marker.values[index]) continue
                val candle = candles[candleIndex]
                val x = right - (rightIndex - candleIndex + 0.5).toFloat() * slot
                val markerSize = marker.size.toFloat().coerceIn(4f, 48f).dp.toPx()
                val markerYValue = markerY(
                    marker = marker,
                    index = index,
                    candle = candle,
                    pane = pane,
                    top = top,
                    bottom = bottom,
                    size = markerSize,
                    y = { price: Double -> y(price) },
                ) ?: continue
                val color = marker.colors.getOrNull(index)
                    ?.takeIf { marker.colorValid.getOrNull(index) == true }
                    ?.let(::pineColor) ?: pineColor(marker.color)
                drawMarker(native, marker, index, x, markerYValue, markerSize, color.toArgb())
            }
        }

        arrows.forEach { arrow ->
            val largestArrow = arrow.values.indices.maxOfOrNull { index ->
                abs(arrow.values[index]).takeIf { arrow.valid.getOrNull(index) == true && it.isFinite() } ?: 0.0
            } ?: 0.0
            for (candleIndex in start until end) {
                val index = candleIndex - output.firstBarIndex.toInt()
                if (index !in arrow.values.indices || arrow.valid.getOrNull(index) != true) continue
                val value = arrow.values[index]
                if (!value.isFinite() || value == 0.0) continue
                val candle = candles[candleIndex]
                val x = right - (rightIndex - candleIndex + 0.5).toFloat() * slot
                val height = arrowHeight(arrow, value, largestArrow).dp.toPx()
                val colorValue = if (value > 0.0) {
                    arrow.upColors.getOrNull(index).takeIf { arrow.upColorValid.getOrNull(index) == true }
                } else {
                    arrow.downColors.getOrNull(index).takeIf { arrow.downColorValid.getOrNull(index) == true }
                }
                val color = colorValue?.let(::pineColor) ?: pineColor(0xd1d4_dcffu)
                val baseline = if (pane) {
                    if (value > 0.0) bottom - 2.dp.toPx() else top + 2.dp.toPx()
                } else {
                    if (value > 0.0) y(candle.low) else y(candle.high)
                }
                drawArrow(native, x, baseline, height, value > 0.0, color.toArgb(), slot)
            }
        }
        native.restore()
    }
}

private fun markerBelongsIn(forceOverlay: Boolean, overlay: Boolean, pane: Boolean): Boolean =
    if (pane) !overlay && !forceOverlay else overlay || forceOverlay

private fun markerY(
    marker: PineMarker,
    index: Int,
    candle: AndroidCandle,
    pane: Boolean,
    top: Float,
    bottom: Float,
    size: Float,
    y: (Double) -> Float,
): Float? = when (marker.location) {
    "location.absolute" -> marker.prices.getOrNull(index)
        ?.takeIf { marker.priceValid.getOrNull(index) == true && it.isFinite() }
        ?.let { y(it) }
    "location.top" -> top + size
    "location.bottom" -> bottom - size
    "location.belowbar" -> if (pane) bottom - size else y(candle.low) + size * 0.75f
    else -> if (pane) top + size else y(candle.high) - size * 0.75f
}

private fun drawMarker(
    canvas: android.graphics.Canvas,
    marker: PineMarker,
    index: Int,
    x: Float,
    y: Float,
    size: Float,
    color: Int,
) {
    if (marker.kind == "character") {
        val glyph = marker.character.ifEmpty { marker.texts.getOrNull(index).orEmpty() }
        if (glyph.isNotEmpty()) drawCenteredText(canvas, glyph, x, y, size, color)
    } else {
        drawShape(canvas, marker.style, x, y, size, color)
    }
    if (marker.textValid.getOrNull(index) == true) {
        val textColor = marker.textColors.getOrNull(index)
            ?.takeIf { marker.textColorValid.getOrNull(index) == true }
            ?.let(::pineColor)?.toArgb() ?: color
        val below = marker.location == "location.belowbar" || marker.location == "location.top"
        val textY = y + if (below) size * 1.25f else -size * 0.75f
        drawCenteredText(canvas, marker.texts[index], x, textY, size.coerceAtLeast(12f), textColor)
    }
}

private fun drawShape(canvas: android.graphics.Canvas, style: String, x: Float, y: Float, size: Float, color: Int) {
    val half = size / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; this.style = Paint.Style.FILL }
    when (style) {
        "shape.circle" -> canvas.drawCircle(x, y, half, paint)
        "shape.square" -> canvas.drawRect(x - half, y - half, x + half, y + half, paint)
        "shape.diamond" -> canvas.drawPath(Path().apply {
            moveTo(x, y - half); lineTo(x + half, y); lineTo(x, y + half); lineTo(x - half, y); close()
        }, paint)
        "shape.triangleup", "shape.triangledown", "shape.arrowup", "shape.arrowdown", "shape.labelup", "shape.labeldown", "shape.flag" -> {
            val down = style.endsWith("down")
            val pointY = if (down) y + half else y - half
            val baseY = if (down) y - half else y + half
            canvas.drawPath(Path().apply {
                moveTo(x, pointY); lineTo(x + half, baseY); lineTo(x - half, baseY); close()
            }, paint)
            if (style.startsWith("shape.arrow")) {
                canvas.drawLine(x, baseY, x, if (down) y - size * 1.2f else y + size * 1.2f, paint)
            }
            if (style == "shape.flag") canvas.drawLine(x - half, y, x - half, y + size, paint)
        }
        "shape.cross", "shape.xcross" -> {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = max(1.5f, size / 5f)
            canvas.drawLine(x - half, y, x + half, y, paint)
            canvas.drawLine(x, y - half, x, y + half, paint)
            if (style == "shape.xcross") {
                canvas.drawLine(x - half, y - half, x + half, y + half, paint)
                canvas.drawLine(x - half, y + half, x + half, y - half, paint)
            }
        }
        else -> canvas.drawCircle(x, y, half, paint)
    }
}

private fun drawArrow(
    canvas: android.graphics.Canvas,
    x: Float,
    baseline: Float,
    height: Float,
    up: Boolean,
    color: Int,
    slot: Float,
) {
    val head = min(slot * 0.4f, height * 0.45f).coerceAtLeast(3f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = max(1.5f, slot * 0.1f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val tip = if (up) baseline else baseline
    val tail = if (up) baseline + height else baseline - height
    canvas.drawLine(x, tail, x, tip, paint)
    val direction = if (up) 1f else -1f
    canvas.drawLine(x, tip, x - head / 2f, tip + direction * head, paint)
    canvas.drawLine(x, tip, x + head / 2f, tip + direction * head, paint)
}

private fun arrowHeight(arrow: PineArrow, value: Double, largest: Double): Float {
    val minimum = arrow.minHeight.toFloat().coerceIn(4f, 120f)
    val maximum = arrow.maxHeight.toFloat().coerceIn(minimum, 180f)
    val fraction = if (largest > 0.0) (abs(value) / largest).toFloat().coerceIn(0f, 1f) else 0f
    return minimum + fraction * (maximum - minimum)
}

private fun drawCenteredText(canvas: android.graphics.Canvas, text: String, x: Float, y: Float, size: Float, color: Int) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }
    canvas.drawText(text, x, y - (paint.ascent() + paint.descent()) / 2f, paint)
}
