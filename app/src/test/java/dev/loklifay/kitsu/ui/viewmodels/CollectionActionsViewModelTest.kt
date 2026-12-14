package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.service.PlaybackQueueController
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import java.io.IOException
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

/** A collection with no tracks says so; a load that failed is only logged. */
@OptIn(ExperimentalCoroutinesApi::class)
class CollectionActionsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val queue = mockk<PlaybackQueueController>(relaxed = true)
    private val playback = mockk<PlaybackManager> { every { queue } returns this@CollectionActionsViewModelTest.queue }
    private val actions by lazy { CollectionActionsViewModel(playback) }
    private var empty = 0

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `queueing an empty collection reports it`() = runTest(dispatcher) {
        val load = slot<suspend () -> LongArray>()
        every { queue.insertions.queueLoadedIds(any(), any(), any(), capture(load)) } just Runs

        actions.performOnIds(CollectionAction.ADD_TO_QUEUE, PlaybackSource.Library, { LongArray(0) }, { _, _, _ -> }) {
            empty++
        }

        assertEquals(0, load.captured().size)
        assertEquals(1, empty)
    }

    @Test
    fun `playing an empty collection reports it`() = runTest(dispatcher) {
        val load = slot<suspend () -> List<Track>>()
        every { queue.playLoaded(any(), any(), capture(load)) } just Runs

        actions.perform(CollectionAction.PLAY, PlaybackSource.Library, { emptyList() }, { _, _, _ -> }) { empty++ }
        load.captured()

        assertEquals(1, empty)
    }

    @Test
    fun `a collection that failed to load is not reported empty`() = runTest(dispatcher) {
        val load = slot<suspend () -> LongArray>()
        every { queue.insertions.queueLoadedIds(any(), any(), any(), capture(load)) } just Runs

        actions.performOnIds(
            CollectionAction.PLAY_NEXT,
            PlaybackSource.Library,
            { throw IOException("gone") },
            { _, _, _ -> },
        ) { empty++ }

        assertEquals(0, load.captured().size)
        assertEquals(0, empty)
    }
}
