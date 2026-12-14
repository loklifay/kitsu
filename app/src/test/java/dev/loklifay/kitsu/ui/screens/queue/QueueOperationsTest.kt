package dev.loklifay.kitsu.ui.screens.queue

import androidx.media3.common.MediaItem
import dev.loklifay.kitsu.service.QueueEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * What the queue's menu and swipes act on. The rows are in display order and address the player by
 * timeline index, and the two differ as soon as shuffle is on.
 */
class QueueOperationsTest {

    /** Display order 3, 0, 4, 1, 2: a shuffled queue. */
    private val shuffled = listOf(3, 0, 4, 1, 2).map { index ->
        QueueEntry(MediaItem.Builder().setMediaId("${index + 10}").build(), index)
    }

    @Test
    fun `played means the rows above the playing one, by their timeline index`() {
        assertEquals(listOf(3, 0), playedTimelineIndices(shuffled, currentRow = 2))
        assertEquals(emptyList<Int>(), playedTimelineIndices(shuffled, currentRow = 0))
    }

    @Test
    fun `missing files are found anywhere but in the playing row`() {
        val missing = setOf(13L, 14L, 11L)

        assertEquals(listOf(3, 1), unavailableTimelineIndices(shuffled, currentRow = 2, unavailableTrackIds = missing))
    }

    @Test
    fun `play next lands right after the playing row from either side`() {
        assertEquals(3, playNextTarget(fromRow = 6, currentRow = 2))
        assertEquals(2, playNextTarget(fromRow = 0, currentRow = 2))
        assertNull(playNextTarget(fromRow = 3, currentRow = 2))
        assertNull(playNextTarget(fromRow = 2, currentRow = 2))
    }

    private fun queueOf(vararg ids: String) =
        ids.mapIndexed { index, id -> QueueEntry(MediaItem.Builder().setMediaId(id).build(), index) }

    @Test
    fun `an entry is followed to its new index when rows before it are let go`() {
        val old = queueOf("1", "2", "3", "4")

        assertEquals(1, followEntry(old[3], old, queueOf("3", "4", "5"))?.timelineIndex)
    }

    @Test
    fun `an entry that left the queue is not followed`() {
        val old = queueOf("1", "2", "3")

        assertNull(followEntry(old[1], old, queueOf("1", "3")))
    }

    @Test
    fun `one of two entries of a track is not followed once the queue changed`() {
        val old = queueOf("7", "1", "7")

        assertNull(followEntry(old[0], old, queueOf("1", "7")))
        assertEquals(2, followEntry(old[2], old, queueOf("7", "1", "7"))?.timelineIndex)
    }
}
