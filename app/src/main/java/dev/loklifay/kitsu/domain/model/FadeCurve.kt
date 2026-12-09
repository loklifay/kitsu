package dev.loklifay.kitsu.domain.model

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

/** The two gains of a crossfade at one moment, each 0..1. */
data class FadeGains(val outgoing: Float, val incoming: Float)

/**
 * How the outgoing track hands its loudness to the incoming one. The settings screen draws its graph
 * from [gains] too, so the picture is the fade that plays. [key] is the stored preference value.
 */
enum class FadeCurve(val key: String) {
    LINEAR("linear"),

    /** Keeps the summed power, and so the perceived loudness, constant. */
    EQUAL_POWER("equal_power"),

    /** Lingers at both ends and crosses quickly in the middle. */
    S_CURVE("s_curve"),
    ;

    /** [progress] runs from 0 (only the outgoing track) to 1 (only the incoming one). */
    fun gains(progress: Float): FadeGains {
        val t = progress.coerceIn(0f, 1f)
        return when (this) {
            LINEAR -> FadeGains(outgoing = 1f - t, incoming = t)

            EQUAL_POWER -> FadeGains(outgoing = sqrt(1f - t), incoming = sqrt(t))

            S_CURVE -> FadeGains(
                outgoing = 0.5f * (1f + cos(PI.toFloat() * t)),
                incoming = 0.5f * (1f - cos(PI.toFloat() * t)),
            )
        }
    }

    companion object {
        fun fromKey(key: String): FadeCurve = entries.firstOrNull { it.key == key } ?: EQUAL_POWER
    }
}
