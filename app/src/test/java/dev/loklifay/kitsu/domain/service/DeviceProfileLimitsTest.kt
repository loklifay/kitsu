package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.ParametricBand
import dev.loklifay.kitsu.domain.model.decodeBandLevels
import dev.loklifay.kitsu.domain.model.decodeParametricBands
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A profile from a file or an old row reaches the player and the DSP, so every number is held in range. */
class DeviceProfileLimitsTest {

    private val profile = DeviceProfileEntity(name = "Kit", deviceAddress = "AA:BB")

    @Test
    fun `a profile already in range is left as it is`() {
        val tuned = profile.copy(
            eqMode = AudioEffectsService.EQ_MODE_PARAMETRIC,
            parametricBands = """[{"frequencyHz":80,"gainMb":-450,"q":0.7,"shape":"LOW_SHELF"}]""",
            balance = -40,
            outputGain = 70,
            playbackSpeed = 125,
            bluetoothDelayMs = -150,
        )

        assertEquals(tuned, tuned.normalized())
    }

    @Test
    fun `numbers outside their range are brought to the nearest end`() {
        val normalized = profile.copy(
            playbackSpeed = 0,
            bluetoothDelayMs = 60_000,
            bassBoost = -1,
            virtualizer = 5_000,
            balance = 300,
            outputGain = 400,
        ).normalized()

        assertEquals(DeviceProfileLimits.MIN_SPEED_PERCENT, normalized.playbackSpeed)
        assertEquals(DeviceProfileLimits.MAX_DELAY_MS, normalized.bluetoothDelayMs)
        assertEquals(0, normalized.bassBoost)
        assertEquals(DeviceProfileLimits.MAX_STRENGTH, normalized.virtualizer)
        assertEquals(AudioDspConfig.MAX_BALANCE, normalized.balance)
        assertEquals(AudioDspConfig.MAX_GAIN_PERCENT, normalized.outputGain)
    }

    @Test
    fun `unknown keys fall back to their defaults`() {
        val normalized = profile.copy(
            eqMode = "spline",
            dynamicsPreset = "stadium",
            crossfeed = "wide",
            outputMode = "turbo",
            replayGainMode = "loud",
            processingOutput = "64bit",
        ).normalized()

        assertEquals(AudioEffectsService.EQ_MODE_GRAPHIC, normalized.eqMode)
        assertEquals(DynamicsProcessingManager.PRESETS.first().name, normalized.dynamicsPreset)
        assertEquals("off", normalized.crossfeed)
        assertEquals("processing", normalized.outputMode)
        assertEquals("", normalized.replayGainMode)
        assertEquals("", normalized.processingOutput)
    }

    @Test
    fun `curves are clamped band by band and the graphic one is ten bands long`() {
        val normalized = profile.copy(
            customBandLevels = "[9000,-9000,300]",
            parametricBands = """[{"frequencyHz":5,"gainMb":4000,"q":50.0}]""",
        ).normalized()

        assertEquals(listOf(1500, -1500, 300, 0, 0, 0, 0, 0, 0, 0), decodeBandLevels(normalized.customBandLevels))
        assertEquals(
            listOf(ParametricBand(frequencyHz = 20, gainMb = 1500, q = 10f)),
            decodeParametricBands(normalized.parametricBands),
        )
    }
}
