package dev.loklifay.kitsu.service.playback.dsp

import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Look-ahead true-peak limiter under [ceiling] with one gain for all channels so the image stays put (Signalsmith's
 * construction). The first frames only fill the look-ahead and [drain] hands them on, so nothing is lost.
 */
internal class PeakLimiter {

    private val detector = TruePeakDetector()
    private var channelCount = 0
    private var release = 1.0

    /** The hold and the average, in frames: the look-ahead and the frame itself. */
    private var window = 1

    /** Frames the audio is held back: the look-ahead plus the detector's latency. */
    private var delay = 0
    private var audio = DoubleArray(0)
    private var audioPosition = 0

    /** Slots at the front of [audio] that hold nothing yet, so that their turn hands nothing on. */
    private var vacant = 0

    var held = 0
        private set

    private var holdValues = DoubleArray(0)
    private var holdSteps = LongArray(0)
    private var holdFront = 0
    private var holdSize = 0
    private var step = 0L

    private var envelope = 1.0
    private var averaged = DoubleArray(0)
    private var averagedPosition = 0
    private var averagedSum = 0.0

    /** Below [FULL_SCALE] by whatever the dither after it may still add. */
    var ceiling = FULL_SCALE

    /** Peaks caught since [resetCounts], each one counted once however long it holds the gain down. */
    var engagements = 0
        private set

    /** Those of [engagements] whose samples stayed under the ceiling: the peak lay between them. */
    var betweenSamples = 0
        private set

    /** The lowest gain since [resetCounts]; 1.0 when nothing was caught. */
    var deepestGain = 1.0
        private set

    /** Starts over empty and at unity, which is also what a seek needs. */
    fun configure(sampleRate: Int, channelCount: Int) {
        this.channelCount = channelCount
        val lookahead = if (sampleRate > 0) (LOOKAHEAD_SECONDS * sampleRate).roundToInt().coerceAtLeast(1) else 1
        release = if (sampleRate > 0) 1.0 - exp(-1.0 / (RELEASE_SECONDS * sampleRate)) else 1.0
        window = lookahead + 1
        delay = lookahead + TruePeakDetector.LATENCY
        detector.configure(channelCount)
        audio = DoubleArray(delay * channelCount)
        holdValues = DoubleArray(window + 1)
        holdSteps = LongArray(window + 1)
        averaged = DoubleArray(window)
        clear()
    }

    fun clear() {
        detector.reset()
        audio.fill(0.0)
        audioPosition = 0
        vacant = delay
        held = 0
        holdFront = 0
        holdSize = 0
        step = 0L
        envelope = 1.0
        averaged.fill(1.0)
        averagedPosition = 0
        averagedSum = window.toDouble()
    }

    val latencyFrames: Int get() = delay

    fun resetCounts() {
        engagements = 0
        betweenSamples = 0
        deepestGain = 1.0
    }

    /** Takes [frame] in; true when [frame] now holds the frame [delay] frames older, limited, to hand on. */
    fun process(frame: DoubleArray): Boolean = advance(frame, audible = true)

    fun drain(frame: DoubleArray): Boolean {
        while (held > 0) {
            frame.fill(0.0, 0, channelCount)
            if (advance(frame, audible = false)) return true
        }
        vacant = delay
        return false
    }

    private fun advance(frame: DoubleArray, audible: Boolean): Boolean {
        val peak = detector.push(frame)
        val floor = hold(if (peak > ceiling) ceiling / peak else 1.0)
        if (floor < envelope) {
            if (envelope >= RECOVERED) {
                engagements++
                if (detector.samplePeak <= ceiling) betweenSamples++
            }
            envelope = floor
        } else {
            envelope += (floor - envelope) * release
        }
        val gain = average(envelope)

        if (audible) held++
        val base = audioPosition * channelCount
        audioPosition = (audioPosition + 1) % delay
        if (vacant > 0) {
            vacant--
            frame.copyInto(audio, base, 0, channelCount)
            return false
        }
        for (channel in 0 until channelCount) {
            val incoming = frame[channel]
            frame[channel] = audio[base + channel] * gain
            audio[base + channel] = incoming
        }
        held--
        if (gain < deepestGain) deepestGain = gain
        return true
    }

    /** The lowest of the last [window] values, through a queue that keeps only those that can still win. */
    private fun hold(value: Double): Double {
        val capacity = holdValues.size
        while (holdSize > 0 && holdValues[(holdFront + holdSize - 1) % capacity] >= value) holdSize--
        val back = (holdFront + holdSize) % capacity
        holdValues[back] = value
        holdSteps[back] = step
        holdSize++
        if (holdSteps[holdFront] <= step - window) {
            holdFront = (holdFront + 1) % capacity
            holdSize--
        }
        step++
        return holdValues[holdFront]
    }

    private fun average(value: Double): Double {
        averagedSum += value - averaged[averagedPosition]
        averaged[averagedPosition] = value
        if (++averagedPosition == window) {
            averagedPosition = 0
            // Summed afresh once a lap, so rounding cannot creep in over hours of audio.
            averagedSum = averaged.sum()
        }
        return averagedSum / window
    }

    companion object {
        const val FULL_SCALE = Short.MAX_VALUE.toDouble()
        const val LOOKAHEAD_SECONDS = 0.005
        const val RELEASE_SECONDS = 0.05

        /** Within 0.01 dB of unity the limiter counts as let go, so the next catch is a new one. */
        private const val RECOVERED = 0.9988
    }
}
