package dev.loklifay.kitsu.ui.screens.player.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import dev.loklifay.kitsu.domain.service.ArtworkColors
import dev.loklifay.kitsu.ui.components.common.accentOr
import dev.loklifay.kitsu.ui.theme.withContrastAgainst

/** Light grey, since the player is dark in either theme. */
val NEUTRAL_TRACK_ACCENT = Color(0xFFBBBBBB)

internal val PLAYER_BACKDROP = Color(0xFF333333)

/** The artwork's accent lifted until it reads as text on the player's backdrop; a dark cover gives a dark vibrant. */
fun ArtworkColors.playerAccent(fallback: Color = NEUTRAL_TRACK_ACCENT): Color =
    accentOr(fallback).withContrastAgainst(PLAYER_BACKDROP)

@Immutable
data class ProgressColors(val accent: Color, val gradientStart: Color?, val gradientEnd: Color?)

fun progressColors(key: String, artworkColors: ArtworkColors, appAccent: Color): ProgressColors {
    val accent = when (key) {
        // White in either theme: every player style draws on a darkened backdrop.
        "neutral" -> Color.White

        "app_accent" -> appAccent

        else -> artworkColors.playerAccent()
    }
    val gradient = key == "gradient" && !artworkColors.isDefault
    return ProgressColors(
        accent = accent,
        gradientStart = if (gradient) artworkColors.gradientStart else null,
        gradientEnd = if (gradient) artworkColors.primary else null,
    )
}

/** [neutral] differs between the player and the always-on screen. */
fun visualizerAccent(key: String, artworkColors: ArtworkColors, appAccent: Color, neutral: Color): Color = when (key) {
    "app_accent" -> appAccent
    "neutral" -> neutral
    else -> artworkColors.playerAccent()
}
