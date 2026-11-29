package dev.loklifay.kitsu.domain.service.loudness

import kotlin.math.abs

/**
 * A file's true peak per BS.1770 Annex 2: 4× oversampling below 96 kHz, 2× below 192 kHz, none above, as libebur128.
 * A gap is interpolated only when no phase could exceed the peak ([TruePeakFilter.maxGain] of its loudest sample).
 */
class TruePeakMeter(sampleRate: Int, private val channels: Int) {

    private val phases: List<DoubleArray> = when {
        sampleRate < HALF_OVERSAMPLING_RATE -> TruePeakFilter.phases.toList()
        sampleRate < NO_OVERSAMPLING_RATE -> listOf(TruePeakFilter.phases[TruePeakFilter.HALFWAY])
        else -> emptyList()
    }

    /** Each channel's last [TruePeakFilter.TAPS] samples, written twice so that the window is one contiguous run. */
    private val history = DoubleArray(channels * TruePeakFilter.TAPS * 2)
    private var position = 0
    private var channel = 0
    private var frame = 0L

    /** Per channel, the last frame whose sample could lift the peak through some window it sits in. */
    private val lastLoudFrame = LongArray(channels) { -TruePeakFilter.TAPS.toLong() }
    private var loudAbove = 0.0

    var peak = 0f
        private set
    private var exactPeak = 0.0

    fun add(sample: Float) {
        val value = sample.toDouble()
        val magnitude = abs(value)
        if (magnitude > exactPeak) raise(magnitude)
        if (magnitude > loudAbove) lastLoudFrame[channel] = frame
        val base = channel * TruePeakFilter.TAPS * 2
        history[base + position] = value
        history[base + position + TruePeakFilter.TAPS] = value
        if (frame - lastLoudFrame[channel] < TruePeakFilter.TAPS) {
            for (phase in phases) {
                val between = abs(TruePeakFilter.interpolate(phase, history, base + position + 1))
                if (between > exactPeak) raise(between)
            }
        }
        channel++
        if (channel < channels) return
        channel = 0
        position = (position + 1) % TruePeakFilter.TAPS
        frame++
    }

    // The bar only rises, so a sample that was quiet under it stays quiet: the skip never misses a peak.
    private fun raise(magnitude: Double) {
        exactPeak = magnitude
        peak = magnitude.toFloat()
        loudAbove = magnitude / TruePeakFilter.maxGain
    }

    private companion object {
        const val HALF_OVERSAMPLING_RATE = 96_000
        const val NO_OVERSAMPLING_RATE = 192_000
    }
}
