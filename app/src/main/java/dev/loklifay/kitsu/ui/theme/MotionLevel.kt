package dev.loklifay.kitsu.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable

/**
 * How much the interface moves, from the "Animations" setting; [key] is what [LocalAnimationsLevel]
 * holds, so never rename it. [MINIMAL] keeps fades and drops every slide, scale and bounce.
 */
enum class MotionLevel(val key: String) {
    FULL("full"),
    MINIMAL("minimal"),
    OFF("off"),
    ;

    /** Decorative motion (a badge's pop, a marquee, a spinning disc) runs only at [FULL]. */
    val decorates: Boolean get() = this == FULL

    fun enter(full: EnterTransition): EnterTransition = when (this) {
        FULL -> full
        MINIMAL -> fadeIn(tween(MINIMAL_FADE_MS))
        OFF -> EnterTransition.None
    }

    fun exit(full: ExitTransition): ExitTransition = when (this) {
        FULL -> full
        MINIMAL -> fadeOut(tween(MINIMAL_FADE_MS))
        OFF -> ExitTransition.None
    }

    /** For a value that must still arrive: [OFF] snaps to it. */
    fun <T> spec(full: AnimationSpec<T>, minimal: AnimationSpec<T> = tween(MINIMAL_FADE_MS)): AnimationSpec<T> =
        when (this) {
            FULL -> full
            MINIMAL -> minimal
            OFF -> snap()
        }

    companion object {
        const val MINIMAL_FADE_MS = 150

        fun fromKey(key: String?): MotionLevel = entries.firstOrNull { it.key == key } ?: FULL
    }
}

@Composable
@ReadOnlyComposable
fun currentMotion(): MotionLevel = MotionLevel.fromKey(LocalAnimationsLevel.current)
