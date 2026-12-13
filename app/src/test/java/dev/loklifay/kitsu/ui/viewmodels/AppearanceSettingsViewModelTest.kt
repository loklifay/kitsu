package dev.loklifay.kitsu.ui.viewmodels

import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.viewModelScope
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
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
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** The reset's undo toast outlives the appearance screen, and it may only offer what the reset really took. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppearanceSettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val before = mockk<Preferences>()
    private val preferences = mockk<UserPreferencesRepository>(relaxed = true) {
        coEvery { resetPreferences(PreferenceKeys.APPEARANCE_RESET) } returns before
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(applicationScope: CoroutineScope) = AppearanceSettingsViewModel(
        preferencesRepository = preferences,
        appIconManager = mockk(relaxed = true),
        applicationScope = applicationScope,
    )

    @Test
    fun `an undo after leaving the screen brings the appearance back`() = runTest(dispatcher) {
        val appearance = viewModel(backgroundScope)
        var undo: (() -> Unit)? = null

        appearance.resetAppearance { undo = it }
        testScheduler.runCurrent()
        appearance.viewModelScope.cancel()
        checkNotNull(undo).invoke()
        testScheduler.runCurrent()

        coVerify(exactly = 1) { preferences.restorePreferences(PreferenceKeys.APPEARANCE_RESET, before) }
    }

    @Test
    fun `the undo is offered only once the reset is stored`() = runTest(dispatcher) {
        val stored = CompletableDeferred<Preferences>()
        coEvery { preferences.resetPreferences(PreferenceKeys.APPEARANCE_RESET) } coAnswers { stored.await() }
        val appearance = viewModel(backgroundScope)
        var undo: (() -> Unit)? = null

        appearance.resetAppearance { undo = it }
        testScheduler.runCurrent()
        assertNull(undo)

        stored.complete(before)
        testScheduler.runCurrent()
        assertNotNull(undo)
    }
}
