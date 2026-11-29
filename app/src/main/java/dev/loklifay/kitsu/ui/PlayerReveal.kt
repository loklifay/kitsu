package dev.loklifay.kitsu.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.theme.MotionLevel
import dev.loklifay.kitsu.ui.theme.currentMotion

/**
 * How far the full player has slid up (0 hidden, 1 open). `playerExpanded` stays the source of truth; this follows
 * it except while a finger drags the player out of the mini-player.
 */
@Stable
class PlayerReveal internal constructor(expanded: Boolean) {
    private val openFraction = Animatable(if (expanded) 1f else 0f)

    private var releaseVelocity = 0f

    /** The "Animations" setting; below full the sheet jumps to where it settles. */
    internal var motion = MotionLevel.FULL

    val fraction: Float get() = openFraction.value

    /** Whether the player has to be composed at all: read in composition, it flips only at the ends. */
    val isVisible: Boolean by derivedStateOf { openFraction.value > 0f }

    /** The player covers the whole app, so what is under it can stop drawing. */
    val isFullyOpen: Boolean by derivedStateOf { openFraction.value >= 1f }

    suspend fun follow(expanded: Boolean) {
        val velocity = releaseVelocity
        releaseVelocity = 0f
        openFraction.animateTo(if (expanded) 1f else 0f, revealSpec(), velocity)
    }

    private fun revealSpec(): AnimationSpec<Float> = motion.spec(REVEAL_SPRING, minimal = snap())

    /** Call before flipping `playerExpanded` on a release, so the sheet keeps the finger's speed. */
    fun carryVelocity(velocityFractionPerSec: Float) {
        releaseVelocity = velocityFractionPerSec
    }

    suspend fun drag(fraction: Float) {
        openFraction.snapTo(fraction.coerceIn(0f, 1f))
    }

    /** Slides back to where it was after a release that did not change whether the player is open. */
    suspend fun settleBack(open: Boolean, velocityFractionPerSec: Float) {
        openFraction.animateTo(if (open) 1f else 0f, revealSpec(), velocityFractionPerSec)
    }
}

@Composable
fun rememberPlayerReveal(expanded: Boolean): PlayerReveal {
    val reveal = remember { PlayerReveal(expanded) }
    val motion = currentMotion()
    SideEffect { reveal.motion = motion }
    LaunchedEffect(expanded) { reveal.follow(expanded) }
    return reveal
}

/**
 * Where a released drag leaves the player. A fling decides by its direction; otherwise it takes a
 * quarter of the way to open a closed player and a fifth of the way down to close an open one.
 */
fun revealSettlesOpen(fraction: Float, velocityFractionPerSec: Float, wasOpen: Boolean): Boolean = when {
    velocityFractionPerSec >= FLING_FRACTION_PER_SEC -> true
    velocityFractionPerSec <= -FLING_FRACTION_PER_SEC -> false
    wasOpen -> fraction >= 1f - CLOSE_THRESHOLD
    else -> fraction >= OPEN_THRESHOLD
}

/** The player as a sheet rising from the bottom edge, its top corners rounding off only near the end. */
fun Modifier.playerRevealLayer(reveal: PlayerReveal): Modifier = graphicsLayer {
    val hidden = 1f - reveal.fraction
    translationY = hidden * size.height
    val corner = SHEET_CORNER.toPx() * (hidden * CORNER_RAMP).coerceIn(0f, 1f)
    shape = RoundedCornerShape(topStart = corner, topEnd = corner)
    clip = true
}

/** Darkens the app under the rising player. */
fun Modifier.playerRevealScrim(reveal: PlayerReveal): Modifier = drawBehind {
    drawRect(Color.Black.copy(alpha = reveal.fraction * SCRIM_ALPHA))
}

/** The app under a fully open player is not drawn; it would cost a full-screen pass every frame. */
fun Modifier.hiddenUnderOpenPlayer(reveal: PlayerReveal): Modifier = graphicsLayer {
    alpha = if (reveal.fraction >= 1f) 0f else 1f
}

/** The mini-player fades out as the player rises. */
fun Modifier.miniPlayerRevealFade(reveal: PlayerReveal): Modifier = graphicsLayer {
    alpha = 1f - (reveal.fraction * MINI_FADE_RATE).coerceIn(0f, 1f)
}

private val REVEAL_SPRING = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
)
private const val OPEN_THRESHOLD = 0.25f
private const val CLOSE_THRESHOLD = 0.2f
private const val FLING_FRACTION_PER_SEC = 1.5f
private const val CORNER_RAMP = 4f
private const val MINI_FADE_RATE = 4f
private val SHEET_CORNER = KitsuRadius.XXXL
private const val SCRIM_ALPHA = 0.5f
