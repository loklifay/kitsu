package dev.loklifay.kitsu.ui.viewmodels

import android.net.Uri
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.BatchTagEditResult
import dev.loklifay.kitsu.domain.service.TagEditorService
import dev.loklifay.kitsu.domain.service.TrackMetadataUpdate
import dev.loklifay.kitsu.ui.ConsentKind
import dev.loklifay.kitsu.ui.ConsentOutcome
import dev.loklifay.kitsu.ui.MediaStoreConsent
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BatchTagEditorViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val updates = TrackMetadataUpdate(artist = "One Artist")
    private val uris = listOf(mockk<Uri>())
    private val service = mockk<TagEditorService> {
        coEvery { batchUpdate(listOf(1L), updates) } returns BatchTagEditResult.NeedsConsent(uris)
    }
    private val consent = mockk<MediaStoreConsent>()
    private val track = mockk<Track>(relaxed = true) { every { id } returns 1L }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `files still refused after consent are reported as not updated`() = runTest(dispatcher) {
        coEvery { consent.ask(ConsentKind.WRITE, uris, any()) } returns ConsentOutcome(listOf(uris), refused = false)
        val editor = BatchTagEditorViewModel(service, consent)

        editor.apply(listOf(track), updates)
        testScheduler.advanceUntilIdle()

        assertEquals(BatchTagEditResult.Applied(succeeded = 0, total = 1), editor.result.value)
        assertFalse(editor.running.value)
    }

    @Test
    fun `a refused consent replays nothing and keeps the sheet open`() = runTest(dispatcher) {
        coEvery { consent.ask(ConsentKind.WRITE, uris, any()) } returns ConsentOutcome(emptyList(), refused = true)
        val editor = BatchTagEditorViewModel(service, consent)

        editor.apply(listOf(track), updates)
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { service.batchUpdate(any(), any()) }
        assertNull(editor.result.value)
        assertFalse(editor.running.value)
    }
}
