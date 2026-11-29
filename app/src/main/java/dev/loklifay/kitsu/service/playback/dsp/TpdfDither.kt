package dev.loklifay.kitsu.service.playback.dsp

import kotlin.math.abs
import kotlin.math.floor

/**
 * Rounds to 16 bits through ±1 step TPDF dither, optionally Shibata-shaped. After [SILENCE_SECONDS] of
 * digital silence the dither stops so a DAC can sleep on the zeros.
 */
internal class TpdfDither(seed: Long = DEFAULT_SEED) {

    /** xorshift64: no allocation on the audio thread, and the two halves of one step are the two uniforms. */
    private var state = seed

    private var coefficients = DoubleArray(0)

    /** Each channel's past errors, twice over, so a window of `coefficients.size` is read without a wrap. */
    private var errors = DoubleArray(0)
    private var positions = IntArray(0)
    private var silenceLimit = 0
    private var silentFrames = 0

    /** Shaping was asked for and the stream's rate has a filter; any other rate gets plain TPDF. */
    val isShaping: Boolean
        get() = coefficients.isNotEmpty()

    /** Room the shaped noise needs under full scale: [MAX_ERROR] once plus once per tap; plain TPDF uses the clamp. */
    var headroom = 0.0
        private set

    fun configure(sampleRate: Int, channelCount: Int, shaping: Boolean) {
        coefficients = if (shaping) shapingFilterFor(sampleRate) else DoubleArray(0)
        errors = DoubleArray(channelCount * 2 * coefficients.size)
        positions = IntArray(channelCount)
        silenceLimit = sampleRate * SILENCE_SECONDS
        silentFrames = 0
        headroom = if (isShaping) MAX_ERROR * (1 + coefficients.sumOf { abs(it) }) else 0.0
    }

    /** Called once per frame ahead of its samples, with whether every channel of the input was zero. */
    fun startFrame(silent: Boolean) {
        if (!silent) {
            silentFrames = 0
        } else if (silentFrames < silenceLimit && ++silentFrames == silenceLimit) {
            errors.fill(0.0)
        }
    }

    fun quantize(sample: Double, channel: Int): Short {
        if (silenceLimit > 0 && silentFrames >= silenceLimit) return round(sample)
        val taps = coefficients.size
        if (taps == 0) return clamp(floor(sample + noise() + 0.5))

        val base = channel * 2 * taps
        var position = positions[channel]
        var target = sample
        for (tap in 0 until taps) target -= coefficients[tap] * errors[base + position + tap]
        val rounded = floor(target + noise() + 0.5)
        // Measured before the clamp, so a clipped sample cannot feed a runaway error back.
        val error = rounded - target
        position = if (position == 0) taps - 1 else position - 1
        errors[base + position] = error
        errors[base + position + taps] = error
        positions[channel] = position
        return clamp(rounded)
    }

    /** For a sample already on the 16-bit grid. */
    fun round(sample: Double): Short = clamp(floor(sample + 0.5))

    private fun noise(): Double {
        var next = state
        next = next xor (next shl XORSHIFT_A)
        next = next xor (next ushr XORSHIFT_B)
        next = next xor (next shl XORSHIFT_C)
        state = next
        return ((next ushr Int.SIZE_BITS) - (next and LOW_HALF)) * UNIFORM_SCALE
    }

    private fun clamp(rounded: Double): Short = when {
        rounded >= Short.MAX_VALUE -> Short.MAX_VALUE
        rounded <= Short.MIN_VALUE -> Short.MIN_VALUE
        else -> rounded.toInt().toShort()
    }

    companion object {
        const val SILENCE_SECONDS = 1

        /** The dither's ±1 step plus the rounding's half. */
        private const val MAX_ERROR = 1.5
        private const val DEFAULT_SEED = 0x2545F4914F6CDD1DL
        private const val XORSHIFT_A = 13
        private const val XORSHIFT_B = 7
        private const val XORSHIFT_C = 17
        private const val LOW_HALF = 0xFFFF_FFFFL
        private const val UNIFORM_SCALE = 1.0 / 4_294_967_296.0

        /** SoX picks a filter within 5 % of the rate it was designed for. */
        private const val RATE_LEEWAY = 0.05

        /** The Shibata filters SoX ships for these rates (`src/dither.c`, LGPL-2.1-or-later). */
        private val SHIBATA_48K = doubleArrayOf(
            2.8720729351043701172, -5.0413231849670410156, 6.2442994117736816406,
            -5.8483986854553222656, 3.7067542076110839844, -1.0495119094848632812,
            -1.1830236911773681641, 2.1126792430877685547, -1.9094531536102294922,
            0.99913084506988525391, -0.17090806365013122559, -0.32615602016448974609,
            0.39127644896507263184, -0.26876461505889892578, 0.097676105797290802002,
            -0.023473845794796943665,
        )
        private val SHIBATA_44K = doubleArrayOf(
            2.6773197650909423828, -4.8308925628662109375, 6.570110321044921875,
            -7.4572014808654785156, 6.7263274192810058594, -4.8481650352478027344,
            2.0412089824676513672, 0.7006359100341796875, -2.9537565708160400391,
            4.0800385475158691406, -4.1845216751098632812, 3.3311812877655029297,
            -2.1179926395416259766, 0.879302978515625, -0.031759146600961685181,
            -0.42382788658142089844, 0.47882103919982910156, -0.35490813851356506348,
            0.17496839165687561035, -0.060908168554306030273,
        )
        private val SHAPING_FILTERS = listOf(48_000 to SHIBATA_48K, 44_100 to SHIBATA_44K)

        fun shapingFilterFor(sampleRate: Int): DoubleArray = SHAPING_FILTERS
            .firstOrNull { (rate, _) -> abs(sampleRate - rate) <= rate * RATE_LEEWAY }
            ?.second
            ?.copyOf()
            ?: DoubleArray(0)
    }
}
