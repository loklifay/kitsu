package dev.loklifay.kitsu.ui.screens.queue

import androidx.media3.common.MediaItem
import dev.loklifay.kitsu.data.local.dao.SourceWindow
import dev.loklifay.kitsu.data.repository.SourceListWindow
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.service.QueueEntry
import dev.loklifay.kitsu.service.fromSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Where the queue screen says how much of a long list it does not hold yet: beside that list's own
 * rows, since a list put next plays out before the rest of the queue.
 */
@RunWith(RobolectricTestRunner::class)
class QueueSourceNotesTest {

    private val genre = PlaybackSource.genre("Rock")
    private val artist = PlaybackSource.artist(7L)

    private fun row(index: Int, generation: Long? = null) = QueueEntry(
        MediaItem.Builder().setMediaId("$index").build().let { item ->
            generation?.let { item.fromSource(index, it) } ?: item
        },
        index,
    )

    @Test
    fun `each list's notes sit above its first row and below its last, naming where it came from`() {
        val rows = listOf(row(0, 1L), row(1, 1L), row(2, 2L), row(3, 2L), row(4, 1L), row(5))
        val windows = mapOf(
            1L to SourceListWindow(SourceWindow(remaining = 40, earlier = 7), genre.encode()),
            2L to SourceListWindow(SourceWindow(remaining = 9, earlier = 0), artist.encode()),
        )

        val notes = sourceNotesOf(rows, windows)

        assertEquals(mapOf(0 to SourceNote(1L, 7, genre)), notes.before)
        assertEquals(mapOf(3 to SourceNote(2L, 9, artist), 4 to SourceNote(1L, 40, genre)), notes.after)
    }

    @Test
    fun `a list wholly in the player or wrapping round has nothing to note`() {
        val rows = listOf(row(0, 1L), row(1, 2L))
        val windows = mapOf(
            1L to SourceListWindow(SourceWindow(remaining = 0, earlier = 0), genre.encode()),
            2L to SourceListWindow(SourceWindow(remaining = -1, earlier = -1), artist.encode()),
        )

        val notes = sourceNotesOf(rows, windows)

        assertTrue(notes.before.isEmpty() && notes.after.isEmpty())
    }
}
