package dev.loklifay.kitsu.ui.screens.player.components

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The speed dialog shows pitch in semitones; Media3 takes a frequency ratio. */
class PlaybackPitchTest {

    @Test
    fun `an octave doubles or halves the ratio`() {
        assertEquals(2f, pitchOfSemitones(12), 1e-4f)
        assertEquals(0.5f, pitchOfSemitones(-12), 1e-4f)
        assertEquals(1f, pitchOfSemitones(0), 1e-6f)
    }

    @Test
    fun `every step survives the round trip`() {
        (-12..12).forEach { assertEquals(it, semitonesOfPitch(pitchOfSemitones(it))) }
    }

    @Test
    fun `the speed reads without a trailing zero`() {
        assertEquals("1.25", speedText(125))
        assertEquals("2", speedText(200))
    }
}
