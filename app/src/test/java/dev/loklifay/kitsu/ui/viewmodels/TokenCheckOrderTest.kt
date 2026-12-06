package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.service.ScrobblerService
import dev.loklifay.kitsu.domain.service.TokenValidation
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
class TokenCheckOrderTest {

    private val dispatcher = StandardTestDispatcher()
    private val preferences = mockk<UserPreferencesRepository>(relaxed = true)
    private val firstAnswer = CompletableDeferred<TokenValidation>()
    private val tokenRejected = MutableStateFlow(false)
    private val queuedListens = MutableStateFlow(0)
    private val scrobbler = mockk<ScrobblerService> {
        coEvery { validateListenBrainzToken("old") } coAnswers { firstAnswer.await() }
        coEvery { validateListenBrainzToken("new") } returns TokenValidation.Rejected
        every { tokenRejected } returns this@TokenCheckOrderTest.tokenRejected
        every { queuedListens() } returns this@TokenCheckOrderTest.queuedListens
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** The field stays editable while a token is checked, so an older answer can arrive after a newer question. */
    @Test
    fun `a late answer for the previous token neither stores it nor reports on it`() = runTest(dispatcher) {
        val viewModel = IntegrationsViewModel(preferences, scrobbler, mockk(relaxed = true), mockk(relaxed = true))

        viewModel.saveListenBrainzToken("old")
        testScheduler.runCurrent()
        viewModel.saveListenBrainzToken("new")
        testScheduler.runCurrent()
        firstAnswer.complete(TokenValidation.Valid("someone"))
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 0) { preferences.updatePreference(PreferenceKeys.LISTENBRAINZ_TOKEN, any()) }
        assertEquals(TokenCheck.Invalid, viewModel.listenBrainzCheck.value)
    }

    @Test
    fun `a refused token shows the queue as it grows and hides it once the token is accepted`() = runTest(dispatcher) {
        val viewModel = IntegrationsViewModel(preferences, scrobbler, mockk(relaxed = true), mockk(relaxed = true))
        backgroundScope.launch { viewModel.listenBrainzRejectedQueue.collect {} }
        queuedListens.value = 2
        testScheduler.runCurrent()
        assertNull(viewModel.listenBrainzRejectedQueue.value)

        tokenRejected.value = true
        testScheduler.runCurrent()
        assertEquals(2, viewModel.listenBrainzRejectedQueue.value)

        queuedListens.value = 3
        testScheduler.runCurrent()
        assertEquals(3, viewModel.listenBrainzRejectedQueue.value)

        tokenRejected.value = false
        testScheduler.runCurrent()
        assertNull(viewModel.listenBrainzRejectedQueue.value)
    }
}
