package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * A delete starts from the path it read, and a move can get to the file first. What must never happen
 * is the row going while its file lives on under the new path: playlists, plays and bookmarks go with it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TrackDeletionTest {

    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val deletedTracks = DeletedTracks()
    private val deletion = TrackDeletion(trackDao, FileMutations(), mockk(relaxed = true), deletedTracks)

    private lateinit var musicDir: File

    @BeforeEach
    fun setUp() {
        musicDir = File.createTempFile("kitsu-delete", "").also {
            it.delete()
            it.mkdirs()
        }
    }

    @AfterEach
    fun tearDown() {
        musicDir.deleteRecursively()
    }

    @Test
    fun `a file moved while the delete waited is deleted at its new path`() = runTest {
        val old = File(musicDir, "old.mp3")
        val moved = File(musicDir, "moved.mp3").also { it.writeText("audio") }
        // Read once before the hold, then the move has happened.
        coEvery { trackDao.getTrackById(TRACK_ID) } returnsMany listOf(row(old), row(moved), row(moved), row(moved))

        assertEquals(setOf(TRACK_ID), deletion.delete(listOf(TRACK_ID)))

        assertFalse(moved.exists())
        coVerify(exactly = 1) { trackDao.deleteById(TRACK_ID) }
    }

    /** The copies were compared, then one was trimmed before the delete got its hold: it is not the same file. */
    @Test
    fun `a copy rewritten after the duplicate check is kept`() = runTest {
        val copy = File(musicDir, "copy.flac").also { it.writeText("audio") }
        val kept = File(musicDir, "kept.flac").also { it.writeText("audio") }
        val checked = CheckedCopies(listOf(listOf(checked(TRACK_ID, copy), checked(KEPT_ID, kept))))
        copy.writeText("trimmed audio")
        coEvery { trackDao.getTrackById(TRACK_ID) } returns row(copy)

        assertTrue(deletion.delete(listOf(TRACK_ID), checked).isEmpty())

        assertTrue(copy.exists())
        coVerify(exactly = 0) { trackDao.deleteById(any()) }
    }

    @Test
    fun `a copy whose files are as checked is deleted`() = runTest {
        val copy = File(musicDir, "copy.flac").also { it.writeText("audio") }
        val kept = File(musicDir, "kept.flac").also { it.writeText("audio") }
        val checked = CheckedCopies(listOf(listOf(checked(TRACK_ID, copy), checked(KEPT_ID, kept))))
        coEvery { trackDao.getTrackById(TRACK_ID) } returns row(copy)

        assertEquals(setOf(TRACK_ID), deletion.delete(listOf(TRACK_ID), checked))

        assertFalse(copy.exists())
    }

    @Test
    fun `the marked copies of several groups all go, each delete leaving the next one its check`() = runTest {
        val first = givenCopies("first", ids = 1L..3L)
        val second = givenCopies("second", ids = 4L..5L)

        val deleted = deletion.delete(listOf(2L, 3L, 5L), CheckedCopies(listOf(first, second)))

        assertEquals(setOf(2L, 3L, 5L), deleted)
        assertEquals(setOf("first-1.flac", "second-4.flac"), musicDir.list().orEmpty().toSet())
    }

    @Test
    fun `a kept copy gone while the marked ones were deleted saves the rest of its group and no other`() = runTest {
        val first = givenCopies("first", ids = 1L..3L)
        val second = givenCopies("second", ids = 4L..5L)
        coEvery { trackDao.deleteById(2L) } answers { File(first.first().path).delete() }

        val deleted = deletion.delete(listOf(2L, 3L, 5L), CheckedCopies(listOf(first, second)))

        assertEquals(setOf(2L, 5L), deleted)
        assertEquals(setOf("first-3.flac", "second-4.flac"), musicDir.list().orEmpty().toSet())
    }

    @Test
    fun `a marked copy replaced between two deletes is kept`() = runTest {
        val copies = givenCopies("copy", ids = 1L..3L)
        coEvery { trackDao.deleteById(2L) } answers { File(copies.last().path).writeText("another recording") }

        assertEquals(setOf(2L), deletion.delete(listOf(2L, 3L), CheckedCopies(listOf(copies))))

        assertTrue(File(copies.last().path).exists())
    }

    @Test
    fun `a checked copy that moved is kept at its new path`() = runTest {
        val copies = givenCopies("copy", ids = 1L..2L)
        val moved = File(musicDir, "moved.flac")
        check(File(copies.last().path).renameTo(moved))
        coEvery { trackDao.getTrackById(2L) } returns row(moved).copy(id = 2L)

        assertTrue(deletion.delete(listOf(2L), CheckedCopies(listOf(copies))).isEmpty())

        assertTrue(moved.exists())
    }

    @Test
    fun `a file that will not go keeps its row`() = runTest {
        // A directory with something in it: File.delete refuses it as it would a locked file.
        val kept = File(musicDir, "kept").also { it.mkdirs() }
        File(kept, "inside").writeText("x")
        coEvery { trackDao.getTrackById(TRACK_ID) } returns row(kept)

        assertTrue(deletion.delete(listOf(TRACK_ID)).isEmpty())

        coVerify(exactly = 0) { trackDao.deleteById(any()) }
    }

    @Test
    fun `the queue hears once of the tracks that are really gone`() = runTest {
        val gone = File(musicDir, "gone.mp3").also { it.writeText("audio") }
        val kept = File(musicDir, "kept").also { it.mkdirs() }
        File(kept, "inside").writeText("x")
        coEvery { trackDao.getTrackById(TRACK_ID) } returns row(gone)
        coEvery { trackDao.getTrackById(KEPT_ID) } returns row(kept).copy(id = KEPT_ID)
        val events = mutableListOf<Set<Long>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { deletedTracks.events.toList(events) }

        deletion.delete(listOf(TRACK_ID, KEPT_ID))

        assertEquals(listOf(setOf(TRACK_ID)), events)
    }

    @Test
    fun `a consent given for a path the row has left forgets nothing`() = runTest {
        val approved = File(musicDir, "approved.mp3")
        val moved = File(musicDir, "moved.mp3").also { it.writeText("audio") }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns row(moved)

        assertTrue(deletion.forgetDeleted(mapOf(TRACK_ID to approved.absolutePath)).isEmpty())

        coVerify(exactly = 0) { trackDao.deleteById(any()) }
    }

    @Test
    fun `a consented file that is gone takes its row along`() = runTest {
        val approved = File(musicDir, "approved.mp3")
        coEvery { trackDao.getTrackById(TRACK_ID) } returns row(approved)

        assertEquals(setOf(TRACK_ID), deletion.forgetDeleted(mapOf(TRACK_ID to approved.absolutePath)))

        coVerify(exactly = 1) { trackDao.deleteById(TRACK_ID) }
    }

    private fun givenCopies(name: String, ids: LongRange): List<CheckedCopy> = ids.map { id ->
        val file = File(musicDir, "$name-$id.flac").also { it.writeText(name) }
        coEvery { trackDao.getTrackById(id) } returns row(file).copy(id = id)
        checked(id, file)
    }

    private fun checked(trackId: Long, file: File) = CheckedCopy(trackId, file.absolutePath, FileVersion.of(file))

    private fun row(file: File) = TrackEntity(
        id = TRACK_ID,
        title = file.nameWithoutExtension,
        artist = "Kavinsky",
        duration = 200_000L,
        filePath = file.absolutePath,
        fileName = file.name,
        fileSize = 0L,
    )

    private companion object {
        const val TRACK_ID = 42L
        const val KEPT_ID = 43L
    }
}
