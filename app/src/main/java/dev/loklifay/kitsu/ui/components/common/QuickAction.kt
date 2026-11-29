package dev.loklifay.kitsu.ui.components.common

import androidx.compose.ui.graphics.vector.ImageVector

/** [active] draws the tile in the accent colour. */
data class QuickAction(
    val icon: ImageVector,
    val label: String,
    val active: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)
