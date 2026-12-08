package dev.loklifay.kitsu.domain.model

import kotlin.math.abs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The biquad behind the parametric equalizer; the settings graph and the audio use the same response.
 */
class ParametricEqTest {

    private val sampleRate = 48_000

    private fun responseAt(band: ParametricBand, frequencyHz: Double): Double =
        band.coefficients(sampleRate).magnitudeDb(frequencyHz, sampleRate)

    @Test
    fun `a peaking band reaches its own gain at its centre frequency`() {
        val band = ParametricBand(frequencyHz = 1_000, gainMb = 600, q = 1f)

        assertEquals(6.0, responseAt(band, 1_000.0), 0.05)
    }

    @Test
    fun `a peaking band leaves the rest of the spectrum alone`() {
        val band = ParametricBand(frequencyHz = 1_000, gainMb = 600, q = 4f)

        assertTrue(abs(responseAt(band, 100.0)) < 0.5)
        assertTrue(abs(responseAt(band, 10_000.0)) < 0.5)
    }

    @Test
    fun `a cut is the mirror of a boost`() {
        val boost = ParametricBand(frequencyHz = 2_000, gainMb = 900, q = 2f)
        val cut = boost.copy(gainMb = -900)

        assertEquals(-responseAt(boost, 2_000.0), responseAt(cut, 2_000.0), 0.05)
    }

    /** A narrow band acts over fewer octaves. */
    @Test
    fun `a higher Q narrows the band`() {
        val wide = ParametricBand(frequencyHz = 1_000, gainMb = 1_200, q = 0.5f)
        val narrow = wide.copy(q = 8f)

        assertTrue(responseAt(wide, 500.0) > responseAt(narrow, 500.0))
        assertEquals(responseAt(wide, 1_000.0), responseAt(narrow, 1_000.0), 0.05)
    }

    @Test
    fun `a low shelf lifts everything below it and nothing above`() {
        val band = ParametricBand(frequencyHz = 200, gainMb = 800, shape = BandShape.LOW_SHELF)

        assertEquals(8.0, responseAt(band, 20.0), 0.3)
        assertTrue(abs(responseAt(band, 10_000.0)) < 0.2)
    }

    @Test
    fun `a high shelf lifts everything above it and nothing below`() {
        val band = ParametricBand(frequencyHz = 6_000, gainMb = 800, shape = BandShape.HIGH_SHELF)

        assertEquals(8.0, responseAt(band, 20_000.0), 0.3)
        assertTrue(abs(responseAt(band, 50.0)) < 0.2)
    }

    @Test
    fun `a flat band is a pass-through`() {
        val band = ParametricBand(frequencyHz = 1_000, gainMb = 0)

        assertEquals(BiquadCoefficients.IDENTITY, band.coefficients(sampleRate))
    }

    /** Above Nyquist the cookbook's formulas break down, so the band steps aside instead. */
    @Test
    fun `a band above half the sample rate does nothing`() {
        val band = ParametricBand(frequencyHz = 20_000, gainMb = 1_000)

        assertEquals(BiquadCoefficients.IDENTITY, band.coefficients(8_000))
    }

    @Test
    fun `bands in series add up in decibels`() {
        val bands = listOf(
            ParametricBand(frequencyHz = 1_000, gainMb = 300, q = 1f),
            ParametricBand(frequencyHz = 1_000, gainMb = 300, q = 1f),
        )

        assertEquals(6.0, bands.responseCurveDb(doubleArrayOf(1_000.0), sampleRate).first(), 0.1)
    }

    @Test
    fun `the peak found from ready coefficients is the peak found from the bands`() {
        val bands = listOf(
            ParametricBand(frequencyHz = 100, gainMb = 1_000, q = 0.7f, shape = BandShape.LOW_SHELF),
            ParametricBand(frequencyHz = 3_150, gainMb = 450, q = 8f),
            ParametricBand(frequencyHz = 23_000, gainMb = 900, q = 1f),
        )

        for (rate in listOf(44_100, sampleRate, 96_000)) {
            val coefficients = bands.map { it.coefficients(rate) }
            assertEquals(bands.peakGainDb(rate), bands.peakGainDb(coefficients, rate))
        }
    }

    @Test
    fun `the curve axis runs from end to end on a log scale`() {
        val frequencies = logSpacedFrequencies(count = 3, from = 20, to = 20_000)

        assertEquals(20.0, frequencies.first(), 0.01)
        assertEquals(632.45, frequencies[1], 0.01)
        assertEquals(20_000.0, frequencies.last(), 0.01)
    }

    @Test
    fun `bands survive a round trip through the profile column`() {
        val bands = listOf(
            ParametricBand(frequencyHz = 80, gainMb = -450, q = 0.7f, shape = BandShape.LOW_SHELF),
            ParametricBand(frequencyHz = 3_150, gainMb = 250, q = 2.5f),
        )

        assertEquals(bands, decodeParametricBands(encodeParametricBands(bands)))
    }

    /** A profile edited by hand, or written by a newer version, must not take playback down. */
    @Test
    fun `an unreadable column reads as no bands`() {
        assertEquals(emptyList<ParametricBand>(), decodeParametricBands("not json"))
        assertEquals(emptyList<ParametricBand>(), decodeParametricBands(""))
    }
}
