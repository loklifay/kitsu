package dev.loklifay.kitsu.ui.screens.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.service.playback.VolumeGesture
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.KitsuRadius

/** How a press is made, drawn instead of named: dots for taps, a bar for a hold, ＋/− for volume steps. */
sealed interface PressGlyph {
    data class Taps(val count: Int) : PressGlyph

    data object Hold : PressGlyph

    /** Volume steps in order, true for up. */
    data class Steps(val up: List<Boolean>) : PressGlyph

    data class HeldStep(val up: Boolean) : PressGlyph

    companion object {
        const val TRIPLE = 3

        fun of(gesture: VolumeGesture): PressGlyph = when (gesture) {
            VolumeGesture.UP_UP -> Steps(listOf(true, true))
            VolumeGesture.DOWN_DOWN -> Steps(listOf(false, false))
            VolumeGesture.MIXED -> Steps(listOf(true, false))
            VolumeGesture.HOLD_UP -> HeldStep(up = true)
            VolumeGesture.HOLD_DOWN -> HeldStep(up = false)
        }
    }
}

@Composable
fun PressGlyphBadge(glyph: PressGlyph, active: Boolean, modifier: Modifier = Modifier) {
    val ink = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .size(width = 52.dp, height = 36.dp)
            .clip(RoundedCornerShape(KitsuRadius.M))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            when (glyph) {
                is PressGlyph.Taps -> repeat(glyph.count) { Dot(ink) }

                PressGlyph.Hold -> Bar(ink, width = 26)

                is PressGlyph.Steps -> glyph.up.forEach { StepIcon(it, ink) }

                is PressGlyph.HeldStep -> {
                    StepIcon(glyph.up, ink)
                    Bar(ink, width = 14)
                }
            }
        }
    }
}

@Composable
private fun Dot(color: Color) {
    Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
}

@Composable
private fun Bar(color: Color, width: Int) {
    Box(modifier = Modifier.size(width = width.dp, height = 7.dp).clip(CircleShape).background(color))
}

@Composable
private fun StepIcon(up: Boolean, color: Color) {
    Icon(
        imageVector = lucide(if (up) Lucide.drawable.lucide_ic_plus else Lucide.drawable.lucide_ic_minus),
        contentDescription = null,
        tint = color,
        modifier = Modifier.size(14.dp),
    )
}
