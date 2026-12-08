package dev.loklifay.kitsu.ui.viewmodels

import androidx.lifecycle.viewModelScope
import dev.loklifay.kitsu.domain.service.AppDataOperations
import dev.loklifay.kitsu.domain.service.ImportResult
import dev.loklifay.kitsu.domain.service.SettingsExportService
import io.mockk.coEvery
import io.mockk.mockk
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * An import stopped between its library write and its settings write leaves the two out of step; an export
 * stopped mid-write leaves a file that cannot be read back.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AppDataOperationScopeTest {

    private val dispatcher = StandardTestDispatcher()
    private val importGate = CompletableDeferred<Unit>()
    private val exportGate = CompletableDeferred<Unit>()
    private val imported = ImportResult.Success(
        prefsRestored = 1,
        playlistsRestored = 0,
        tracksRestored = 0,
        tracksMissing = 0,
    )
    private val settingsExportService = mockk<SettingsExportService> {
        coEvery { importFromStream(any()) } coAnswers {
            importGate.await()
            imported
        }
        coEvery { exportToStream(any()) } coAnswers {
            exportGate.await()
            true
        }
    }
    private lateinit var viewModel: AppDataViewModel

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = AppDataViewModel(
            waveformCacheService = mockk(relaxed = true),
            externalMediaResolver = mockk(relaxed = true),
            errorLoggingService = mockk(relaxed = true),
            settingsExportService = settingsExportService,
            localBackupService = mockk(),
            appDataReset = mockk(relaxed = true),
            appDataOperations = AppDataOperations(),
            applicationScope = CoroutineScope(dispatcher),
            audioEffectsService = mockk(relaxed = true),
            ioDispatcher = dispatcher,
        )
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `an import goes on after its screen is gone`() = runTest(dispatcher) {
        viewModel.importSettings({ "{}".byteInputStream() }, backupFirst = false)
        testScheduler.advanceUntilIdle()

        viewModel.viewModelScope.cancel()
        importGate.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals(imported, viewModel.importResult.value)
    }

    @Test
    fun `an export goes on after its screen is gone`() = runTest(dispatcher) {
        viewModel.exportSettings { ByteArrayOutputStream() }
        testScheduler.advanceUntilIdle()

        viewModel.viewModelScope.cancel()
        exportGate.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals(true, viewModel.exportResult.value)
    }
}
