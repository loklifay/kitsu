package dev.loklifay.kitsu.ui.screens.library.components

import dev.loklifay.kitsu.domain.model.ExtendedTags
import dev.loklifay.kitsu.domain.model.Track
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Only an album that really spans discs gets their numbers, each over its disc's first track; a work
 * is named over the first of its movements, and again on each disc it continues on.
 */
class DiscHeadersTest {

    @Test
    fun `each disc is headed at its first track`() {
        val headers = discHeaders(listOf(track(1), track(1), track(2), track(2), track(3)))

        assertEquals(mapOf(0 to 1, 2 to 2, 4 to 3), headers)
    }

    @Test
    fun `a single disc needs no header`() {
        assertTrue(discHeaders(listOf(track(1), track(1))).isEmpty())
    }

    @Test
    fun `untagged tracks count as the first disc`() {
        val headers = discHeaders(listOf(track(null), track(2)))

        assertEquals(mapOf(0 to 1, 1 to 2), headers)
    }

    @Test
    fun `an album with no disc tags at all has no headers`() {
        assertTrue(discHeaders(listOf(track(null), track(null))).isEmpty())
    }

    @Test
    fun `a work is named over its first movement, and tracks without one get no header`() {
        val headers = workHeaders(listOf(track(1, "Mass"), track(1, "Mass"), track(1), track(1, "Motet")))

        assertEquals(mapOf(0 to "Mass", 3 to "Motet"), headers)
    }

    @Test
    fun `a work that runs on to the next disc is named again there`() {
        val headers = workHeaders(listOf(track(1, "Mass"), track(2, "Mass")))

        assertEquals(mapOf(0 to "Mass", 1 to "Mass"), headers)
    }

    @Test
    fun `a work is named again where another album's tracks of it begin`() {
        val headers = workHeaders(listOf(track(1, "Requiem", albumId = 1), track(1, "Requiem", albumId = 2)))

        assertEquals(mapOf(0 to "Requiem", 1 to "Requiem"), headers)
    }

    private fun track(disc: Int?, work: String? = null, albumId: Long? = null) = Track(
        title = "Song",
        artist = "Artist",
        discNumber = disc,
        albumId = albumId,
        duration = 0,
        filePath = "",
        fileName = "",
        fileSize = 0,
        extended = ExtendedTags(work = work),
    )
}
