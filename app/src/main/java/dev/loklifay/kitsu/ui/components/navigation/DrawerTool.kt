package dev.loklifay.kitsu.ui.components.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R

enum class DrawerTool(@param:StringRes val label: Int, @param:DrawableRes val icon: Int) {
    SEARCH(R.string.action_search, Lucide.drawable.lucide_ic_search),
    STATISTICS(R.string.stats_title, Lucide.drawable.lucide_ic_chart_column),
    RADIO(R.string.radio_title, Lucide.drawable.lucide_ic_radio),
    EQUALIZER(R.string.eq_title, Lucide.drawable.lucide_ic_sliders_horizontal),
}
