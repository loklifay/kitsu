package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The file a setting is shared through. It is read on someone else's phone, so anything that is not
 * a curve this build understands has to come back as null rather than as a half-applied profile.
 */
class EqCurveTest {

    private val curve = EqCurve(
        name = "Мои наушники",
        eqMode = "parametric",
        bandLevels = listOf(300, 200, 0, 0, 0, 0, 0, 0, -100, -200),
        parametricBands = listOf(
            ParametricBand(frequencyHz = 80, gainMb = 300, q = 0.7f, shape = BandShape.LOW_SHELF),
        ),
        mono = true,
        balance = -25,
        outputGain = 80,
        crossfeed = CrossfeedPreset.JAN_MEIER.key,
    )

    @Test
    fun `a curve survives the round trip`() {
        assertEquals(curve, decodeEqCurve(encodeEqCurve(curve)))
    }

    @Test
    fun `text that is not a curve reads as nothing`() {
        assertNull(decodeEqCurve("not json"))
        assertNull(decodeEqCurve(""))
        assertNull(decodeEqCurve("{}"))
    }

    /** A file from a later version is not half-applied: what it means is not known here. */
    @Test
    fun `a newer format is refused`() {
        assertNull(decodeEqCurve(encodeEqCurve(curve.copy(version = EqCurve.FORMAT_VERSION + 1))))
    }

    /** Crossfeed came later than the format's version 1, so a file without it must still load. */
    @Test
    fun `a file from before crossfeed loads with crossfeed off`() {
        val text = encodeEqCurve(curve).lines().filterNot { "crossfeed" in it }.joinToString("\n")

        assertEquals(CrossfeedPreset.OFF.key, decodeEqCurve(text)?.crossfeed)
    }

    /** Every field has a default, so without a required version an unrelated JSON would decode. */
    @Test
    fun `json that is not ours is refused even when it parses`() {
        assertNull(decodeEqCurve("""{"name":"something else","mono":true}"""))
    }

    /** A curve carries how it sounds, never which headphones or phone it was taken from. */
    @Test
    fun `nothing about the device is written down`() {
        val text = encodeEqCurve(curve)

        assertEquals(false, text.contains("deviceAddress"))
        assertEquals(false, text.contains("playbackSpeed"))
        assertEquals(false, text.contains("bluetoothDelay"))
    }
}
