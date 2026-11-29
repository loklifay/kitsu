package dev.loklifay.kitsu.service

import dev.loklifay.kitsu.domain.model.Track
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The player animates a track change in the direction it happened, and for changes it did not start
 * itself (the queue advancing, the notification, a widget) the neighbours are the only evidence.
 */
class QueueNeighboursTest {

    private fun track(id: Long) = Track(
        id = id,
        title = "Track $id",
        artist = "Artist",
        duration = 0L,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 0L,
    )

    @Test
    fun `advancing the queue leaves the old track behind, on the previous side`() {
        val afterMovingForward = QueueNeighbours(previous = track(1), next = track(3))

        assertFalse(afterMovingForward.movedBackFrom(1L))
    }

    @Test
    fun `stepping back puts the track we came from on the next side`() {
        val afterMovingBack = QueueNeighbours(previous = track(1), next = track(3))

        assertTrue(afterMovingBack.movedBackFrom(3L))
    }

    @Test
    fun `a two-track queue on repeat is ambiguous and reads as forward`() {
        // Both sides are the same track, so nothing distinguishes the two directions.
        val wrapped = QueueNeighbours(previous = track(1), next = track(1))

        assertFalse(wrapped.movedBackFrom(1L))
    }

    @Test
    fun `an unrelated queue change is not a step back`() {
        val reshuffled = QueueNeighbours(previous = track(7), next = track(9))

        assertFalse(reshuffled.movedBackFrom(1L))
        assertFalse(reshuffled.movedBackFrom(null))
    }

    @Test
    fun `the first track of a queue has no previous side to compare`() {
        val atStart = QueueNeighbours(previous = null, next = track(2))

        assertTrue(atStart.movedBackFrom(2L))
        assertFalse(atStart.movedBackFrom(5L))
    }
}
