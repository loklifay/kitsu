package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Haptics for player controls, wheel detents and long-press selection only: a player must not buzz over its audio. */
@Singleton
class HapticService @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        manager.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }

    var isEnabled: Boolean = true

    fun playerControl() {
        vibrate(HapticType.MEDIUM)
    }

    fun longPress() {
        vibrate(HapticType.MEDIUM)
    }

    fun selection() {
        vibrate(HapticType.SELECTION)
    }

    private fun vibrate(type: HapticType) {
        if (!isEnabled || !vibrator.hasVibrator()) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val effect = when (type) {
                HapticType.MEDIUM -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                HapticType.SELECTION -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            }
            vibrator.vibrate(effect)
        } else {
            // Fallback pulse lengths in ms, ordered by weight.
            @Suppress("MagicNumber")
            val durationMs = when (type) {
                HapticType.MEDIUM -> 20L
                HapticType.SELECTION -> 5L
            }
            @Suppress("DEPRECATION")
            vibrator.vibrate(durationMs)
        }
    }

    private enum class HapticType {
        MEDIUM,
        SELECTION,
    }
}
