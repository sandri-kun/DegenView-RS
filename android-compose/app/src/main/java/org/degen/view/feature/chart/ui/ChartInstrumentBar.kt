package org.degen.view.feature.chart.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import org.degen.view.R

@Composable
internal fun ChartInstrumentBar(timeframe: String, onIndicatorsClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(Color(0xFF111111))
            .padding(horizontal = 18.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("BTCUSDT", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(timeframe, color = Color.White, fontSize = 14.sp)
        }
        TextButton(onClick = onIndicatorsClick) {
            Text(stringResource(R.string.android_pine_indicators), color = Color.White)
        }
    }
}

