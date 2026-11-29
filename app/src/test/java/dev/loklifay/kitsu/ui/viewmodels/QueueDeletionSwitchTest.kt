package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.domain.service.DeletionKind
import dev.loklifay.kitsu.domain.service.PendingDeletions
import dev.loklifay.kitsu.service.PlaybackManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Deleting the playing queue hands the active id on before the delete returns, so the switch is decided first. */
@OptIn(ExperimentalCoroutinesApi::class)
class QueueDeletionSwitchTest {

    private val dispatcher = StandardTestDispatcher()
    private var activeId = DELETED
    private val queues = mockk<QueueRepository>(relaxed = true) {
        every { observeActiveQueueId() } returns MutableStateFlow(DELETED)
        coEvery { activeQueueId() } answers { activeId }
    }
    private val playbackManager = mockk<PlaybackManager>(relaxed = true)
    private val pendingDeletions = mockk<PendingDeletions> {
        coEvery { delete(DeletionKind.QUEUE, DELETED) } answers {
            activeId = FALLBACK
            mockk(relaxed = true)
        }
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `the player follows the active queue away from the one deleted`() = runTest(dispatcher) {
        val viewModel = QueuesViewModel(queues, playbackManager, pendingDeletions, mockk(relaxed = true))

        viewModel.delete(DELETED, onRefused = {}, onDeleted = {})
        testScheduler.advanceUntilIdle()

        verify { playbackManager.queue.switchQueue(FALLBACK) }
    }

    private companion object {
        const val DELETED = 1L
        const val FALLBACK = 2L
    }
}
