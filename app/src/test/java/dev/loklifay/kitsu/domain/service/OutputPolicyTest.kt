package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.OutputPolicy
import dev.loklifay.kitsu.domain.model.ProcessingOutput
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import dev.loklifay.kitsu.domain.model.ReplayGainSettings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** An output's own mode, ReplayGain, processing output and crossfade count only while its profile is switched on. */
class OutputPolicyTest {

    private val profile = DeviceProfileEntity(
        name = "DAC",
        deviceAddress = AudioEffectsService.USB_ADDRESS,
        outputMode = OutputMode.PURE.key,
        replayGainMode = ReplayGainMode.ALBUM.key,
        allowsCrossfade = false,
        processingOutput = ProcessingOutput.DITHERED_16.key,
    )

    @Test
    fun `an output without a profile takes the settings' mode`() {
        assertEquals(OutputPolicy(mode = OutputMode.BATTERY), outputPolicyOf(null, OutputMode.BATTERY))
    }

    @Test
    fun `a switched-off profile stands for nothing`() {
        val policy = outputPolicyOf(profile.copy(isActive = false), OutputMode.PROCESSING)

        assertEquals(OutputPolicy(), policy)
    }

    @Test
    fun `a switched-on profile brings all of its own`() {
        val policy = outputPolicyOf(profile, OutputMode.PROCESSING)

        assertEquals(
            OutputPolicy(OutputMode.PURE, ReplayGainMode.ALBUM, allowsCrossfade = false, ProcessingOutput.DITHERED_16),
            policy,
        )
    }

    @Test
    fun `a blank or unknown ReplayGain key follows the settings`() {
        assertNull(outputPolicyOf(profile.copy(replayGainMode = ""), OutputMode.PROCESSING).replayGainMode)
        assertNull(outputPolicyOf(profile.copy(replayGainMode = "loud"), OutputMode.PROCESSING).replayGainMode)
    }

    @Test
    fun `a blank or unknown processing output key follows the settings`() {
        val blank = outputPolicyOf(profile.copy(processingOutput = ""), OutputMode.PROCESSING)
        val unknown = outputPolicyOf(profile.copy(processingOutput = "dsd"), OutputMode.PROCESSING)

        assertEquals(ProcessingOutput.SHAPED_16, blank.processingOutput(ProcessingOutput.SHAPED_16))
        assertEquals(ProcessingOutput.FLOAT, unknown.processingOutput(ProcessingOutput.FLOAT))
    }

    @Test
    fun `the output's own processing output wins over the setting`() {
        val policy = OutputPolicy(processingOutput = ProcessingOutput.DITHERED_16)

        assertEquals(ProcessingOutput.DITHERED_16, policy.processingOutput(ProcessingOutput.FLOAT))
    }

    @Test
    fun `the override changes the mode and keeps the shared levels`() {
        val settings = ReplayGainSettings(mode = ReplayGainMode.OFF, preampDb = 3, untaggedDb = -6)

        val applied = OutputPolicy(replayGainMode = ReplayGainMode.TRACK).replayGain(settings)

        assertEquals(ReplayGainSettings(mode = ReplayGainMode.TRACK, preampDb = 3, untaggedDb = -6), applied)
    }

    @Test
    fun `the battery mode never crossfades, whatever the profile allows`() {
        assertFalse(OutputPolicy(mode = OutputMode.BATTERY, allowsCrossfade = true).crossfades)
    }
}
