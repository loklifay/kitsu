package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * AutoEQ's `ParametricEQ.txt`, read into the parametric equalizer. A file that asks for something
 * the equalizer cannot do is refused whole: a correction applied in part is a different curve.
 */
class AutoEqParametricTest {

    private val autoEq = """
        Preamp: -6.2 dB
        Filter 1: ON LSC Fc 105 Hz Gain 5.8 dB Q 0.70
        Filter 2: ON PK Fc 3120 Hz Gain -2.4 dB Q 1.95
        Filter 3: ON HSC Fc 10000 Hz Gain -1.3 dB Q 0.70
    """.trimIndent()

    @Test
    fun `every filter becomes a band of the same shape, frequency, gain and Q`() {
        assertEquals(
            listOf(
                ParametricBand(frequencyHz = 105, gainMb = 580, q = 0.7f, shape = BandShape.LOW_SHELF),
                ParametricBand(frequencyHz = 3120, gainMb = -240, q = 1.95f, shape = BandShape.PEAKING),
                ParametricBand(frequencyHz = 10_000, gainMb = -130, q = 0.7f, shape = BandShape.HIGH_SHELF),
            ),
            parseAutoEqParametric(autoEq),
        )
    }

    /** REW pads its columns and opens with a header that also starts with "Filter". */
    @Test
    fun `padded columns, a header line and a switched-off filter are read past`() {
        val text = """
            Filter Settings file
            Filter  1: ON  PK       Fc   63.0 Hz  Gain  -3.0 dB  Q  2.00
            Filter  2: OFF None
        """.trimIndent()

        assertEquals(
            listOf(ParametricBand(frequencyHz = 63, gainMb = -300, q = 2f)),
            parseAutoEqParametric(text),
        )
    }

    @Test
    fun `a filter the equalizer has no shape for refuses the whole file`() {
        assertNull(parseAutoEqParametric("$autoEq\nFilter 4: ON LP Fc 18000 Hz"))
    }

    @Test
    fun `a filter without a Q refuses the whole file`() {
        assertNull(parseAutoEqParametric("Filter 1: ON LSC Fc 105 Hz Gain 5.8 dB"))
    }

    @Test
    fun `text with no filters is not a correction`() {
        assertNull(parseAutoEqParametric("Preamp: -6.2 dB"))
        assertNull(parseAutoEqParametric("""{"version":1}"""))
    }

    @Test
    fun `values past the equalizer's range are held at its edge`() {
        assertEquals(
            listOf(
                ParametricBand(
                    frequencyHz = ParametricBand.MIN_FREQUENCY_HZ,
                    gainMb = ParametricBand.MAX_GAIN_MB,
                    q = ParametricBand.MAX_Q,
                ),
            ),
            parseAutoEqParametric("Filter 1: ON PK Fc 10 Hz Gain 20 dB Q 15"),
        )
    }
}
