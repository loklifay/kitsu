package dev.loklifay.kitsu.domain.service.loudness

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * BS.1770's 4× oversampling for a true peak, as polyphase phases of a windowed sinc over [TAPS] samples, each
 * interpolating the gap after window sample [LATENCY] − 1.
 * Shared by the playback limiter and the library measurement.
 */
internal object TruePeakFilter {

    const val TAPS = 12
    const val LATENCY = TAPS / 2
    const val OVERSAMPLING = 4

    /** The phase at the middle of a gap, all that 2× oversampling needs. */
    const val HALFWAY = 1

    /** Kaiser β of the window: sidelobes near −45 dB, plenty for a reader that only has to find a peak. */
    private const val KAISER_BETA = 5.0
    private const val SERIES_PRECISION = 1e-12

    /** Per gap position q/4, the weight of each sample in the window, oldest first; each phase sums to one. */
    val phases: Array<DoubleArray> = Array(OVERSAMPLING - 1) { index ->
        val offset = (index + 1).toDouble() / OVERSAMPLING
        val weights = DoubleArray(TAPS) { tap ->
            val distance = LATENCY - 1 + offset - tap
            sinc(distance) * kaiser(distance / LATENCY)
        }
        val sum = weights.sum()
        DoubleArray(TAPS) { weights[it] / sum }
    }

    /** The most any phase can make of a window whose samples all stay within ±1. */
    val maxGain: Double = phases.maxOf { phase -> phase.sumOf(::abs) }

    fun interpolate(phase: DoubleArray, window: DoubleArray, oldest: Int): Double {
        var sum = 0.0
        for (tap in 0 until TAPS) sum += phase[tap] * window[oldest + tap]
        return sum
    }

    private fun sinc(x: Double): Double = if (x == 0.0) 1.0 else sin(PI * x) / (PI * x)

    private fun kaiser(x: Double): Double = besselI0(KAISER_BETA * sqrt(1.0 - x * x)) / besselI0(KAISER_BETA)

    private fun besselI0(x: Double): Double {
        var sum = 1.0
        var term = 1.0
        var k = 1
        while (term > sum * SERIES_PRECISION) {
            val half = x / (2.0 * k)
            term *= half * half
            sum += term
            k++
        }
        return sum
    }
}
