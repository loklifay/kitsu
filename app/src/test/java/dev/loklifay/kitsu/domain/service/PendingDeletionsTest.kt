package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.entity.QueueEntity
import dev.loklifay.kitsu.data.repository.BookmarkRepository
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.RadioRepository
import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.model.RadioStation
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The toast settles a delete exactly once: an undo after the expiry, or an expiry after the undo,
 * must do nothing. The launch-time purge must not take a row whose toast is still showing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PendingDeletionsTest {

    private val playlists = mockk<PlaylistRepository>(relaxed = true)
    private val queues = mockk<QueueRepository>(relaxed = true)
    private val stations = mockk<RadioRepository>(relaxed = true)
    private val bookmarks = mockk<BookmarkRepository>(relaxed = true)
    private val covers = mockk<PlaylistCoverService>(relaxed = true)
    private val shortcuts = mockk<PlaylistShortcutService>(relaxed = true)
    private val scope = TestScope()
    private val deletions = PendingDeletions(playlists, queues, stations, bookmarks, covers, shortcuts, scope)

    @Test
    fun `the first of undo and commit wins and the other does nothing`() = runTest {
        coEvery { playlists.softDelete(7) } returns Playlist(id = 7, name = "Road trip")
        val deletion = requireNotNull(deletions.delete(DeletionKind.PLAYLIST, 7))

        deletion.undo()
        assertNull(deletion.commit())
        scope.advanceUntilIdle()

        assertEquals("Road trip", deletion.label)
        coVerify(exactly = 1) { playlists.restore(7) }
        coVerify(exactly = 0) { playlists.purge(any()) }
    }

    @Test
    fun `a committed playlist is purged and its unreferenced covers swept`() = runTest {
        coEvery { playlists.softDelete(7) } returns Playlist(id = 7, name = "Road trip")
        coEvery { playlists.purge(7) } returns true

        requireNotNull(deletions.delete(DeletionKind.PLAYLIST, 7)).commit()
        scope.advanceUntilIdle()

        coVerify(exactly = 1) { covers.deleteUnreferenced() }
    }

    /** A station added again reuses its row, so both deletes have one id. */
    @Test
    fun `an earlier delete of the same row no longer purges it`() = runTest {
        coEvery { stations.softDelete(5) } returns RadioStation(5, "Radio", "https://r")
        coEvery { playlists.purgeDeleted(any()) } returns emptyList()
        val first = requireNotNull(deletions.delete(DeletionKind.RADIO_STATION, 5))
        val second = requireNotNull(deletions.delete(DeletionKind.RADIO_STATION, 5))

        first.commit()
        scope.advanceUntilIdle()
        deletions.purgeLeftovers()

        coVerify(exactly = 0) { stations.purge(any()) }
        coVerify { stations.purgeDeleted(setOf(5L)) }

        second.commit()
        scope.advanceUntilIdle()
        coVerify(exactly = 1) { stations.purge(5) }
    }

    @Test
    fun `the last queue gives no deletion to settle`() = runTest {
        coEvery { queues.softDelete(1) } returns null

        assertNull(deletions.delete(DeletionKind.QUEUE, 1))
    }

    @Test
    fun `the launch purge keeps what an open toast may still undo`() = runTest {
        coEvery { queues.softDelete(3) } returns QueueEntity(id = 3, name = "Car")
        coEvery { playlists.purgeDeleted(any()) } returns emptyList()
        deletions.delete(DeletionKind.QUEUE, 3)

        deletions.purgeLeftovers()

        coVerify { queues.purgeDeleted(setOf(3L)) }
        coVerify { stations.purgeDeleted(emptySet()) }
    }

    /** A sweep during a delete's mark: the purge and the mark must be one step, or the new row is purged. */
    @Test
    fun `the launch purge waits for a delete still marking its row`() = runTest {
        val marked = CompletableDeferred<Unit>()
        coEvery { queues.softDelete(3) } coAnswers {
            marked.await()
            QueueEntity(id = 3, name = "Car")
        }
        coEvery { playlists.purgeDeleted(any()) } returns emptyList()

        val deleting = launch { deletions.delete(DeletionKind.QUEUE, 3) }
        testScheduler.runCurrent()
        val purging = launch { deletions.purgeLeftovers() }
        testScheduler.runCurrent()
        marked.complete(Unit)
        deleting.join()
        purging.join()

        coVerify(exactly = 1) { queues.purgeDeleted(setOf(3L)) }
        coVerify(exactly = 0) { queues.purgeDeleted(emptySet()) }
    }

    @Test
    fun `a settled deletion no longer holds its row back`() = runTest {
        coEvery { stations.softDelete(5) } returns RadioStation(5, "Radio", "https://r")
        coEvery { playlists.purgeDeleted(any()) } returns emptyList()
        requireNotNull(deletions.delete(DeletionKind.RADIO_STATION, 5)).undo()
        scope.advanceUntilIdle()

        deletions.purgeLeftovers()

        coVerify { stations.purgeDeleted(emptySet()) }
    }
}
