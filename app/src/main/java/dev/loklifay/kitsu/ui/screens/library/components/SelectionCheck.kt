package dev.loklifay.kitsu.ui.screens.library.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.theme.MotionLevel
import dev.loklifay.kitsu.ui.theme.currentMotion

/** Dims a cover and stamps a check on it while its track is part of a multi-selection. */
@Composable
fun SelectionCheck(selected: Boolean, modifier: Modifier = Modifier, checkSize: Dp = 24.dp) {
    val motion = currentMotion()
    val progress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = motion.spec(spring(dampingRatio = 0.6f, stiffness = 600f)),
        label = "selection_check",
    )
    val scaled = motion == MotionLevel.FULL
    // Rows outside a selection compose nothing here: a library list holds thousands of them.
    if (progress == 0f) return
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = progress.coerceIn(0f, 1f) }
            .background(scheme.scrim.copy(alpha = COVER_DIM)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(checkSize)
                .graphicsLayer {
                    if (scaled) {
                        scaleX = progress
                        scaleY = progress
                    }
                }
                .clip(CircleShape)
                .background(scheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = lucide(Lucide.drawable.lucide_ic_check),
                contentDescription = null,
                tint = scheme.onPrimary,
                modifier = Modifier.size(checkSize * CHECK_GLYPH_SHARE),
            )
        }
    }
}

private const val COVER_DIM = 0.35f
private const val CHECK_GLYPH_SHARE = 0.65f
