package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.data.datastore.ScannerPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.WholeFile
import dev.loklifay.kitsu.data.scanner.LibraryScopeLock
import dev.loklifay.kitsu.data.scanner.MediaScanWorker
import dev.loklifay.kitsu.domain.service.LibraryScopeImpact
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * Turning cue sheets on or off replaces rows (an image by its sheet's tracks, or back), taking their
 * plays and playlist places along, so the switch is confirmed with the count it replaces.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CueScopeChangeTest {

    @TempDir
    lateinit var folder: File

    private val dispatcher = StandardTestDispatcher()
    private val trackDao = mockk<TrackDao>(relaxed = true)
    private val preferences = mockk<UserPreferencesRepository>(relaxed = true)

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { trackDao.getDurationBuckets(any()) } returns flowOf(emptyList())
        every { trackDao.getTrackCount() } returns flowOf(0)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(readCueSheets: Boolean): LibraryScopeViewModel {
        every { preferences.scannerPreferences } returns flowOf(ScannerPreferences(readCueSheets = readCueSheets))
        return LibraryScopeViewModel(
            preferencesRepository = preferences,
            trackDao = trackDao,
            folderDao = mockk(relaxed = true),
            localBackupService = mockk(relaxed = true),
            scopeImpact = LibraryScopeImpact(trackDao),
            scopeLock = LibraryScopeLock(),
            ioDispatcher = dispatcher,
            applicationScope = CoroutineScope(dispatcher),
            appContext = mockk(relaxed = true),
        )
    }

    @Test
    fun `turning sheets off waits for a confirmation that counts every sheet track`() = runTest(dispatcher) {
        coEvery { trackDao.getCueTrackIds() } returns (1L..12L).toList()
        val scope = viewModel(readCueSheets = true)

        scope.propose(ScopeChange.CueSheets(enabled = false))
        testScheduler.advanceUntilIdle()

        assertEquals(PendingScopeChange(ScopeChange.CueSheets(enabled = false), (1L..12L).toSet()), scope.pending.value)
        coVerify(exactly = 0) { preferences.updateLibraryScope(any()) }
    }

    @Test
    fun `turning sheets on counts the images a sheet would cut`() = runTest(dispatcher) {
        val image = File(folder, "album.flac").apply { writeText("not audio") }
        File(folder, "single.flac").writeText("not audio")
        File(folder, "album.cue").writeText(
            """
            FILE "album.flac" WAVE
              TRACK 01 AUDIO
                TITLE "One"
                INDEX 01 00:00:00
              TRACK 02 AUDIO
                TITLE "Two"
                INDEX 01 03:00:00
            """.trimIndent(),
        )
        coEvery { trackDao.getWholeFileLengths() } returns listOf(
            WholeFile(1, image.absolutePath, durationMs = 400_000L),
            WholeFile(2, File(folder, "single.flac").absolutePath, durationMs = 200_000L),
        )
        val scope = viewModel(readCueSheets = false)

        scope.propose(ScopeChange.CueSheets(enabled = true))
        testScheduler.advanceUntilIdle()

        assertEquals(1, scope.pending.value?.tracksLeaving)
    }

    @Test
    fun `a switch that replaces nothing is stored at once, with a full scan`() = runTest(dispatcher) {
        mockkObject(MediaScanWorker.Companion)
        every { MediaScanWorker.enqueueUserScan(any(), any(), any()) } just Runs
        coEvery { trackDao.getCueTrackIds() } returns emptyList()
        val scope = viewModel(readCueSheets = true)

        scope.propose(ScopeChange.CueSheets(enabled = false))
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) {
            preferences.updateLibraryScope(match { !it(ScannerPreferences(readCueSheets = true)).readCueSheets })
        }
        verify(exactly = 1) { MediaScanWorker.enqueueUserScan(any(), quick = false, forceUpdateMetadata = true) }
        unmockkObject(MediaScanWorker.Companion)
    }
}
