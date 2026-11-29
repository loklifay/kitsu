package dev.loklifay.kitsu.ui.components.common

import androidx.compose.ui.graphics.Color
import dev.loklifay.kitsu.domain.service.ArtworkColors

fun ArtworkColors.accentOr(fallback: Color): Color = if (isDefault) fallback else primary
