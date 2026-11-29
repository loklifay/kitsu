package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.CrossfeedPreset
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.ProcessingOutput
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Read on the audio thread and written from the settings screen, so it holds only immutable values.
 * A processor rebuilds its coefficients when the object it last built from changes by identity.
 */
data class AudioDspConfig(
    val bands: List<ParametricBand> = emptyList(),
    val mono: Boolean = false,
    /** −100 hard left … +100 hard right. */
    val balance: Int = 0,
    /** Per-output attenuation in percent; 100 is unity, and the DSP never goes above it. */
    val gainPercent: Int = MAX_GAIN_PERCENT,
    /**
     * Bass boost and stereo widening on the platform's 0…1000 scale.
     * Set only where the vendor ships no engine for them, so the two never stack.
     */
    val bassBoost: Int = 0,
    val virtualizer: Int = 0,
    val crossfeed: CrossfeedPreset = CrossfeedPreset.OFF,
) {
    val isNeutral: Boolean
        get() = !mono &&
            balance == 0 &&
            gainPercent >= MAX_GAIN_PERCENT &&
            bassBoost == 0 &&
            virtualizer == 0 &&
            crossfeed == CrossfeedPreset.OFF &&
            bands.none { it.gainMb != 0 }

    companion object {
        const val MIN_BALANCE = -100
        const val MAX_BALANCE = 100
        const val MAX_GAIN_PERCENT = 100

        const val MAX_STRENGTH = 1000

        val NEUTRAL = AudioDspConfig()
    }
}

/**
 * The DSP configuration shared by every audio sink in the process; [AudioEffectsService] is its only writer.
 * Each `ExoPlayer` builds its own `AudioDspProcessor`, since shared filter state would cross audio threads.
 */
@Singleton
class AudioDspSettings @Inject constructor() {

    @Volatile
    var config: AudioDspConfig = AudioDspConfig.NEUTRAL

    /** A playback setting, not a profile's; written by `PlaybackSettingsBinder`. */
    @Volatile
    var output: ProcessingOutput = ProcessingOutput.FLOAT
}
