package dev.loklifay.kitsu.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import dev.loklifay.kitsu.domain.service.ArtworkColors
import dev.loklifay.kitsu.ui.components.common.accentOr
import dev.loklifay.kitsu.ui.theme.withContrastAgainst

/**
 * The colour the playing track's row is tinted with; null leaves the row plain with an accented title.
 */
val LocalPlayingTrackAccent = compositionLocalOf<Color?> { null }

/**
 * The queue's rule for the current row: the artwork's accent, the app's until the artwork has one, moved
 * until it reads as the row's title on [background] (a dark cover on a dark theme, a pale one on a light).
 */
fun currentRowAccent(artworkColors: ArtworkColors, appAccent: Color, background: Color): Color =
    artworkColors.accentOr(appAccent).withContrastAgainst(background)

fun playingTrackAccent(enabled: Boolean, artworkColors: ArtworkColors, appAccent: Color, background: Color): Color? =
    if (enabled) currentRowAccent(artworkColors, appAccent, background) else null
