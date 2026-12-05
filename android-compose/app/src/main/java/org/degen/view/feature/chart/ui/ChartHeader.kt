package org.degen.view.feature.chart.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.degen.view.R
import org.degen.view.ffi.AndroidCandle
import org.degen.view.feature.chart.ui.ChartPalette.axis as AxisColor
import org.degen.view.feature.chart.ui.ChartPalette.down as DownColor
import org.degen.view.feature.chart.ui.ChartPalette.up as UpColor
import java.text.NumberFormat

@Composable
internal fun ChartHeader(
    latest: AndroidCandle?,
    change: Double,
    liveConnected: Boolean,
    numberFormat: NumberFormat,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(50)).background(Color(0xFFF7931A)),
            contentAlignment = Alignment.Center
        ) {
            Text("₿", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    stringResource(R.string.android_pair_name),
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (latest != null) {
                    val positive = change >= 0
                    val signedChange = if (positive) "+${numberFormat.format(change)}%" else "${numberFormat.format(change)}%"
                    Text(
                        "${numberFormat.format(latest.close)}  ($signedChange)",
                        Modifier.weight(1f),
                        color = if (positive) UpColor else DownColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                } else {
                    Text("BINANCE · BTCUSDT", Modifier.weight(1f), color = AxisColor, fontSize = 12.sp, maxLines = 1)
                }
                Box(
                    Modifier.size(6.dp).clip(RoundedCornerShape(50))
                        .background(if (liveConnected) UpColor else AxisColor)
                )
                Text(
                    stringResource(if (liveConnected) R.string.android_live_connected else R.string.android_live_connecting),
                    color = if (liveConnected) UpColor else AxisColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        TextButton(
            onClick = onRefresh,
            modifier = Modifier.size(42.dp).semantics {
                contentDescription = context.getString(R.string.android_chart_refresh)
            }
        ) {
            Text("⟳", color = AxisColor, fontSize = 23.sp)
        }
    }
}

