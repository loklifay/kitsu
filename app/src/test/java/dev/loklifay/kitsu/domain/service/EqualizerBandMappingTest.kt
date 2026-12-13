package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.EqualizerPreset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Presets are authored for ten bands but engines often expose five; a wrong mapping is silently wrong sound. */
class EqualizerBandMappingTest {

    private val bassBoost = EqualizerManager.getPreset("Bass Boost")

    private fun profile(preset: String, levels: String) = DeviceProfileEntity(
        name = "",
        deviceAddress = AudioEffectsService.WIRED_ADDRESS,
        eqPreset = preset,
        customBandLevels = levels,
    )

    @Test
    fun `a built-in preset's name decides the curve over the stored levels`() {
        val levels = EqualizerManager.effectiveBandLevels(profile("Bass Boost", "[100,100,100]"))

        assertEquals(bassBoost.bandLevels, levels)
    }

    @Test
    fun `a curve of the user's own is read from the profile and held to ten bands`() {
        val levels = EqualizerManager.effectiveBandLevels(profile(AudioEffectsService.CUSTOM_PRESET, "[300,-200]"))

        assertEquals(listOf(300, -200, 0, 0, 0, 0, 0, 0, 0, 0), levels)
    }

    @Test
    fun `an unreadable curve plays flat`() {
        assertEquals(List(10) { 0 }, EqualizerManager.effectiveBandLevels(profile("Mine", "{not json")))
    }

    @Test
    fun `a ten-band device gets the preset untouched`() {
        assertEquals(bassBoost.bandLevels, EqualizerManager.mapPresetToDeviceBands(bassBoost, 10))
    }

    @Test
    fun `the mapping returns exactly as many levels as the device has bands`() {
        for (bandCount in 1..15) {
            assertEquals(bandCount, EqualizerManager.mapPresetToDeviceBands(bassBoost, bandCount).size)
        }
    }

    @Test
    fun `the ends of the curve are preserved when bands are dropped`() {
        val mapped = EqualizerManager.mapPresetToDeviceBands(bassBoost, 5)

        assertEquals(bassBoost.bandLevels.first(), mapped.first())
        assertEquals(bassBoost.bandLevels.last(), mapped.last())
    }

    @Test
    fun `a descending curve stays descending on a five-band device`() {
        val mapped = EqualizerManager.mapPresetToDeviceBands(bassBoost, 5)

        assertTrue(mapped.zipWithNext().all { (low, high) -> low >= high }) { "not monotonic: $mapped" }
    }

    @Test
    fun `interpolating up keeps every level inside the preset's own range`() {
        val preset = EqualizerManager.getPreset("Rock")
        val mapped = EqualizerManager.mapPresetToDeviceBands(preset, 13)

        val min = preset.bandLevels.min()
        val max = preset.bandLevels.max()
        assertTrue(mapped.all { it in min..max }) { "out of range: $mapped" }
    }

    @Test
    fun `a single-band device does not blow up on the division`() {
        val mapped = EqualizerManager.mapPresetToDeviceBands(bassBoost, 1)

        assertEquals(1, mapped.size)
    }

    @Test
    fun `a flat curve maps flat whatever the band count`() {
        val flat = EqualizerPreset(name = "Flat", bandLevels = List(EqualizerManager.BAND_COUNT) { 0 })

        assertEquals(List(7) { 0 }, EqualizerManager.mapPresetToDeviceBands(flat, 7))
    }
}
