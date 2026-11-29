package dev.loklifay.kitsu.ui.screens.playlists

import dev.loklifay.kitsu.domain.model.TrackOrder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** A drag draws the order it started from with one row moved, and drops as one move next to an anchor. */
class PlaylistEntryDragTest {

    private val base = TrackOrder(longArrayOf(1, 2, 3, 4, 5), entryIds = longArrayOf(10, 20, 30, 40, 50))

    @Test
    fun `a row dragged down is drawn below the rows it passed`() {
        val drag = PlaylistEntryDrag(base, from = 1, to = 3)

        assertEquals(listOf(0, 2, 3, 1, 4), (0..4).map(drag::sourceOf))
        assertEquals(EntryMove(entryId = 20, anchorEntryId = 40, after = true), drag.move())
    }

    @Test
    fun `a row dragged up is drawn above the rows it passed`() {
        val drag = PlaylistEntryDrag(base, from = 4, to = 1)

        assertEquals(listOf(0, 4, 1, 2, 3), (0..4).map(drag::sourceOf))
        assertEquals(EntryMove(entryId = 50, anchorEntryId = 20, after = false), drag.move())
    }

    @Test
    fun `a row put back where it was moves nothing`() {
        val drag = PlaylistEntryDrag(base, from = 2, to = 2)

        assertEquals(listOf(0, 1, 2, 3, 4), (0..4).map(drag::sourceOf))
        assertNull(drag.move())
    }
}
