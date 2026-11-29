package dev.loklifay.kitsu.ui.components.common

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.domain.model.OutputMode

@DrawableRes
fun outputModeIcon(mode: OutputMode): Int = when (mode) {
    OutputMode.PROCESSING -> Lucide.drawable.lucide_ic_wand_sparkles
    OutputMode.PURE -> Lucide.drawable.lucide_ic_gem
    OutputMode.BATTERY -> Lucide.drawable.lucide_ic_leaf
}

@Composable
fun outputModeLabel(mode: OutputMode): String = stringResource(
    when (mode) {
        OutputMode.PROCESSING -> R.string.output_mode_processing
        OutputMode.PURE -> R.string.output_mode_pure
        OutputMode.BATTERY -> R.string.output_mode_battery
    },
)
