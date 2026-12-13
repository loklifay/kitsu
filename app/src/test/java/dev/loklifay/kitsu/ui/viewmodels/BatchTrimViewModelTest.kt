package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.service.trim.TrimMode
import dev.loklifay.kitsu.domain.service.trim.TrimWorker
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BatchTrimViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val viewModel by lazy {
        BatchTrimViewModel(
            context = mockk(relaxed = true),
            trackRepository = mockk { coEvery { getByIds(any()) } returns emptyList() },
            waveformCacheService = mockk(),
            consent = mockk(),
            playbackManager = mockk(relaxed = true),
            preferences = mockk(relaxed = true),
        )
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        mockkObject(TrimWorker.Companion)
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(TrimWorker.Companion)
        Dispatchers.resetMain()
    }

    @Test
    fun `a second start during the hand-over, or before the sheet has closed, starts nothing`() = runTest(dispatcher) {
        val handOver = CompletableDeferred<Boolean>()
        coEvery { TrimWorker.enqueue(any(), any(), any(), any(), any()) } coAnswers { handOver.await() }
        viewModel.load(TRACK_IDS)

        start()
        assertTrue(viewModel.submitting.value)
        testScheduler.runCurrent()
        start()
        handOver.complete(true)
        testScheduler.advanceUntilIdle()
        start()
        testScheduler.advanceUntilIdle()

        assertStarts(1)
        assertFalse(viewModel.submitting.value)

        viewModel.load(TRACK_IDS)
        start()
        testScheduler.advanceUntilIdle()
        assertStarts(2)
    }

    @Test
    fun `a batch that could not be handed over can be started again`() = runTest(dispatcher) {
        coEvery { TrimWorker.enqueue(any(), any(), any(), any(), any()) } returns false

        repeat(2) {
            start()
            testScheduler.advanceUntilIdle()
        }

        assertStarts(2)
    }

    private fun start() = viewModel.start(TRACK_IDS, headMs = 5_000, tailMs = 0, mode = TrimMode.COPY)

    private fun assertStarts(count: Int) =
        coVerify(exactly = count) { TrimWorker.enqueue(any(), TRACK_IDS, 5_000, 0, TrimMode.COPY) }

    private companion object {
        val TRACK_IDS = listOf(1L, 2L)
    }
}
