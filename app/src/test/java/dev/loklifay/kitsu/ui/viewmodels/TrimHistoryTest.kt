package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.trim.TrimMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** A drag or a run of steps on one edge is one undo; anything in between starts a new one. */
class TrimHistoryTest {

    private fun at(startMs: Long) = TrimSnapshot(startMs, 10_000, emptyList(), TrimHandle.Start, TrimMode.COPY)

    @Test
    fun `a drag records only where it started`() {
        val history = TrimHistory()
        history.record(at(0), group = TrimHandle.Start)
        history.record(at(100), group = TrimHandle.Start)
        history.record(at(200), group = TrimHandle.Start)

        assertEquals(at(0), history.undo())
        assertNull(history.undo())
    }

    @Test
    fun `letting go ends the entry`() {
        val history = TrimHistory()
        history.record(at(0), group = TrimHandle.Start)
        history.close()
        history.record(at(500), group = TrimHandle.Start)

        assertEquals(at(500), history.undo())
        assertEquals(at(0), history.undo())
    }

    @Test
    fun `ungrouped changes are one undo each`() {
        val history = TrimHistory()
        history.record(at(0))
        history.record(at(1))

        assertEquals(at(1), history.undo())
        assertEquals(at(0), history.undo())
        assertFalse(history.canUndo)
    }

    @Test
    fun `the oldest entries go past the limit`() {
        val history = TrimHistory(limit = 2)
        (0L..3L).forEach { history.record(at(it)) }

        assertEquals(at(3), history.undo())
        assertEquals(at(2), history.undo())
        assertNull(history.undo())
    }

    @Test
    fun `a batch cut leaves alone the tracks no longer than it`() {
        val tracks = listOf(4_000L, 5_000L, 6_000L).map { duration ->
            Track(title = "t", artist = "a", duration = duration, filePath = "", fileName = "", fileSize = 0)
        }

        assertEquals(2, tracksTooShort(tracks, headMs = 3_000, tailMs = 2_000))
        assertEquals(0, tracksTooShort(tracks, headMs = 0, tailMs = 0))
    }
}
