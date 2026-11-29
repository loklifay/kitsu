package dev.loklifay.kitsu.ui.components.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.ui.components.common.listeningTimeLabel
import dev.loklifay.kitsu.ui.theme.KitsuRadius

/** The last bar (today) is in the accent. [dayLabels] name the bars, one per value, oldest first. */
@Composable
fun ListeningStatsCard(
    dailyPlayCounts: List<Int>,
    totalPlayCount: Int,
    totalListeningMs: Long,
    dayLabels: List<String>,
    modifier: Modifier = Modifier,
) {
    val resources = LocalResources.current
    Surface(
        shape = RoundedCornerShape(KitsuRadius.XL),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.stats_listening_activity),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = pluralStringResource(R.plurals.stats_play_count, totalPlayCount, totalPlayCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = listeningTimeLabel(totalListeningMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            ListeningBarChart(
                values = dailyPlayCounts.map { it.toFloat() },
                labels = dayLabels,
                accentIndex = dailyPlayCounts.lastIndex,
                chartHeight = CHART_HEIGHT,
                describe = { index ->
                    val plays = dailyPlayCounts[index]
                    val day = dayLabels.getOrNull(index).orEmpty()
                    "$day: " + resources.getQuantityString(R.plurals.stats_play_count, plays, plays)
                },
            )
        }
    }
}

private val CHART_HEIGHT = 72.dp
