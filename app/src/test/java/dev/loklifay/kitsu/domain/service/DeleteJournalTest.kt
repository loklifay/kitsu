package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The system deletes a consented batch even after the asking process ended. A second journal is the next start. */
class DeleteJournalTest {

    private val workDir = Files.createTempDirectory("kitsu-delete-journal").toFile()
    private val journalDir = File(workDir, "journal")
    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val trackDeletion = TrackDeletion(trackDao, FileMutations(), mockk(relaxed = true), DeletedTracks())

    @AfterEach
    fun tearDown() {
        workDir.deleteRecursively()
    }

    @Test
    fun `the next start forgets a track whose file the system deleted`() = runTest {
        val deleted = File(workDir, "deleted.mp3")
        coEvery { trackDao.getTrackById(TRACK_ID) } returns row(deleted)
        DeleteJournal(journalDir, trackDeletion).record(mapOf(TRACK_ID to deleted.absolutePath))

        assertEquals(setOf(TRACK_ID), DeleteJournal(journalDir, trackDeletion).reconcile())

        coVerify(exactly = 1) { trackDao.deleteById(TRACK_ID) }
        assertJournalEmpty()
    }

    @Test
    fun `the next start keeps a track whose file is still there`() = runTest {
        val kept = File(workDir, "kept.mp3").also { it.writeText("audio") }
        coEvery { trackDao.getTrackById(TRACK_ID) } returns row(kept)
        DeleteJournal(journalDir, trackDeletion).record(mapOf(TRACK_ID to kept.absolutePath))

        assertTrue(DeleteJournal(journalDir, trackDeletion).reconcile().isEmpty())

        coVerify(exactly = 0) { trackDao.deleteById(any()) }
        assertJournalEmpty()
    }

    @Test
    fun `a batch whose dialog is still open in this process is left to it`() = runTest {
        val deleted = File(workDir, "deleted.mp3")
        coEvery { trackDao.getTrackById(TRACK_ID) } returns row(deleted)
        val journal = DeleteJournal(journalDir, trackDeletion)
        journal.record(mapOf(TRACK_ID to deleted.absolutePath))

        assertTrue(journal.reconcile().isEmpty())

        coVerify(exactly = 0) { trackDao.deleteById(any()) }
        assertEquals(1, journalDir.list().orEmpty().size)
    }

    private fun assertJournalEmpty() = assertTrue(journalDir.list().orEmpty().isEmpty())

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
    }
}
