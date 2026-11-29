package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.data.local.entity.EqPresetEntity
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.encodeParametricBands
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The line above the parametric curve says it came from AutoEQ. It is worked out from the profile
 * and the stored preset rather than stored itself, so it cannot outlive the curve it describes.
 */
class AutoEqCorrectionTest {

    private val bands = encodeParametricBands(listOf(ParametricBand(frequencyHz = 105, gainMb = 580, q = 0.7f)))
    private val correction = EqPresetEntity(
        name = "HD 600",
        bandLevels = "[]",
        parametricBands = bands,
        source = EqPresetEntity.SOURCE_AUTOEQ,
    )

    private fun profile(
        preset: String = "HD 600",
        parametricBands: String = bands,
        eqMode: String = AudioEffectsService.EQ_MODE_PARAMETRIC,
    ) = DeviceProfileEntity(
        name = "",
        deviceAddress = AudioEffectsService.WIRED_ADDRESS,
        eqMode = eqMode,
        eqPreset = preset,
        parametricBands = parametricBands,
    )

    @Test
    fun `a profile on an untouched correction names its model`() {
        assertEquals(AutoEqCorrection("HD 600", modified = false), autoEqCorrectionOf(profile(), listOf(correction)))
    }

    @Test
    fun `a moved band marks the correction as modified`() {
        val moved = encodeParametricBands(listOf(ParametricBand(frequencyHz = 105, gainMb = 300, q = 0.7f)))

        assertEquals(
            AutoEqCorrection("HD 600", modified = true),
            autoEqCorrectionOf(profile(parametricBands = moved), listOf(correction)),
        )
    }

    @Test
    fun `a hand-saved preset is not a correction`() {
        assertNull(autoEqCorrectionOf(profile(), listOf(correction.copy(source = EqPresetEntity.SOURCE_USER))))
    }

    /** The line sits above the parametric curve, which the graphic mode does not show. */
    @Test
    fun `the graphic mode shows no correction`() {
        assertNull(
            autoEqCorrectionOf(profile(eqMode = AudioEffectsService.EQ_MODE_GRAPHIC), listOf(correction)),
        )
    }

    @Test
    fun `another preset shows no correction`() {
        assertNull(autoEqCorrectionOf(profile(preset = "Rock"), listOf(correction)))
    }
}
