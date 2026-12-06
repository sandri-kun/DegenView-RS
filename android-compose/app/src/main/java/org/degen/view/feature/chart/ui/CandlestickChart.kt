package org.degen.view.feature.chart.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.degen.view.feature.chart.model.ChartViewport
import org.degen.view.feature.chart.ui.ChartPalette.background as ChartBackground
import org.degen.view.feature.chart.ui.ChartPalette.down as DownColor
import org.degen.view.feature.chart.ui.ChartPalette.grid as GridColor
import org.degen.view.feature.chart.ui.ChartPalette.up as UpColor
import org.degen.view.ffi.AndroidCandle
import org.degen.view.ffi.PineIndicatorOutput
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

@Composable
internal fun CandlestickChart(
    candles: List<AndroidCandle>,
    viewport: ChartViewport,
    numberFormat: NumberFormat,
    pineOutput: PineIndicatorOutput?,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.background(ChartBackground)) {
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
        if (visible.isEmpty()) return@Canvas
        val low = visible.minOf { it.low }
        val high = visible.maxOf { it.high }
        val range = (high - low).takeIf { it > 0.0 } ?: max(1.0, high * 0.001)
        val center = (high + low) / 2.0 + viewport.priceOffset
        val shownRange = range / viewport.priceZoom.coerceIn(0.05, 20.0)
        val paddedLow = center - shownRange * 0.56
        val paddedHigh = center + shownRange * 0.56
        val paddedRange = paddedHigh - paddedLow
        fun y(price: Double) = chartBottom - ((price - paddedLow) / paddedRange).toFloat() * chartHeight
        val slot = chartRight / viewport.visibleCount.toFloat().coerceAtLeast(1f)

        if (pineOutput?.overlay == true) {
            pineOutput.backgrounds.forEach { series ->
                visible.forEachIndexed { index, _ ->
                    val candleIndex = start + index
                    val outputIndex = candleIndex - pineOutput.firstBarIndex.toInt()
                    if (outputIndex in series.colors.indices && series.valid.getOrNull(outputIndex) == true) {
                        val x = chartRight - (rightIndex - candleIndex + 0.5).toFloat() * slot
                        drawRect(
                            pineColor(series.colors[outputIndex]),
                            topLeft = Offset(x - slot / 2f, top),
                            size = androidx.compose.ui.geometry.Size(slot, chartHeight),
                        )
                    }
                }
            }
        }

        val native = drawContext.canvas.nativeCanvas
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.LTGRAY
            textSize = 12.sp.toPx()
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val boldPaint = Paint(textPaint).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
        val step = paddedRange / 8.0
        for (index in 0..8) {
            val price = paddedLow + step * index
            val py = y(price)
            drawLine(GridColor, Offset(0f, py), Offset(chartRight, py), 1.dp.toPx())
            val label = numberFormat.format(price)
            native.drawText(label, chartRight + 5.dp.toPx(), py + textPaint.textSize * 0.35f, if (index % 2 == 0) boldPaint else textPaint)
        }

        val bodyWidth = min(12.dp.toPx(), slot * 0.68f).coerceAtLeast(2.dp.toPx())
        visible.forEachIndexed { index, candle ->
            val absoluteIndex = start + index
            val x = chartRight - (rightIndex - absoluteIndex + 0.5).toFloat() * slot
            val outputIndex = absoluteIndex - (pineOutput?.firstBarIndex?.toInt() ?: 0)
            val pineColorOverride = pineOutput?.barColors?.lastNotNullColor(outputIndex)
            val color = pineColorOverride ?: if (candle.close >= candle.open) UpColor else DownColor
            drawLine(color, Offset(x, y(candle.high)), Offset(x, y(candle.low)), 1.3.dp.toPx())
            val bodyTop = y(max(candle.open, candle.close))
            val bodyBottom = y(min(candle.open, candle.close))
            drawRect(color, topLeft = Offset(x - bodyWidth / 2f, bodyTop), size = androidx.compose.ui.geometry.Size(bodyWidth, max(1.5.dp.toPx(), bodyBottom - bodyTop)))
        }

        val current = candles.last()
        val currentY = y(current.close)
        val currentColor = if (current.close >= current.open) android.graphics.Color.rgb(8, 153, 129) else android.graphics.Color.rgb(242, 54, 69)
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = currentColor
            strokeWidth = 1.2.dp.toPx()
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx()), 0f)
        }
        if (currentY in top..chartBottom) {
            native.drawLine(0f, currentY, chartRight, currentY, dashPaint)
            native.drawRoundRect(chartRight, currentY - 14.dp.toPx(), size.width, currentY + 14.dp.toPx(), 3.dp.toPx(), 3.dp.toPx(), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = currentColor })
            val pricePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textSize = 12.sp.toPx()
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            native.drawText(numberFormat.format(current.close), chartRight + 4.dp.toPx(), currentY + pricePaint.textSize * 0.35f, pricePaint)
        }

        val timePaint = Paint(textPaint).apply { textSize = 11.sp.toPx() }
        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        for (index in 0 until 5) {
            val candleIndex = (index.toFloat() / 4f * visible.lastIndex).toInt()
            val absoluteIndex = start + candleIndex
            val x = chartRight - (rightIndex - absoluteIndex + 0.5).toFloat() * slot
            val time = timeFormat.format(Date(visible[candleIndex].openTimeMs.toLong()))
            native.drawText(time, x - timePaint.measureText(time) / 2f, size.height - 7.dp.toPx(), timePaint)
        }
    }
}
