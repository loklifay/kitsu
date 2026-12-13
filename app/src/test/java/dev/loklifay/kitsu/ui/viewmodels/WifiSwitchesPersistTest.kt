package dev.loklifay.kitsu.ui.viewmodels

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WifiSwitchesPersistTest {

    private val dispatcher = StandardTestDispatcher()
    private val storedPin = MutableStateFlow("")
    private val storedSwitches = listOf(
        PreferenceKeys.WIFI_FULL_ACCESS,
        PreferenceKeys.WIFI_FOLDER_EDITS,
        PreferenceKeys.WIFI_API,
    ).associateWith { MutableStateFlow(false) }
    private val preferences = mockk<UserPreferencesRepository>(relaxed = true) {
        every { preferenceFlow(PreferenceKeys.WIFI_TRANSFER_PIN, "") } returns storedPin
        coEvery { updatePreference(PreferenceKeys.WIFI_TRANSFER_PIN, any()) } answers { storedPin.value = secondArg() }
        storedSwitches.forEach { (key, stored) ->
            every { preferenceFlow(key, false) } returns stored
            coEvery { updatePreference(key, any()) } answers { stored.value = secondArg() }
        }
    }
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
        storedSwitches.values.forEach { it.value = true }

        val viewModel = viewModel()
        testScheduler.advanceUntilIdle()

        assertTrue(viewModel.fullAccess.value)
        assertTrue(viewModel.folderEdits.value)
        assertTrue(viewModel.api.value)
    }

    @Test
    fun `flipping a switch stores it`() = runTest(dispatcher) {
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

    @Test
    fun `a reset empties the card and the next start opens nothing it showed before`() = runTest(dispatcher) {
        storedPin.value = "1234"
        storedSwitches.values.forEach { it.value = true }
        val viewModel = viewModel()
        testScheduler.advanceUntilIdle()
        assertEquals("1234", viewModel.pin.text.toString())

        reset()
        testScheduler.advanceUntilIdle()
        viewModel.startServer()
        testScheduler.advanceUntilIdle()

        assertEquals("", viewModel.pin.text.toString())
        assertEquals("", storedPin.value)
        coVerify { service.startServer(fullAccess = false, pin = "", folderEdits = false, api = false) }
    }

    @Test
    fun `a PIN still being typed survives a reset`() = runTest(dispatcher) {
        storedPin.value = "1234"
        val viewModel = viewModel()
        testScheduler.advanceUntilIdle()
        viewModel.pin.setTextAndPlaceCursorAtEnd("56")

        reset()
        testScheduler.advanceUntilIdle()

        assertEquals("56", viewModel.pin.text.toString())
    }

    private fun reset() {
        storedPin.value = ""
        storedSwitches.values.forEach { it.value = false }
    }
}
