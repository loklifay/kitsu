package dev.loklifay.kitsu.service.playback.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hann-windowed FFT folded into [BAND_COUNT] log-spaced bands, tilted by [TILT_DB_PER_OCTAVE] because a flat
 * meter would show only bass. Allocation-free: it runs on the audio thread.
 */
internal class SpectrumAnalyzer(sampleRate: Int) {

    private val hann = FloatArray(WINDOW) { (0.5 - 0.5 * cos(2 * PI * it / (WINDOW - 1))).toFloat() }
    private val cosTable = FloatArray(WINDOW / 2) { cos(2 * PI * it / WINDOW).toFloat() }
    private val sinTable = FloatArray(WINDOW / 2) { sin(2 * PI * it / WINDOW).toFloat() }
    private val reversed = IntArray(WINDOW) { Integer.reverse(it) ushr (Int.SIZE_BITS - WINDOW_BITS) }
    private val real = FloatArray(WINDOW)
    private val imaginary = FloatArray(WINDOW)

    /** The first bin of each band; a band always owns at least one bin, however narrow it is in Hz. */
    private val bandStart = IntArray(BAND_COUNT + 1)
    private val bandTilt = FloatArray(BAND_COUNT)
    private val bassEndBin: Int

    init {
        val binHz = sampleRate.toFloat() / WINDOW
        val nyquistBin = WINDOW / 2
        for (band in 0..BAND_COUNT) {
            val bin = (bandEdgeHz(band) / binHz).toInt().coerceIn(1, nyquistBin)
            bandStart[band] = if (band == 0) bin else maxOf(bin, bandStart[band - 1] + 1).coerceAtMost(nyquistBin)
        }
        for (band in 0 until BAND_COUNT) {
            val centreHz = sqrt(bandEdgeHz(band) * bandEdgeHz(band + 1))
            bandTilt[band] = TILT_DB_PER_OCTAVE * log2(centreHz / TILT_PIVOT_HZ).toFloat()
        }
        bassEndBin = (BASS_MAX_HZ / binHz).toInt().coerceIn(1, nyquistBin)
    }

    /** Fills [bands] and [waveform] from the [WINDOW] samples of [ring] ending before [end]; returns the bass level. */
    fun analyze(ring: FloatArray, end: Int, bands: FloatArray, waveform: FloatArray): Float {
        val start = end - WINDOW
        for (i in 0 until WINDOW) {
            val sample = ring[Math.floorMod(start + i, WINDOW)]
            real[reversed[i]] = sample * hann[i]
            imaginary[reversed[i]] = 0f
            if (i % WAVEFORM_STEP == 0) waveform[i / WAVEFORM_STEP] = sample
        }
        transform()
        for (band in 0 until BAND_COUNT) {
            var peak = 0f
            for (bin in bandStart[band] until maxOf(bandStart[band + 1], bandStart[band] + 1)) {
                peak = maxOf(peak, magnitude(bin))
            }
            val db = AMPLITUDE_DB * log10(peak.toDouble() + SILENCE).toFloat() + bandTilt[band]
            bands[band] = ((db - FLOOR_DB) / -FLOOR_DB).coerceIn(0f, 1f)
        }
        var bass = 0f
        for (bin in 1..bassEndBin) bass = maxOf(bass, magnitude(bin))
        return (bass * BASS_GAIN).coerceIn(0f, 1f)
    }

    /** A full-scale sine reads 1 at its bin: the FFT's N/2 halved again by the Hann window's gain. */
    private fun magnitude(bin: Int): Float = hypot(real[bin], imaginary[bin]) * MAGNITUDE_SCALE

    /** In-place iterative radix-2 on the bit-reversed input. */
    private fun transform() {
        var size = 2
        while (size <= WINDOW) {
            val half = size / 2
            val step = WINDOW / size
            for (start in 0 until WINDOW step size) {
                for (k in 0 until half) {
                    val wr = cosTable[k * step]
                    val wi = -sinTable[k * step]
                    val odd = start + k + half
                    val even = start + k
                    val tr = wr * real[odd] - wi * imaginary[odd]
                    val ti = wr * imaginary[odd] + wi * real[odd]
                    real[odd] = real[even] - tr
                    imaginary[odd] = imaginary[even] - ti
                    real[even] += tr
                    imaginary[even] += ti
                }
            }
            size *= 2
        }
    }

    companion object {
        const val BAND_COUNT = 32
        const val WINDOW = 2048
        const val WAVEFORM_SIZE = 256

        private const val WINDOW_BITS = 11
        private const val WAVEFORM_STEP = WINDOW / WAVEFORM_SIZE
        private const val MIN_HZ = 40.0
        private const val MAX_HZ = 16_000.0
        private const val TILT_PIVOT_HZ = 1_000.0
        private const val TILT_DB_PER_OCTAVE = 3f
        private const val BASS_MAX_HZ = 150f
        private const val BASS_GAIN = 2f
        private const val FLOOR_DB = -70f
        private const val AMPLITUDE_DB = 20f
        private const val SILENCE = 1e-9
        private const val MAGNITUDE_SCALE = 4f / WINDOW

        fun bandEdgeHz(band: Int): Double = MIN_HZ * (MAX_HZ / MIN_HZ).pow(band.toDouble() / BAND_COUNT)

        const val ANALYSES_PER_SECOND = 30
    }
}
