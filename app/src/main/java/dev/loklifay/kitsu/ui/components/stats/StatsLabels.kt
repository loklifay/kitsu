package dev.loklifay.kitsu.ui.components.stats

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.service.StatsPeriod

@Composable
fun statsPeriodLabel(period: StatsPeriod): String = stringResource(
    when (period) {
        StatsPeriod.TODAY -> R.string.stats_period_today
        StatsPeriod.WEEK -> R.string.stats_period_week
        StatsPeriod.MONTH -> R.string.stats_period_month
        StatsPeriod.YEAR -> R.string.stats_period_year
        StatsPeriod.ALL_TIME -> R.string.stats_period_all_time
    },
)
