package dev.loklifay.kitsu.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The cover size of a track row, from "Appearance → Cover size in lists". Provided once in [KitsuApp].
 */
val LocalTrackCoverSize = compositionLocalOf { 56.dp }

/** The artwork a cover-less row falls back to scales with the cover, within icon sizes. */
fun trackCoverIconSize(coverSize: Dp): Dp = (coverSize * COVER_ICON_SHARE).coerceIn(MIN_COVER_ICON, MAX_COVER_ICON)

private const val COVER_ICON_SHARE = 0.45f
private val MIN_COVER_ICON = 18.dp
private val MAX_COVER_ICON = 32.dp
