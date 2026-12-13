package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.service.WifiTransferService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Full access, folder edits and the public API survive an app restart. */
@OptIn(ExperimentalCoroutinesApi::class)
class WifiSwitchesPersistTest {

    private val dispatcher = StandardTestDispatcher()
    private val preferences = mockk<UserPreferencesRepository>(relaxed = true)
    private val service = mockk<WifiTransferService>(relaxed = true) {
        every { serverState } returns MutableStateFlow(mockk(relaxed = true))
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel() = WifiTransferViewModel(
        wifiTransferService = service,
        wifiFileOperations = mockk(relaxed = true),
        apiTokens = mockk(relaxed = true),
        apiActivity = mockk(relaxed = true),
        userPreferencesRepository = preferences,
        ioDispatcher = dispatcher,
    )

    @Test
    fun `the switches come back as they were left`() = runTest(dispatcher) {
        coEvery { preferences.readPreference(PreferenceKeys.WIFI_TRANSFER_PIN, "") } returns ""
        coEvery { preferences.readPreference(PreferenceKeys.WIFI_FULL_ACCESS, false) } returns true
        coEvery { preferences.readPreference(PreferenceKeys.WIFI_FOLDER_EDITS, false) } returns true
        coEvery { preferences.readPreference(PreferenceKeys.WIFI_API, false) } returns true

        val viewModel = viewModel()
        testScheduler.advanceUntilIdle()

        assertTrue(viewModel.fullAccess.value)
        assertTrue(viewModel.folderEdits.value)
        assertTrue(viewModel.api.value)
    }

    @Test
    fun `flipping a switch stores it`() = runTest(dispatcher) {
        coEvery { preferences.readPreference(PreferenceKeys.WIFI_TRANSFER_PIN, "") } returns ""
        coEvery { preferences.readPreference(PreferenceKeys.WIFI_FULL_ACCESS, false) } returns false
        coEvery { preferences.readPreference(PreferenceKeys.WIFI_FOLDER_EDITS, false) } returns false
        coEvery { preferences.readPreference(PreferenceKeys.WIFI_API, false) } returns false
        val viewModel = viewModel()
        testScheduler.advanceUntilIdle()

        viewModel.setFullAccess(true)
        viewModel.setFolderEdits(true)
        viewModel.setApi(true)
        testScheduler.advanceUntilIdle()

        coVerify { preferences.updatePreference(PreferenceKeys.WIFI_FULL_ACCESS, true) }
        coVerify { preferences.updatePreference(PreferenceKeys.WIFI_FOLDER_EDITS, true) }
        coVerify { preferences.updatePreference(PreferenceKeys.WIFI_API, true) }
    }
}
