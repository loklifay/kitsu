package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.EqCurve
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.decodeEqCurve
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A well-formed curve file can still hold a band count the ten sliders index past, or numbers no
 * filter takes; what lands on a profile has to be playable and editable band by band.
 */
class EqCurvePlayableTest {

    @Test
    fun `a curve with no levels gets ten flat ones`() {
        val curve = requireNotNull(decodeEqCurve("""{"version":1}""")).playable()

        assertEquals(List(EqualizerManager.BAND_COUNT) { 0 }, curve.bandLevels)
    }

    @Test
    fun `too many levels are cut to ten, each inside the range`() {
        val curve = EqCurve(bandLevels = List(14) { 9_000 }).playable()

        assertEquals(List(EqualizerManager.BAND_COUNT) { ParametricBand.MAX_GAIN_MB }, curve.bandLevels)
    }

    @Test
    fun `parametric bands alone give the graphic curve they approximate`() {
        val bands = listOf(ParametricBand(frequencyHz = 1_000, gainMb = 600))
        val curve = EqCurve(eqMode = "parametric", parametricBands = bands).playable()

        assertEquals(EqualizerManager.graphicLevelsOf(bands), curve.bandLevels)
        assertEquals("parametric", curve.eqMode)
    }

    @Test
    fun `an unknown mode and bands out of range are brought back`() {
        val curve = EqCurve(
            eqMode = "surround",
            parametricBands = listOf(ParametricBand(frequencyHz = 5, gainMb = -9_000, q = 99f)),
        ).playable()

        assertEquals("graphic", curve.eqMode)
        assertEquals(
            ParametricBand(ParametricBand.MIN_FREQUENCY_HZ, ParametricBand.MIN_GAIN_MB, ParametricBand.MAX_Q),
            curve.parametricBands.single(),
        )
    }
}
