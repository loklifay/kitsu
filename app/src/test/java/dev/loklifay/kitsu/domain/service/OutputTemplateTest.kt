package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.BandShape
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import dev.loklifay.kitsu.domain.model.decodeBandLevels
import dev.loklifay.kitsu.domain.model.decodeParametricBands
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A template switches the profile on and writes what it is about, and nothing that belongs to the output. */
class OutputTemplateTest {

    private val profile = DeviceProfileEntity(
        name = "Kit",
        deviceAddress = "AA:BB",
        isActive = false,
        balance = -20,
        playbackSpeed = 110,
        bluetoothDelayMs = 150,
        bassBoost = 400,
    )

    @Test
    fun `the car lifts the bass, levels by album context and does not crossfade`() {
        val car = profile.withTemplate(OutputTemplate.CAR)

        assertTrue(car.isActive)
        assertEquals(OutputMode.PROCESSING.key, car.outputMode)
        assertEquals(ReplayGainMode.AUTO.key, car.replayGainMode)
        assertFalse(car.allowsCrossfade)
        assertEquals(AudioEffectsService.EQ_MODE_PARAMETRIC, car.eqMode)
        assertEquals(
            listOf(ParametricBand(100, 200, 0.7f, BandShape.LOW_SHELF)),
            decodeParametricBands(car.parametricBands),
        )
    }

    @Test
    fun `the curve is written in both shapes, and the platform bass does not stack on it`() {
        val car = profile.withTemplate(OutputTemplate.CAR)

        val graphic = checkNotNull(decodeBandLevels(car.customBandLevels))
        assertTrue(graphic.first() > 0)
        assertEquals(AudioEffectsService.CUSTOM_PRESET, car.eqPreset)
        assertEquals(0, car.bassBoost)
    }

    @Test
    fun `the phone speaker takes the bass out and compresses`() {
        val speaker = profile.withTemplate(OutputTemplate.PHONE_SPEAKER)

        val shelf = decodeParametricBands(speaker.parametricBands).single()
        assertEquals(BandShape.LOW_SHELF, shelf.shape)
        assertTrue(shelf.gainMb < 0)
        assertTrue(speaker.dynamicsEnabled)
        assertTrue(DynamicsProcessingManager.PRESETS.any { it.name == speaker.dynamicsPreset })
    }

    @Test
    fun `the DAC is pure and keeps its curve for when processing comes back`() {
        val dac = profile.withTemplate(OutputTemplate.USB_DAC)

        assertEquals(OutputMode.PURE.key, dac.outputMode)
        assertEquals(profile.parametricBands, dac.parametricBands)
        assertEquals(profile.bassBoost, dac.bassBoost)
    }

    @Test
    fun `what belongs to the output itself survives every template`() {
        OutputTemplate.entries.forEach { template ->
            val applied = profile.withTemplate(template)

            assertEquals(profile.name, applied.name)
            assertEquals(profile.balance, applied.balance)
            assertEquals(profile.playbackSpeed, applied.playbackSpeed)
            assertEquals(profile.bluetoothDelayMs, applied.bluetoothDelayMs)
        }
    }
}
