package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.OutputMode
import dev.loklifay.kitsu.domain.model.OutputPolicy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The crossfade card says it fades; the note appears only when the playing output will not. */
class CrossfadeNoteTest {

    private fun output(policy: OutputPolicy) = ActiveOutput(policy = policy)

    @Test
    fun `an output that lets the crossfade through needs no note`() {
        assertNull(output(OutputPolicy()).crossfadeNote(settingsCrossfade = true))
        assertNull(output(OutputPolicy(mode = OutputMode.PURE)).crossfadeNote(settingsCrossfade = true))
    }

    @Test
    fun `nothing to say when the settings do not crossfade either`() {
        assertNull(output(OutputPolicy(allowsCrossfade = false)).crossfadeNote(settingsCrossfade = false))
    }

    @Test
    fun `an output that rules crossfading out says so`() {
        assertEquals(
            CrossfadeNote.OUTPUT_OFF,
            output(OutputPolicy(allowsCrossfade = false)).crossfadeNote(settingsCrossfade = true),
        )
    }

    @Test
    fun `the battery mode is named even where the profile allows crossfading`() {
        assertEquals(
            CrossfadeNote.BATTERY,
            output(OutputPolicy(mode = OutputMode.BATTERY)).crossfadeNote(settingsCrossfade = true),
        )
    }
}
