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
import java.text.NumberFormat

@Composable
internal fun TimeframeSelector(timeframes: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        timeframes.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            Box(
                Modifier.weight(1f)
                    .semantics {
                        contentDescription = context.getString(R.string.android_timeframe_accessibility, label)
                        selected = isSelected
                    }
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onSelect(index) }
                    .background(if (isSelected) Color(0xFF282828) else Color.Transparent)
            ) {
                Text(
                    label,
                    Modifier.align(Alignment.Center).padding(vertical = 12.dp),
                    color = if (isSelected) Color.White else AxisColor,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 13.sp
                )
            }
        }
    }
}

