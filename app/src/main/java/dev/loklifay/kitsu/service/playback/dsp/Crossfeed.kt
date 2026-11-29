package dev.loklifay.kitsu.service.playback.dsp

import dev.loklifay.kitsu.domain.model.CrossfeedPreset
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow

/**
 * Boris Mikhaylov's bs2b on the first two channels: each ear gets the other channel low-passed and its own
 * high-boosted. The coefficients are libbs2b's, so a centred bass keeps exactly its level.
 */
internal class Crossfeed {

    var isActive = false
        private set

    private var lowPassGain = 0.0
    private var lowPassFeedback = 0.0
    private var highBoostGain = 0.0
    private var highBoostPreviousGain = 0.0
    private var highBoostFeedback = 0.0
    private var outputGain = 1.0

    private var lowLeft = 0.0
    private var lowRight = 0.0
    private var highLeft = 0.0
    private var highRight = 0.0
    private var previousLeft = 0.0
    private var previousRight = 0.0

    /** Keeps the filters' memory: a preset changed mid-track must not click. */
    fun configure(preset: CrossfeedPreset, sampleRate: Int) {
        isActive = preset != CrossfeedPreset.OFF && sampleRate > 0
        if (!isActive) return
        val lowGainDb = -preset.feedDb * LOW_SHARE_OF_FEED - CROSSOVER_DB
        val highGainDb = preset.feedDb * (1.0 - LOW_SHARE_OF_FEED) - CROSSOVER_DB
        val lowGain = decibelsToAmplitude(lowGainDb)
        val highGain = 1.0 - decibelsToAmplitude(highGainDb)
        val highCutoffHz = preset.cutoffHz *
            2.0.pow((lowGainDb - DB_PER_AMPLITUDE_DECADE * log10(highGain)) / DB_PER_CUTOFF_OCTAVE)

        val lowPole = exp(-TWO_PI * preset.cutoffHz / sampleRate)
        lowPassFeedback = lowPole
        lowPassGain = lowGain * (1.0 - lowPole)

        val highPole = exp(-TWO_PI * highCutoffHz / sampleRate)
        highBoostFeedback = highPole
        highBoostGain = 1.0 - highGain * (1.0 - highPole)
        highBoostPreviousGain = -highPole

        outputGain = 1.0 / (1.0 - highGain + lowGain)
    }

    fun reset() {
        lowLeft = 0.0
        lowRight = 0.0
        highLeft = 0.0
        highRight = 0.0
        previousLeft = 0.0
        previousRight = 0.0
    }

    fun apply(frame: DoubleArray) {
        val left = frame[0]
        val right = frame[1]
        lowLeft = lowPassGain * left + lowPassFeedback * lowLeft
        lowRight = lowPassGain * right + lowPassFeedback * lowRight
        highLeft = highBoostGain * left + highBoostPreviousGain * previousLeft + highBoostFeedback * highLeft
        highRight = highBoostGain * right + highBoostPreviousGain * previousRight + highBoostFeedback * highRight
        previousLeft = left
        previousRight = right
        frame[0] = (highLeft + lowRight) * outputGain
        frame[1] = (highRight + lowLeft) * outputGain
    }

    private companion object {
        const val DB_PER_AMPLITUDE_DECADE = 20.0
        const val TWO_PI = 2.0 * PI

        /** libbs2b's split: both filters sit 3 dB down, and five sixths of the feed comes off the far ear. */
        const val CROSSOVER_DB = 3.0
        const val LOW_SHARE_OF_FEED = 5.0 / 6.0
        const val DB_PER_CUTOFF_OCTAVE = 12.0

        fun decibelsToAmplitude(decibels: Double) = 10.0.pow(decibels / DB_PER_AMPLITUDE_DECADE)
    }
}
