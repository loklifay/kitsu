package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackPath
import dev.loklifay.kitsu.data.scanner.LibraryScopeLock
import dev.loklifay.kitsu.data.scanner.MediaScanWorker
import dev.loklifay.kitsu.data.scanner.ScanMode
import dev.loklifay.kitsu.domain.service.BackupResult
import dev.loklifay.kitsu.domain.service.LibraryScopeImpact
import dev.loklifay.kitsu.domain.service.LocalBackupService
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryScopeEditsTest {

    private val dispatcher = StandardTestDispatcher()
    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val stored = MutableStateFlow(ScannerPreferences(scanMode = "all", scanHiddenFolders = false))
    private val backups = mockk<LocalBackupService>(relaxed = true)
    private val scopeLock = LibraryScopeLock()
    private val preferences = mockk<UserPreferencesRepository>(relaxed = true) {
        every { scannerPreferences } returns stored
        coEvery { updateLibraryScope(any()) } answers {
            val transform = firstArg<(ScannerPreferences) -> ScannerPreferences>()
            stored.update(transform)
        }
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        mockkObject(MediaScanWorker.Companion)
        every { MediaScanWorker.enqueueUserScan(any(), any(), any()) } just Runs
        every { MediaScanWorker.cancelScan(any()) } just Runs
        every { trackDao.getDurationBuckets(any()) } returns flowOf(emptyList())
        every { trackDao.getTrackCount() } returns flowOf(0)
        coEvery { trackDao.getAllTrackPaths() } coAnswers {
            delay(COUNT_MS)
            emptyList<TrackPath>()
        }
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(MediaScanWorker.Companion)
        Dispatchers.resetMain()
    }

    private fun viewModel() = LibraryScopeViewModel(
        preferencesRepository = preferences,
        trackDao = trackDao,
        folderDao = mockk(relaxed = true),
        localBackupService = backups,
        scopeImpact = LibraryScopeImpact(trackDao),
        scopeLock = scopeLock,
        ioDispatcher = dispatcher,
        applicationScope = CoroutineScope(dispatcher),
        appContext = mockk(relaxed = true),
    )

    @Test
    fun `two quick changes both reach the stored scope`() = runTest(dispatcher) {
        val scope = viewModel()

        scope.propose(ScopeChange.Mode("folders"))
        scope.propose(ScopeChange.ScanHidden(enabled = true))
        testScheduler.advanceUntilIdle()

        assertEquals("folders", stored.value.scanMode)
        assertEquals(true, stored.value.scanHiddenFolders)
    }

    @Test
    fun `a change keeps what was stored while it was being counted`() = runTest(dispatcher) {
        val scope = viewModel()
        val renamed = listOf("/storage/emulated/0/Renamed")

        scope.propose(ScopeChange.ScanHidden(enabled = true))
        testScheduler.advanceTimeBy(COUNT_MS / 2)
        stored.update { it.copy(scanFolders = renamed) }
        testScheduler.advanceUntilIdle()

        assertEquals(renamed, stored.value.scanFolders)
        assertEquals(true, stored.value.scanHiddenFolders)
    }

    @Test
    fun `the confirmation asks about the latest change even when an older count finishes last`() = runTest(dispatcher) {
        val music = listOf("", "storage", "emulated", "0", "Music").joinToString(File.separator)
        val library = listOf(
            TrackPath(1, listOf(music, "Podcasts", "a.mp3").joinToString(File.separator)),
            TrackPath(2, listOf(music, "Live", "b.mp3").joinToString(File.separator)),
        )
        var counts = 0
        coEvery { trackDao.getAllTrackPaths() } coAnswers {
            if (counts++ == 0) delay(COUNT_MS)
            library
        }
        val scope = viewModel()

        scope.propose(ScopeChange.HiddenPatterns(listOf("podcasts")))
        scope.propose(ScopeChange.HiddenPatterns(listOf("live")))
        testScheduler.advanceUntilIdle()

        assertEquals(PendingScopeChange(ScopeChange.HiddenPatterns(listOf("live")), setOf(2L)), scope.pending.value)
    }

    @Test
    fun `a folder renamed while the question is open is asked about again`() = runTest(dispatcher) {
        givenFolders("A", "B", "C")
        givenLibrary("A", "A", "B", "C")
        val scope = viewModel()
        scope.propose(ScopeChange.Folders(folders("A", "C"), excluded = emptyList()))
        testScheduler.advanceUntilIdle()
        assertEquals(setOf(3L), scope.pending.value?.leaving)

        renameFirstFolder()
        scope.confirm(backupFirst = false)
        testScheduler.advanceUntilIdle()

        assertEquals(folders("D", "B", "C"), stored.value.scanFolders)
        assertEquals(setOf(1L, 2L, 3L), scope.pending.value?.leaving)

        scope.confirm(backupFirst = false)
        testScheduler.advanceUntilIdle()

        assertEquals(folders("A", "C"), stored.value.scanFolders)
        assertNull(scope.pending.value)
    }

    @Test
    fun `a folder renamed while the backup is written is asked about again`() = runTest(dispatcher) {
        givenFolders("A", "B", "C")
        givenLibrary("A", "A", "B", "C")
        coEvery { backups.writeBackup() } coAnswers {
            renameFirstFolder()
            BackupResult.Success("Download/kitsu.ks")
        }
        val scope = viewModel()
        scope.propose(ScopeChange.Folders(folders("A", "C"), excluded = emptyList()))
        testScheduler.advanceUntilIdle()

        scope.confirm(backupFirst = true)
        testScheduler.advanceUntilIdle()

        assertEquals(folders("D", "B", "C"), stored.value.scanFolders)
        assertEquals(3, scope.pending.value?.tracksLeaving)
    }

    @Test
    fun `a confirmed change is stored when fewer tracks leave than agreed`() = runTest(dispatcher) {
        givenFolders("A", "B", "C")
        givenLibrary("A", "B", "B")
        val scope = viewModel()
        scope.propose(ScopeChange.Folders(folders("A", "C"), excluded = emptyList()))
        testScheduler.advanceUntilIdle()

        givenLibrary("A", "B")
        scope.confirm(backupFirst = false)
        testScheduler.advanceUntilIdle()

        assertEquals(folders("A", "C"), stored.value.scanFolders)
        assertNull(scope.pending.value)
    }

    @Test
    fun `a change confirmed during a scan stops it and is stored once it lets go`() = runTest(dispatcher) {
        val scanEnds = CompletableDeferred<Unit>()
        every { MediaScanWorker.cancelScan(any()) } answers { scanEnds.complete(Unit) }
        backgroundScope.launch { scopeLock.scanning { scanEnds.await() } }
        testScheduler.runCurrent()
        val scope = viewModel()

        scope.propose(ScopeChange.ScanHidden(enabled = true))
        testScheduler.advanceUntilIdle()

        assertEquals(true, stored.value.scanHiddenFolders)
        verify(exactly = 1) { MediaScanWorker.enqueueUserScan(any(), any(), any()) }
    }

    @Test
    fun `a proposal dismissed or left without its backup counts as refused, an applied one does not`() =
        runTest(dispatcher) {
            givenLibrary("A")
            coEvery { trackDao.getIdsOutsideDurationRange(any(), any()) } returns listOf(1L)
            coEvery { backups.writeBackup() } returns BackupResult.Failure
            val scope = viewModel()
            val change = ScopeChange.Duration(minSeconds = 30, maxMinutes = 0)

            scope.propose(change)
            testScheduler.advanceUntilIdle()
            scope.dismiss()
            assertEquals(1, scope.refusals.value)

            scope.propose(change)
            testScheduler.advanceUntilIdle()
            scope.confirm(backupFirst = true)
            testScheduler.advanceUntilIdle()
            assertEquals(2, scope.refusals.value)

            scope.propose(change)
            testScheduler.advanceUntilIdle()
            scope.confirm(backupFirst = false)
            testScheduler.advanceUntilIdle()
            assertEquals(2, scope.refusals.value)
            assertEquals(30, stored.value.minTrackDuration)
        }

    private fun folder(name: String) =
        listOf("", "storage", "emulated", "0", "Music", name).joinToString(File.separator)

    private fun folders(vararg names: String) = names.map(::folder)

    private fun givenFolders(vararg names: String) =
        stored.update { it.copy(scanMode = ScanMode.FOLDERS_ONLY, scanFolders = folders(*names)) }

    /** One track per folder name. */
    private fun givenLibrary(vararg folderNames: String) {
        coEvery { trackDao.getAllTrackPaths() } returns folderNames.mapIndexed { index, name ->
            TrackPath(index + 1L, folder(name) + File.separator + "$index.mp3")
        }
    }

    /** What a Wi-Fi rename of A to D leaves in the rows and the stored folder list. */
    private fun renameFirstFolder() {
        givenLibrary("D", "D", "B", "C")
        stored.update { it.copy(scanFolders = folders("D", "B", "C")) }
    }

    private companion object {
        const val COUNT_MS = 100L
    }
}
