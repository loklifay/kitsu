package dev.loklifay.kitsu.domain.model

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class BandShape { PEAKING, LOW_SHELF, HIGH_SHELF }

/**
 * One band of the parametric equalizer: where it acts, how hard, and how wide. Every number is the
 * user's, unlike the graphic equalizer's fixed frequencies. Gain is in millibels.
 */
@Serializable
data class ParametricBand(
    val frequencyHz: Int,
    val gainMb: Int = 0,
    val q: Float = DEFAULT_Q,
    val shape: BandShape = BandShape.PEAKING,
) {
    companion object {
        const val DEFAULT_Q = 1.0f
        const val MIN_Q = 0.1f
        const val MAX_Q = 10f
        const val MIN_FREQUENCY_HZ = 20
        const val MAX_FREQUENCY_HZ = 20_000
        const val MIN_GAIN_MB = -1500
        const val MAX_GAIN_MB = 1500

        /** Where a fresh band lands: the middle of the audible range, doing nothing yet. */
        val DEFAULT = ParametricBand(frequencyHz = 1_000)
    }
}

/** Brought inside the ranges the filter and the sliders agree on; a q that is no number is the default. */
fun ParametricBand.clamped() = copy(
    frequencyHz = frequencyHz.coerceIn(ParametricBand.MIN_FREQUENCY_HZ, ParametricBand.MAX_FREQUENCY_HZ),
    gainMb = gainMb.coerceIn(ParametricBand.MIN_GAIN_MB, ParametricBand.MAX_GAIN_MB),
    q = q.takeIf { it.isFinite() }?.coerceIn(ParametricBand.MIN_Q, ParametricBand.MAX_Q) ?: ParametricBand.DEFAULT_Q,
)

fun encodeParametricBands(bands: List<ParametricBand>): String = parametricJson.encodeToString(bands)

/** An unreadable value reads as no bands, never as a crash. */
fun decodeParametricBands(json: String): List<ParametricBand> = try {
    parametricJson.decodeFromString<List<ParametricBand>>(json)
} catch (_: IllegalArgumentException) {
    emptyList()
}

/**
 * RBJ cookbook biquad normalised by `a0`, one `alpha = sin(w0) / 2Q` for all shapes; in the domain so
 * the settings curve uses the very numbers the audio goes through.
 */
data class BiquadCoefficients(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
    /** The band's gain at [frequencyHz], in decibels: one point of the response curve. */
    fun magnitudeDb(frequencyHz: Double, sampleRate: Int): Double {
        val w = 2.0 * PI * frequencyHz / sampleRate
        val cosW = cos(w)
        val cos2W = cos(2 * w)
        val sinW = sin(w)
        val sin2W = sin(2 * w)
        val realNumerator = b0 + b1 * cosW + b2 * cos2W
        val imaginaryNumerator = -(b1 * sinW + b2 * sin2W)
        val realDenominator = 1.0 + a1 * cosW + a2 * cos2W
        val imaginaryDenominator = -(a1 * sinW + a2 * sin2W)
        val numerator = realNumerator * realNumerator + imaginaryNumerator * imaginaryNumerator
        val denominator = realDenominator * realDenominator + imaginaryDenominator * imaginaryDenominator
        if (denominator <= 0.0 || numerator <= 0.0) return 0.0
        return HALF_DB_PER_POWER * log10(numerator / denominator)
    }

    companion object {
        /** Amplitude is the square root of the power ratio, so 20·log₁₀ becomes 10·log₁₀ here. */
        private const val HALF_DB_PER_POWER = 10.0

        val IDENTITY = BiquadCoefficients(b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0)
    }
}

/** The band's biquad at [sampleRate], or a pass-through when it is out of range or flat. */
fun ParametricBand.coefficients(sampleRate: Int): BiquadCoefficients {
    val nyquist = sampleRate / 2.0
    if (sampleRate <= 0 || frequencyHz <= 0 || frequencyHz >= nyquist) return BiquadCoefficients.IDENTITY
    if (gainMb == 0) return BiquadCoefficients.IDENTITY

    val amplitude = TEN.pow(gainMb / MILLIBEL_PER_AMPLITUDE_DECADE)
    val w0 = 2.0 * PI * frequencyHz / sampleRate
    val cosW0 = cos(w0)
    val alpha = sin(w0) / (2.0 * q.coerceIn(ParametricBand.MIN_Q, ParametricBand.MAX_Q))

    return when (shape) {
        BandShape.PEAKING -> normalised(
            b0 = 1 + alpha * amplitude,
            b1 = -2 * cosW0,
            b2 = 1 - alpha * amplitude,
            a0 = 1 + alpha / amplitude,
            a1 = -2 * cosW0,
            a2 = 1 - alpha / amplitude,
        )

        BandShape.LOW_SHELF -> {
            val twoSqrtA = 2 * sqrt(amplitude) * alpha
            normalised(
                b0 = amplitude * ((amplitude + 1) - (amplitude - 1) * cosW0 + twoSqrtA),
                b1 = 2 * amplitude * ((amplitude - 1) - (amplitude + 1) * cosW0),
                b2 = amplitude * ((amplitude + 1) - (amplitude - 1) * cosW0 - twoSqrtA),
                a0 = (amplitude + 1) + (amplitude - 1) * cosW0 + twoSqrtA,
                a1 = -2 * ((amplitude - 1) + (amplitude + 1) * cosW0),
                a2 = (amplitude + 1) + (amplitude - 1) * cosW0 - twoSqrtA,
            )
        }

        BandShape.HIGH_SHELF -> {
            val twoSqrtA = 2 * sqrt(amplitude) * alpha
            normalised(
                b0 = amplitude * ((amplitude + 1) + (amplitude - 1) * cosW0 + twoSqrtA),
                b1 = -2 * amplitude * ((amplitude - 1) + (amplitude + 1) * cosW0),
                b2 = amplitude * ((amplitude + 1) + (amplitude - 1) * cosW0 - twoSqrtA),
                a0 = (amplitude + 1) - (amplitude - 1) * cosW0 + twoSqrtA,
                a1 = 2 * ((amplitude - 1) - (amplitude + 1) * cosW0),
                a2 = (amplitude + 1) - (amplitude - 1) * cosW0 - twoSqrtA,
            )
        }
    }
}

/**
 * The chain's gain in decibels at each of [frequencies]; the bands are in series, so they add.
 * Coefficients are built once for the whole curve.
 */
fun List<ParametricBand>.responseCurveDb(frequencies: DoubleArray, sampleRate: Int): DoubleArray =
    map { it.coefficients(sampleRate) }.curveDb(frequencies, sampleRate)

private fun List<BiquadCoefficients>.curveDb(frequencies: DoubleArray, sampleRate: Int) =
    DoubleArray(frequencies.size) { point -> sumOf { it.magnitudeDb(frequencies[point], sampleRate) } }

/**
 * The highest point of the chain's response, in decibels and never below 0: what a boost can add to
 * a peak. Sampled on a log grid plus every band's own centre, where a narrow peak would hide between points.
 */
fun List<ParametricBand>.peakGainDb(sampleRate: Int): Double {
    if (isEmpty() || sampleRate <= 0) return 0.0
    return peakGainDb(map { it.coefficients(sampleRate) }, sampleRate)
}

/** [peakGainDb] from [coefficients] already built from these bands at [sampleRate]. */
fun List<ParametricBand>.peakGainDb(coefficients: List<BiquadCoefficients>, sampleRate: Int): Double {
    if (isEmpty() || sampleRate <= 0) return 0.0
    val top = minOf(PEAK_SEARCH_TOP_HZ, (sampleRate / 2 * PEAK_SEARCH_NYQUIST_SHARE).toInt())
    val grid = logSpacedFrequencies(PEAK_SEARCH_POINTS, PEAK_SEARCH_BOTTOM_HZ, top) +
        map { it.frequencyHz.toDouble() }.filter { it < top }
    return coefficients.curveDb(grid, sampleRate).maxOrNull()?.coerceAtLeast(0.0) ?: 0.0
}

/** Frequencies spread evenly on the log axis the curve is drawn on. */
fun logSpacedFrequencies(count: Int, from: Int, to: Int): DoubleArray {
    if (count <= 1) return doubleArrayOf(from.toDouble())
    val step = ln(to.toDouble() / from) / (count - 1)
    return DoubleArray(count) { from * exp(step * it) }
}

private fun normalised(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) =
    BiquadCoefficients(b0 = b0 / a0, b1 = b1 / a0, b2 = b2 / a0, a1 = a1 / a0, a2 = a2 / a0)

private val parametricJson = Json { ignoreUnknownKeys = true }

private const val TEN = 10.0

private const val PEAK_SEARCH_POINTS = 256
private const val PEAK_SEARCH_BOTTOM_HZ = 10
private const val PEAK_SEARCH_TOP_HZ = 22_000
private const val PEAK_SEARCH_NYQUIST_SHARE = 0.98

/** 10^(dB/40) in millibels: 40 decibels per decade of amplitude, times 100 mB per dB. */
private const val MILLIBEL_PER_AMPLITUDE_DECADE = 4000.0
