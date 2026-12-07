package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.ImmediateTransactions
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** Rows under a path the library no longer admits are pruned with their plays, so a move finishes before any scan. */
@OptIn(ExperimentalCoroutinesApi::class)
class FolderMovesTest {

    @TempDir
    lateinit var root: File

    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val folderDao = mockk<FolderDao>(relaxed = true)
    private val preferences = mockk<UserPreferencesRepository>(relaxed = true)
    private val relocatedFiles = RelocatedFiles()
    private lateinit var moves: FolderMoves
    private lateinit var source: File
    private lateinit var target: File

    @BeforeEach
    fun setUp() {
        moves = FolderMoves(
            context = mockk { every { filesDir } returns root },
            trackDao = trackDao,
            folderDao = folderDao,
            albumDao = mockk(relaxed = true),
            transactions = ImmediateTransactions,
            preferences = preferences,
            relocatedFiles = relocatedFiles,
        )
        source = File(root, "Music").also { it.mkdirs() }
        target = File(root, "Songs")
    }

    @Test
    fun `settings that fail after the rows moved are finished before the next scan`() = runTest {
        coEvery { preferences.moveLibraryScopePaths(any(), any()) } throws IOException("disk full") andThen Unit

        assertTrue(moves.move(source, target))
        assertTrue(target.isDirectory)
        assertTrue(moves.journal.exists())

        moves.completePending()

        coVerify(exactly = 2) { preferences.moveLibraryScopePaths(source.path, target.path) }
        assertFalse(moves.journal.exists())
    }

    @Test
    fun `a move that cannot be finished keeps the scan from running`() = runTest {
        coEvery { preferences.moveLibraryScopePaths(any(), any()) } throws IOException("disk full")
        moves.move(source, target)

        assertThrows(IOException::class.java) { kotlinx.coroutines.runBlocking { moves.completePending() } }
        assertTrue(moves.journal.exists())
    }

    @Test
    fun `a move written down but never made on disk is dropped`() = runTest {
        moves.journal.writeText("${source.path}\n${target.path}")

        moves.completePending()

        coVerify(exactly = 0) { trackDao.movePathPrefix(any(), any()) }
        assertFalse(moves.journal.exists())
    }

    @Test
    fun `a move whose target was already there is dropped without moving the rows`() = runTest {
        target.mkdirs()
        moves.journal.writeText("${source.path}\n${target.path}")

        moves.completePending()

        coVerify(exactly = 0) { trackDao.movePathPrefix(any(), any()) }
        assertFalse(moves.journal.exists())
    }

    @Test
    fun `a move whose volume is not mounted waits and keeps the scan from running`() = runTest {
        val unmounted = File(root, "card")
        moves.journal.writeText("${File(unmounted, "Music").path}\n${File(unmounted, "Songs").path}")

        assertThrows(IOException::class.java) { kotlinx.coroutines.runBlocking { moves.completePending() } }
        coVerify(exactly = 0) { trackDao.movePathPrefix(any(), any()) }
        assertTrue(moves.journal.exists())
    }

    @Test
    fun `a moved folder deleted outside the app is dropped without moving the rows`() = runTest {
        source.delete()
        moves.journal.writeText("${source.path}\n${target.path}")

        moves.completePending()

        coVerify(exactly = 0) { trackDao.movePathPrefix(any(), any()) }
        assertFalse(moves.journal.exists())
    }

    @Test
    fun `the queue hears of a finished move once, by the folder's two paths`() = runTest {
        val events = mutableListOf<Relocation>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { relocatedFiles.events.toList(events) }

        assertTrue(moves.move(source, target))

        assertEquals(listOf(Relocation.Folder(source.path, target.path)), events)
    }

    @Test
    fun `a finished move leaves nothing written down`() = runTest {
        assertTrue(moves.move(source, target))

        coVerify(exactly = 1) { trackDao.movePathPrefix(source.path, target.path) }
        assertFalse(moves.journal.exists())
    }
}
