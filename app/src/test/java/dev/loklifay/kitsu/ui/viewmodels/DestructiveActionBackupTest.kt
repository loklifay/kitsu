package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.service.AppDataOperations
import dev.loklifay.kitsu.domain.service.AppDataReset
import dev.loklifay.kitsu.domain.service.BackupResult
import dev.loklifay.kitsu.domain.service.ErrorLoggingService
import dev.loklifay.kitsu.domain.service.LocalBackupService
import dev.loklifay.kitsu.domain.service.SettingsExportService
import dev.loklifay.kitsu.domain.service.WaveformCacheService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * The offer is only worth having if a failed copy stops the wipe: the whole point of the backup is
 * the data that the action is about to destroy.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DestructiveActionBackupTest {

    private val waveformCacheService = mockk<WaveformCacheService>(relaxed = true)
    private val localBackupService = mockk<LocalBackupService>()
    private val appDataReset = mockk<AppDataReset>(relaxed = true)
    private lateinit var viewModel: AppDataViewModel

    @BeforeEach
    fun setUp() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        viewModel = AppDataViewModel(
            waveformCacheService = waveformCacheService,
            externalMediaResolver = mockk(relaxed = true),
            errorLoggingService = mockk<ErrorLoggingService>(relaxed = true),
            settingsExportService = mockk<SettingsExportService>(relaxed = true),
            localBackupService = localBackupService,
            appDataReset = appDataReset,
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
    fun `a refused backup leaves the data alone`() = runTest {
        coEvery { localBackupService.writeBackup() } returns BackupResult.Failure

        viewModel.clearAllData(backupFirst = true)
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 0) { appDataReset.resetAll() }
        assertEquals(BackupResult.Failure, viewModel.backupResult.value)
    }

    @Test
    fun `a backup too large to restore from leaves the data alone and says why`() = runTest {
        coEvery { localBackupService.writeBackup() } returns BackupResult.TooLarge

        viewModel.clearAllData(backupFirst = true)
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 0) { appDataReset.resetAll() }
        assertEquals(BackupResult.TooLarge, viewModel.backupResult.value)
    }

    @Test
    fun `a written backup lets the wipe through and reports where it went`() = runTest {
        coEvery { localBackupService.writeBackup() } returns BackupResult.Success(LOCATION)

        viewModel.clearAllData(backupFirst = true)
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { appDataReset.resetAll() }
        assertEquals(BackupResult.Success(LOCATION), viewModel.backupResult.value)
    }

    @Test
    fun `declining the offer skips the backup entirely`() = runTest {
        viewModel.clearAllPreferences(backupFirst = false)
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 0) { localBackupService.writeBackup() }
        coVerify(exactly = 1) { appDataReset.resetPreferences() }
    }

    @Test
    fun `clearing the cache keeps the covers the library points at`() = runTest {
        viewModel.clearCache()
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { waveformCacheService.clearCache() }
        coVerify(exactly = 0) { appDataReset.resetAll() }
    }

    private companion object {
        const val LOCATION = "Documents/Kitsu/kitsu-20260822-004100.ks"
    }
}
