package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.entity.EqPresetEntity
import dev.loklifay.kitsu.domain.model.ParametricBand
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * An AutoEQ correction is kept as a preset like any other, so it needs both curves and a name that
 * neither hides a built-in preset nor writes over a curve the user saved by hand.
 */
class AutoEqPresetTest {

    private fun saved(name: String, source: String) =
        EqPresetEntity(name = name, bandLevels = "[]", parametricBands = "[]", source = source)

    @Test
    fun `a band lands on the fader at its own frequency and leaves the far ones alone`() {
        val levels = EqualizerManager.graphicLevelsOf(listOf(ParametricBand(frequencyHz = 1_000, gainMb = 600, q = 4f)))

        assertEquals(600, levels[EqualizerManager.TARGET_FREQUENCIES.indexOf(1_000)])
        assertEquals(0, levels[EqualizerManager.TARGET_FREQUENCIES.indexOf(31)])
    }

    @Test
    fun `stacked boosts are held at the fader's range`() {
        val band = ParametricBand(frequencyHz = 1_000, gainMb = ParametricBand.MAX_GAIN_MB, q = 4f)

        val levels = EqualizerManager.graphicLevelsOf(listOf(band, band))

        assertEquals(ParametricBand.MAX_GAIN_MB, levels.max())
    }

    @Test
    fun `a correction is named after its model`() {
        assertEquals("HD 600", EqualizerManager.autoEqPresetName("HD 600", emptyList()))
    }

    /** Importing the same model again brings a newer correction, which takes the old one's place. */
    @Test
    fun `an earlier correction of the same model is replaced under its own name`() {
        val presets = listOf(saved("HD 600", EqPresetEntity.SOURCE_AUTOEQ))

        assertEquals("HD 600", EqualizerManager.autoEqPresetName("HD 600", presets))
    }

    @Test
    fun `a name owned by a hand-saved or built-in preset gets a suffix`() {
        val presets = listOf(saved("HD 600", EqPresetEntity.SOURCE_USER))

        assertEquals("HD 600 (AutoEQ)", EqualizerManager.autoEqPresetName("HD 600", presets))
        assertEquals("Rock (AutoEQ)", EqualizerManager.autoEqPresetName("Rock", emptyList()))
    }

    @Test
    fun `a suffixed name a hand-saved preset owns is numbered past`() {
        val presets = listOf(
            saved("HD 600", EqPresetEntity.SOURCE_USER),
            saved("HD 600 (AutoEQ)", EqPresetEntity.SOURCE_USER),
        )

        assertEquals("HD 600 (AutoEQ) 2", EqualizerManager.autoEqPresetName("HD 600", presets))
    }

    @Test
    fun `a re-import lands on the numbered correction it made before`() {
        val presets = listOf(
            saved("HD 600", EqPresetEntity.SOURCE_USER),
            saved("HD 600 (AutoEQ)", EqPresetEntity.SOURCE_USER),
            saved("HD 600 (AutoEQ) 2", EqPresetEntity.SOURCE_AUTOEQ),
        )

        assertEquals("HD 600 (AutoEQ) 2", EqualizerManager.autoEqPresetName("HD 600", presets))
    }

    @Test
    fun `a file with no name of its own is still kept`() {
        assertEquals("AutoEQ", EqualizerManager.autoEqPresetName(" ", emptyList()))
    }
}
