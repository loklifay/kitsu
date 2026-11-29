package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.annotation.DrawableRes

/** One slot of an [IconPillTile]; [tinted] draws a Lucide glyph in the pill's colours, otherwise the image as is. */
data class IconPillOption(
    val key: String,
    val label: String,
    @param:DrawableRes val icon: Int,
    val tinted: Boolean = true,
)
