package dev.loklifay.kitsu.ui.components.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.loklifay.kitsu.R

/** "2h 13m" in the interface language; for time listened or music still to come, not a track's length. */
@Composable
fun listeningTimeLabel(ms: Long): String {
    val hours = ms / MS_PER_HOUR
    val minutes = (ms % MS_PER_HOUR) / MS_PER_MINUTE
    val hourSuffix = stringResource(R.string.home_stats_hours)
    val minuteSuffix = stringResource(R.string.home_stats_minutes)
    return if (hours > 0) "$hours$hourSuffix $minutes$minuteSuffix" else "$minutes$minuteSuffix"
}

private const val MS_PER_HOUR = 3_600_000L
private const val MS_PER_MINUTE = 60_000L
