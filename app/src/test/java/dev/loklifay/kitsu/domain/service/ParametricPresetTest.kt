package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.domain.model.BandShape
import dev.loklifay.kitsu.domain.model.responseCurveDb
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * One preset name has to mean one sound in both equalizer modes, or switching the mode would
 * quietly change the music. The conversion is what has to hold that up.
 */
class ParametricPresetTest {

    private val sampleRate = 48_000

    @Test
    fun `every preset converts to one band per fader`() {
        for (preset in EqualizerManager.PRESETS) {
            val bands = EqualizerManager.parametricBandsOf(preset.bandLevels)
            assertEquals(EqualizerManager.BAND_COUNT, bands.size, preset.name)
            assertEquals(preset.bandLevels, bands.map { it.gainMb }, preset.name)
            assertEquals(EqualizerManager.TARGET_FREQUENCIES.toList(), bands.map { it.frequencyHz }, preset.name)
        }
    }

    /** A fader is a peaking band; a shelf would reach only half its gain at its own frequency. */
    @Test
    fun `every converted band is peaking`() {
        val bands = EqualizerManager.parametricBandsOf(EqualizerManager.getPreset("Rock").bandLevels)

        assertTrue(bands.all { it.shape == BandShape.PEAKING })
    }

    @Test
    fun `a flat preset converts to a curve that does nothing`() {
        val bands = EqualizerManager.parametricBandsOf(EqualizerManager.getPreset("Flat").bandLevels)
        val curve = bands.responseCurveDb(doubleArrayOf(50.0, 1_000.0, 12_000.0), sampleRate)

        assertTrue(curve.all { it == 0.0 })
    }

    /** A band on its own has to land exactly on its fader, or the conversion is not the same curve. */
    @Test
    fun `each band alone reaches its fader's gain at its own frequency`() {
        val bands = EqualizerManager.parametricBandsOf(EqualizerManager.getPreset("Bass Boost").bandLevels)

        for ((index, band) in bands.withIndex()) {
            val expected = band.gainMb / MILLIBEL_PER_DB
            val actual = listOf(band).responseCurveDb(doubleArrayOf(band.frequencyHz.toDouble()), sampleRate)
            assertEquals(expected, actual.single(), EXACT_TOLERANCE_DB, "band $index")
        }
    }

    /** Octave bands overlap and sum past any fader, as in a graphic equalizer; only the shape and cuts must hold. */
    @Test
    fun `the converted curve keeps the shape of its preset`() {
        val bassBoost = EqualizerManager.parametricBandsOf(EqualizerManager.getPreset("Bass Boost").bandLevels)
            .responseCurveDb(doubleArrayOf(31.0, 8_000.0), sampleRate)
        assertTrue(bassBoost[0] > bassBoost[1], "the bass end has to sit above the treble end")

        // Vocal cuts the bottom and lifts the middle.
        val vocal = EqualizerManager.parametricBandsOf(EqualizerManager.getPreset("Vocal").bandLevels)
            .responseCurveDb(doubleArrayOf(62.0, 1_000.0), sampleRate)
        assertTrue(vocal[0] < 0, "a cut has to stay a cut, got ${vocal[0]}")
        assertTrue(vocal[1] > 0, "a lift has to stay a lift, got ${vocal[1]}")
    }

    private companion object {
        const val MILLIBEL_PER_DB = 100.0
        const val EXACT_TOLERANCE_DB = 0.05
    }
}
