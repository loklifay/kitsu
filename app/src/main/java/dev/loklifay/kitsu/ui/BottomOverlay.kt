package dev.loklifay.kitsu.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp

/**
 * How far the floating bottom stack reaches into the content, measured in [KitsuApp]; scrollable
 * screens add it to their bottom padding.
 */
val LocalBottomOverlayPadding = compositionLocalOf { 0.dp }
