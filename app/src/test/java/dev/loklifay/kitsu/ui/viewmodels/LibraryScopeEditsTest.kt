package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackPath
import dev.loklifay.kitsu.data.scanner.MediaScanWorker
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryScopeEditsTest {

    private val dispatcher = StandardTestDispatcher()
    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val stored = MutableStateFlow(ScannerPreferences(scanMode = "all", scanHiddenFolders = false))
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
        localBackupService = mockk(relaxed = true),
        ioDispatcher = dispatcher,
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

        assertEquals(PendingScopeChange(ScopeChange.HiddenPatterns(listOf("live")), 1), scope.pending.value)
    }

    private companion object {
        const val COUNT_MS = 100L
    }
}
