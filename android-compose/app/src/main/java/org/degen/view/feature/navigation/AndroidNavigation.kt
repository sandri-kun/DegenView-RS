package org.degen.view.feature.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.degen.view.R
import org.degen.view.feature.chart.ui.ChartPalette.axis as AxisColor

internal enum class AndroidDestination { Watchlist, Chart, Explore, Community, Menu }

@Composable
internal fun DestinationPlaceholder(destination: AndroidDestination, modifier: Modifier = Modifier) {
    val title = when (destination) {
        AndroidDestination.Watchlist -> R.string.android_nav_watchlist
        AndroidDestination.Explore -> R.string.android_nav_explore
        AndroidDestination.Community -> R.string.android_nav_community
        AndroidDestination.Menu -> R.string.android_nav_menu
        AndroidDestination.Chart -> R.string.android_nav_chart
    }
    Column(
        modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stringResource(title), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        Text(
            stringResource(R.string.android_section_description),
            Modifier.padding(top = 8.dp),
            color = AxisColor,
            fontSize = 13.sp
        )
    }
}

@Composable
internal fun AndroidBottomNavigationBar(selectedDestination: AndroidDestination, onSelect: (AndroidDestination) -> Unit) {
    val context = LocalContext.current
    val tabs = listOf(
        AndroidDestination.Watchlist to R.string.android_nav_watchlist,
        AndroidDestination.Chart to R.string.android_nav_chart,
        AndroidDestination.Explore to R.string.android_nav_explore,
        AndroidDestination.Community to R.string.android_nav_community,
        AndroidDestination.Menu to R.string.android_nav_menu
    )
    Row(
        Modifier.fillMaxWidth()
            .background(Color(0xFF090909))
            .padding(top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { (tab, label) ->
            val isSelected = selectedDestination == tab
            Column(
                Modifier.weight(1f)
                    .semantics {
                        contentDescription = context.getString(label)
                        selected = isSelected
                    }
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Tab) { onSelect(tab) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    when (tab) {
                        AndroidDestination.Watchlist -> "▤"
                        AndroidDestination.Chart -> "⌁"
                        AndroidDestination.Explore -> "◉"
                        AndroidDestination.Community -> "♧"
                        AndroidDestination.Menu -> "☰"
                    },
                    color = if (isSelected) Color.White else AxisColor,
                    fontSize = 23.sp
                )
                Text(
                    stringResource(label),
                    color = if (isSelected) Color.White else AxisColor,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        }
    }
}

