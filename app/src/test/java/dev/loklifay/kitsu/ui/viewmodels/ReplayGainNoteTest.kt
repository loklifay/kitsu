package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.OutputPolicy
import dev.loklifay.kitsu.domain.model.ReplayGainMode
import dev.loklifay.kitsu.domain.model.ReplayGainSettings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The settings card says one thing; the note appears only when the playing output does another. */
class ReplayGainNoteTest {

    private val trackGain = ReplayGainSettings(mode = ReplayGainMode.TRACK)

    private fun output(policy: OutputPolicy) = ActiveOutput(policy = policy)

    @Test
    fun `an output that follows the settings needs no note`() {
        assertNull(output(OutputPolicy()).replayGainNote(trackGain))
        assertNull(output(OutputPolicy(replayGainMode = ReplayGainMode.TRACK)).replayGainNote(trackGain))
    }

    @Test
    fun `an output with its own mode names it, even one the settings keep off`() {
        val car = output(OutputPolicy(replayGainMode = ReplayGainMode.AUTO))

        assertEquals(ReplayGainNote.Override(ReplayGainMode.AUTO), car.replayGainNote(ReplayGainSettings()))
    }

    @Test
    fun `a pure output says the levelling is not applied`() {
        assertEquals(ReplayGainNote.Pure, output(OutputPolicy(mode = OutputMode.PURE)).replayGainNote(trackGain))
    }

    @Test
    fun `an offloaded output says the levelling goes through the volume`() {
        assertEquals(
            ReplayGainNote.Volume,
            output(OutputPolicy(mode = OutputMode.BATTERY)).replayGainNote(trackGain),
        )
    }

    @Test
    fun `with levelling off everywhere a mode changes nothing worth saying`() {
        assertNull(output(OutputPolicy(mode = OutputMode.PURE)).replayGainNote(ReplayGainSettings()))
    }
}
