package dev.loklifay.kitsu.ui.screens.library.components

import dev.loklifay.kitsu.domain.model.Track
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The mark for an unfinished track comes from the narrow resume-point query, so a track missing from
 * the map must draw nothing, or every row in the library would get a rail.
 */
class ResumeFractionTest {

    private val track = track(id = 1, durationMs = 200_000)

    @Test
    fun `a stored position reads as a share of the track`() {
        assertEquals(0.25f, mapOf(1L to 50_000L).resumeFraction(track))
    }

    @Test
    fun `a track nobody left unfinished has no mark`() {
        assertNull(emptyMap<Long, Long>().resumeFraction(track))
        assertNull(mapOf(2L to 50_000L).resumeFraction(track))
    }

    @Test
    fun `a track of unknown length has no mark`() {
        assertNull(mapOf(1L to 50_000L).resumeFraction(track(id = 1, durationMs = 0)))
    }

    @Test
    fun `a position past the end is clamped instead of overflowing the bar`() {
        assertEquals(1f, mapOf(1L to 500_000L).resumeFraction(track))
    }

    private fun track(id: Long, durationMs: Long) = Track(
        id = id,
        title = "Nightcall",
        artist = "Kavinsky",
        duration = durationMs,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1024,
    )
}
