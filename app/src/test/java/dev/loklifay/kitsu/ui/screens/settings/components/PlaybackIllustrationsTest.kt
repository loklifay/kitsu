package dev.loklifay.kitsu.ui.screens.settings.components

import dev.loklifay.kitsu.domain.model.ReplayGainMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The pictures explain the settings, so they must follow the same rules the audio does. */
class PlaybackIllustrationsTest {

    @Test
    fun `track gain brings every tagged track to the preamp`() {
        val after = loudnessAfter(ReplayGainMode.TRACK, preampDb = 2, untaggedDb = -6)

        assertEquals(listOf(2f, 2f, 2f), after.take(3))
    }

    @Test
    fun `album gain keeps the difference inside the album`() {
        val after = loudnessAfter(ReplayGainMode.ALBUM, preampDb = 0, untaggedDb = 0)

        assertEquals(6f, after[1] - after[2])
        assertEquals(0f, (after[1] + after[2]) / 2)
    }

    @Test
    fun `an untagged file only takes its own attenuation, and off changes nothing`() {
        val before = loudnessAfter(ReplayGainMode.OFF, preampDb = 3, untaggedDb = -8)
        val after = loudnessAfter(ReplayGainMode.TRACK, preampDb = 3, untaggedDb = -8)

        assertEquals(before[3] - 8f, after[3])
    }

    @Test
    fun `a higher threshold trims more of both ends`() {
        val loose = keptSpan(SILENCE_PROFILE_DB, thresholdDb = -60, trimStart = true, trimEnd = true)
        val strict = keptSpan(SILENCE_PROFILE_DB, thresholdDb = -40, trimStart = true, trimEnd = true)

        assertTrue(strict.first > loose.first) { "start: $loose vs $strict" }
        assertTrue(strict.last < loose.last) { "end: $loose vs $strict" }
    }

    @Test
    fun `only the chosen end is trimmed`() {
        val startOnly = keptSpan(SILENCE_PROFILE_DB, thresholdDb = -50, trimStart = true, trimEnd = false)

        assertTrue(startOnly.first > 0)
        assertEquals(SILENCE_PROFILE_DB.lastIndex, startOnly.last)
    }
}
