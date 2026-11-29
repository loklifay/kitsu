package dev.loklifay.kitsu.domain.service.loudness

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * ITU-R BS.1770-4 loudness as EBU R128 measures it: 400 ms blocks every 100 ms counted into a [LoudnessHistogram].
 * Takes interleaved samples at ±1 full scale; also keeps the [TruePeakMeter] peak.
 */
class LoudnessMeter(sampleRate: Int, private val channels: Int) {

    private val filters = Array(channels) { KWeightingFilter(sampleRate) }
    private val weights = DoubleArray(channels) { channelWeight(channels, it) }
    private val framesPerStep = (sampleRate / STEPS_PER_SECOND.toDouble()).roundToInt().coerceAtLeast(1)

    private val channelSums = DoubleArray(channels)
    private val stepEnergies = DoubleArray(STEPS_PER_BLOCK)
    private var channel = 0
    private var framesInStep = 0
    private var steps = 0

    val histogram = LoudnessHistogram()

    private val truePeak = TruePeakMeter(sampleRate, channels)

    val peak: Float get() = truePeak.peak

    fun add(sample: Float) {
        truePeak.add(sample)
        val filtered = filters[channel].process(sample.toDouble())
        channelSums[channel] += filtered * filtered
        channel++
        if (channel < channels) return
        channel = 0
        framesInStep++
        if (framesInStep == framesPerStep) closeStep()
    }

    /** A block is the last four steps; the first one closes 400 ms in, and a trailing partial step never counts. */
    private fun closeStep() {
        var energy = 0.0
        for (index in 0 until channels) {
            energy += weights[index] * channelSums[index] / framesPerStep
            channelSums[index] = 0.0
        }
        framesInStep = 0
        stepEnergies[steps % STEPS_PER_BLOCK] = energy
        steps++
        if (steps >= STEPS_PER_BLOCK) histogram.add(stepEnergies.average())
    }

    private companion object {
        const val STEPS_PER_SECOND = 10
        const val STEPS_PER_BLOCK = 4
        const val SURROUND_WEIGHT = 1.41
        const val FIVE_ONE_CHANNELS = 6
        const val FIVE_ONE_LFE = 3
        const val FIVE_ONE_FIRST_SURROUND = 4

        /** BS.1770 weights for 5.1 in Android's channel order (L R C LFE Ls Rs); every other layout weighs 1. */
        fun channelWeight(channels: Int, index: Int): Double = when {
            channels != FIVE_ONE_CHANNELS -> 1.0
            index == FIVE_ONE_LFE -> 0.0
            index >= FIVE_ONE_FIRST_SURROUND -> SURROUND_WEIGHT
            else -> 1.0
        }
    }
}

/**
 * BS.1770's two stages (the head shelf and the RLB high-pass), derived for any sample rate the way
 * libebur128 does; at 48 kHz they give the coefficients printed in the standard.
 */
internal class KWeightingFilter(sampleRate: Int) {

    val shelf: Biquad
    val highPass: Biquad

    init {
        val shelfK = tan(PI * SHELF_HZ / sampleRate)
        val vh = 10.0.pow(SHELF_GAIN_DB / DB_PER_AMPLITUDE_DECADE)
        val vb = vh.pow(SHELF_VB_EXPONENT)
        val shelfA0 = 1.0 + shelfK / SHELF_Q + shelfK * shelfK
        shelf = Biquad(
            b0 = (vh + vb * shelfK / SHELF_Q + shelfK * shelfK) / shelfA0,
            b1 = 2.0 * (shelfK * shelfK - vh) / shelfA0,
            b2 = (vh - vb * shelfK / SHELF_Q + shelfK * shelfK) / shelfA0,
            a1 = 2.0 * (shelfK * shelfK - 1.0) / shelfA0,
            a2 = (1.0 - shelfK / SHELF_Q + shelfK * shelfK) / shelfA0,
        )
        val passK = tan(PI * HIGH_PASS_HZ / sampleRate)
        val passA0 = 1.0 + passK / HIGH_PASS_Q + passK * passK
        highPass = Biquad(
            b0 = 1.0,
            b1 = -2.0,
            b2 = 1.0,
            a1 = 2.0 * (passK * passK - 1.0) / passA0,
            a2 = (1.0 - passK / HIGH_PASS_Q + passK * passK) / passA0,
        )
    }

    fun process(sample: Double): Double = highPass.process(shelf.process(sample))

    private companion object {
        const val DB_PER_AMPLITUDE_DECADE = 20.0
        const val SHELF_HZ = 1681.974450955533
        const val SHELF_GAIN_DB = 3.999843853973347
        const val SHELF_Q = 0.7071752369554196
        const val SHELF_VB_EXPONENT = 0.4996667741545416
        const val HIGH_PASS_HZ = 38.13547087602444
        const val HIGH_PASS_Q = 0.5003270373238773
    }
}

/** Transposed direct form II, in doubles: the high-pass sits at 38 Hz, where floats lose the signal. */
internal class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
    private var z1 = 0.0
    private var z2 = 0.0

    fun process(input: Double): Double {
        val output = b0 * input + z1
        z1 = b1 * input - a1 * output + z2
        z2 = b2 * input - a2 * output
        return output
    }
}
