package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.ImmediateTransactions
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.FolderEntity
import dev.loklifay.kitsu.data.scanner.LibraryScopeLock
import dev.loklifay.kitsu.data.scanner.ScanMode
import dev.loklifay.kitsu.domain.service.replace.FileMutations
import dev.loklifay.kitsu.util.isInsideFolder
import dev.loklifay.kitsu.util.movedUnder
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class WifiFolderRenameTest {

    @TempDir
    lateinit var root: File

    private val scanner = MutableStateFlow(ScannerPreferences())
    private val preferences = mockk<UserPreferencesRepository> {
        every { scannerPreferences } returns scanner
        coEvery { moveLibraryScopePaths(any(), any()) } answers { moveScope(firstArg(), secondArg()) }
    }

    private lateinit var folderPath: String
    private lateinit var trackPaths: List<String>
    private val folderDao = mockk<FolderDao>(relaxed = true) {
        coEvery { getByIdOnce(FOLDER_ID) } answers { FolderEntity(FOLDER_ID, folderPath, File(folderPath).name) }
        coEvery { getByPath(any()) } returns null
        coEvery { movePathPrefix(any(), any()) } answers {
            folderPath = movedUnder(listOf(folderPath), firstArg(), secondArg()).single()
        }
    }
    private val trackDao = mockk<TrackDao>(relaxed = true) {
        coEvery { getPathsUnder(any()) } answers { trackPaths.filter { isInsideFolder(it, firstArg()) } }
        coEvery { movePathPrefix(any(), any()) } answers
            { trackPaths = movedUnder(trackPaths, firstArg(), secondArg()) }
    }
    private lateinit var moves: FolderMoves
    private lateinit var operations: WifiFileOperations

    @BeforeEach
    fun setUp() {
        val album = File(root, "Music/Album").also { it.mkdirs() }
        folderPath = album.path
        trackPaths = listOf(File(album, "a.mp3"), File(album, "Disc 1/b.mp3")).map { it.path }
        moves = FolderMoves(
            context = mockk { every { filesDir } returns root },
            trackDao = trackDao,
            folderDao = folderDao,
            albumDao = mockk(relaxed = true),
            transactions = ImmediateTransactions,
            preferences = preferences,
            relocatedFiles = RelocatedFiles(),
        )
        operations = WifiFileOperations(
            context = mockk { every { getExternalFilesDirs(null) } returns emptyArray() },
            trackDao = trackDao,
            folderDao = folderDao,
            graphWriter = mockk(relaxed = true),
            transactions = ImmediateTransactions,
            scopeLock = LibraryScopeLock(),
            fileMutations = FileMutations(),
            nameClaims = NameClaims(),
            trackDeletion = mockk(relaxed = true),
            deletedTracks = DeletedTracks(),
            folderMoves = moves,
            relocatedFiles = RelocatedFiles(),
            localLyrics = mockk(relaxed = true),
        )
    }

    @Test
    fun `a name hidden as a dot folder is refused before anything moves`() = runTest {
        assertEquals(FolderRename.LEAVES_LIBRARY, operations.renameFolder(FOLDER_ID, ".Album"))

        assertUntouched()
    }

    @Test
    fun `a name a hidden-folder rule matches is refused before anything moves`() = runTest {
        scanner.value = ScannerPreferences(hiddenFolderPatterns = listOf("podcasts?"))

        assertEquals(FolderRename.LEAVES_LIBRARY, operations.renameFolder(FOLDER_ID, "Podcasts"))

        assertUntouched()
    }

    @Test
    fun `an ordinary name goes through with the scanned folder carried along`() = runTest {
        scanner.value = ScannerPreferences(scanMode = ScanMode.FOLDERS_ONLY, scanFolders = listOf(folderPath))

        assertEquals(FolderRename.DONE, operations.renameFolder(FOLDER_ID, "Album (2004)"))

        val renamed = File(root, "Music/Album (2004)")
        assertTrue(renamed.isDirectory)
        assertEquals(renamed.path, folderPath)
        assertEquals(listOf(renamed.path), scanner.value.scanFolders)
    }

    @Test
    fun `tracks the rules refuse already do not stand in the way`() = runTest {
        scanner.value = ScannerPreferences(excludedFolders = listOf(folderPath))

        assertEquals(FolderRename.DONE, operations.renameFolder(FOLDER_ID, ".Album"))
    }

    @Test
    fun `a second rename first finishes the one whose settings were not stored`() = runTest {
        scanner.value = ScannerPreferences(scanMode = ScanMode.FOLDERS_ONLY, scanFolders = listOf(folderPath))
        coEvery { preferences.moveLibraryScopePaths(any(), any()) } throws IOException("disk full") andThenAnswer {
            moveScope(firstArg(), secondArg())
        }
        assertEquals(FolderRename.DONE, operations.renameFolder(FOLDER_ID, "B"))

        assertEquals(FolderRename.DONE, operations.renameFolder(FOLDER_ID, "C"))

        assertEquals(listOf(File(root, "Music/C").path), scanner.value.scanFolders)
        assertEquals(File(root, "Music/C").path, folderPath)
        assertFalse(moves.journal.exists())
    }

    @Test
    fun `while the earlier rename cannot be finished no other starts and its record stays`() = runTest {
        coEvery { preferences.moveLibraryScopePaths(any(), any()) } throws IOException("disk full")
        operations.renameFolder(FOLDER_ID, "B")
        val record = moves.journal.readText()

        assertEquals(FolderRename.FAILED, operations.renameFolder(FOLDER_ID, "C"))

        assertTrue(File(root, "Music/B").isDirectory)
        assertEquals(record, moves.journal.readText())
    }

    private fun assertUntouched() {
        assertTrue(File(root, "Music/Album").isDirectory)
        assertFalse(moves.journal.exists())
        coVerify(exactly = 0) { trackDao.movePathPrefix(any(), any()) }
    }

    private fun moveScope(from: String, to: String) {
        scanner.value = scanner.value.copy(
            scanFolders = movedUnder(scanner.value.scanFolders, from, to),
            excludedFolders = movedUnder(scanner.value.excludedFolders, from, to),
        )
    }

    private companion object {
        const val FOLDER_ID = 5L
    }
}
