package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.TrackOrder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A search narrowed after picking leaves the picked entries it hides picked, and acted on, as in the library. */
class PlaylistSelectionTest {

    /** Entries 10..14 hold tracks 1, 2, 3, 2, 4: track 2 is in the playlist twice. */
    private val whole = TrackOrder(ids = longArrayOf(1, 2, 3, 2, 4), entryIds = longArrayOf(10, 11, 12, 13, 14))

    @Test
    fun `entries a search hides stay in the selection, after the ones it shows`() {
        val shown = TrackOrder(ids = longArrayOf(3, 4), entryIds = longArrayOf(12, 14))

        assertEquals(listOf(4L, 1L), pickedTracks(shown, whole, picked = setOf(10, 14)))
    }

    @Test
    fun `a selection the search hides entirely is still the selection`() {
        val shown = TrackOrder(ids = longArrayOf(3), entryIds = longArrayOf(12))

        assertEquals(listOf(1L, 2L), pickedTracks(shown, whole, picked = setOf(10, 11)))
    }

    @Test
    fun `a track picked twice through two entries counts twice`() {
        val shown = TrackOrder(ids = longArrayOf(2), entryIds = longArrayOf(11))

        assertEquals(listOf(2L, 2L), pickedTracks(shown, whole, picked = setOf(11, 13)))
    }
}
