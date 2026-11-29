package dev.loklifay.kitsu.service.playback.dsp

import dev.loklifay.kitsu.domain.service.loudness.TruePeakFilter
import kotlin.math.abs

/**
 * BS.1770 true peak: each gap between samples is interpolated at three points (4× oversampling) by
 * [TruePeakFilter], where a DAC's reconstruction can exceed full scale. Answers [LATENCY] frames late.
 */
internal class TruePeakDetector {

    private var channelCount = 0

    /** Each channel's last [TAPS] samples, written twice so that the window is always one contiguous run. */
    private var history = DoubleArray(0)
    private var position = 0
    private var previousGapPeak = 0.0

    /** The highest sample bordering the gaps [push] last measured: the frame it answered for and its neighbours. */
    var samplePeak = 0.0
        private set

    fun configure(channelCount: Int) {
        this.channelCount = channelCount
        history = DoubleArray(channelCount * TAPS * 2)
        position = 0
        previousGapPeak = 0.0
    }

    fun reset() {
        history.fill(0.0)
        position = 0
        previousGapPeak = 0.0
    }

    /** Takes the newest frame and returns the true peak of the one [LATENCY] frames before it. */
    fun push(frame: DoubleArray): Double {
        var samplePeak = 0.0
        var bordering = 0.0
        var gapPeak = 0.0
        for (channel in 0 until channelCount) {
            val base = channel * TAPS * 2
            history[base + position] = frame[channel]
            history[base + position + TAPS] = frame[channel]
            val oldest = base + position + 1
            val current = oldest + TAPS - 1 - LATENCY
            samplePeak = maxOf(samplePeak, abs(history[current]))
            bordering = maxOf(bordering, samplePeak, abs(history[current - 1]), abs(history[current + 1]))
            for (phase in TruePeakFilter.phases) {
                gapPeak = maxOf(gapPeak, abs(TruePeakFilter.interpolate(phase, history, oldest)))
            }
        }
        position = (position + 1) % TAPS
        // The frame's gap to the next one is new; its gap to the one before was measured a frame ago.
        val peak = maxOf(samplePeak, gapPeak, previousGapPeak)
        previousGapPeak = gapPeak
        this.samplePeak = bordering
        return peak
    }

    companion object {
        const val TAPS = TruePeakFilter.TAPS
        const val LATENCY = TruePeakFilter.LATENCY
    }
}
