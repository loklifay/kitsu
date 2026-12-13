package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.service.FileVersion
import dev.loklifay.kitsu.domain.service.WaveformCacheService
import dev.loklifay.kitsu.domain.service.WaveformPair
import dev.loklifay.kitsu.domain.service.trim.AudioTrimmer
import dev.loklifay.kitsu.domain.service.trim.TrimMode
import dev.loklifay.kitsu.domain.service.trim.TrimSupport
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** One editor is reused for every track: what it learns about a file applies only to that file, and only once known. */
@OptIn(ExperimentalCoroutinesApi::class)
class TrimEditorViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val support = mapOf(
        TRACK.filePath to CompletableDeferred<TrimSupport>(),
        NEXT_TRACK.filePath to CompletableDeferred<TrimSupport>(),
    )

    private val audioTrimmer = mockk<AudioTrimmer>(relaxed = true) {
        coEvery { supportFor(any()) } coAnswers { support.getValue(firstArg()).await() }
    }
    private val waveformCacheService = mockk<WaveformCacheService> {
        coEvery { cachedWaveform(any()) } returns null
        coEvery { getWaveformWithDetail(any(), any(), any()) } returns WaveformPair(coarse = null, detailed = null)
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
    fun `a file's support read after another track was opened leaves that track's editor alone`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.open(TRACK)
            testScheduler.advanceUntilIdle()
            viewModel.open(NEXT_TRACK)
            testScheduler.advanceUntilIdle()

            support.getValue(NEXT_TRACK.filePath).complete(TrimSupport(lossless = false, version = NEXT_VERSION))
            testScheduler.advanceUntilIdle()
            support.getValue(TRACK.filePath).complete(TrimSupport(lossless = true, version = VERSION))
            testScheduler.advanceUntilIdle()

            val state = viewModel.state.value
            assertEquals(NEXT_TRACK, state.track)
            assertFalse(state.lossless)
            assertEquals(TrimMode.COPY, state.mode)
            assertEquals(NEXT_VERSION, state.sourceVersion)
        }

    @Test
    fun `a save before the file's support is known does nothing`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.open(TRACK)

        viewModel.save()
        testScheduler.advanceUntilIdle()

        assertFalse(viewModel.state.value.saving)
        coVerify(exactly = 0) { audioTrimmer.trim(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a cut left outside the kept range can still be moved, and the length counts only what is kept`() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.open(TRACK.copy(duration = 60_000))
            viewModel.addCut()

            viewModel.commit(TrimHandle.Start, 40_000)
            viewModel.nudge(TrimHandle.CutStart(0), 100)
            viewModel.nudge(TrimHandle.CutEnd(0), -100)

            assertEquals(listOf(27_600L..32_400L), viewModel.state.value.cuts)
            assertEquals(20_000L, viewModel.state.value.keptMs)
            assertEquals(1, viewModel.state.value.pieces)

            repeat(3) { viewModel.undo() }
            viewModel.commit(TrimHandle.End, 20_000)
            viewModel.nudge(TrimHandle.CutEnd(0), -100)
            viewModel.nudge(TrimHandle.CutStart(0), 100)

            assertEquals(listOf(27_600L..32_400L), viewModel.state.value.cuts)
            assertEquals(20_000L, viewModel.state.value.keptMs)

            repeat(3) { viewModel.undo() }
            assertEquals(listOf(27_500L..32_500L), viewModel.state.value.cuts)
            assertEquals(55_000L, viewModel.state.value.keptMs)
        }

    @Test
    fun `overlapping cuts are counted once, and cuts over everything keep nothing`() {
        val whole = TrimEditorState(durationMs = 60_000, endMs = 60_000)

        val overlapping = whole.copy(cuts = listOf(10_000L..20_000L, 15_000L..25_000L))
        assertEquals(45_000L, overlapping.keptMs)
        assertEquals(2, overlapping.pieces)
        assertEquals(0L, whole.copy(cuts = listOf(0L..60_000L)).keptMs)
    }

    @Test
    fun `a share names the track and the version the editor opened`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.open(TRACK)
        support.getValue(TRACK.filePath).complete(TrimSupport(lossless = true, version = VERSION))
        testScheduler.advanceUntilIdle()

        viewModel.share()
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { audioTrimmer.renderForSharing(TRACK.id, TRACK.filePath, any(), VERSION) }
    }

    private fun viewModel() = TrimEditorViewModel(
        context = mockk(relaxed = true),
        audioTrimmer = audioTrimmer,
        waveformCacheService = waveformCacheService,
        hapticService = mockk(relaxed = true),
        trimmedLyrics = mockk(relaxed = true),
        consent = mockk(),
        playbackManager = mockk(relaxed = true),
        preferences = mockk(relaxed = true),
    )

    private companion object {
        val TRACK = Track(
            id = 1,
            title = "Track",
            artist = "Artist",
            duration = 180_000,
            filePath = "/music/1.mp3",
            fileName = "1.mp3",
            fileSize = 1024,
        )
        val NEXT_TRACK = TRACK.copy(id = 2, filePath = "/music/2.mp3", fileName = "2.mp3")
        val VERSION = FileVersion(length = 1024, lastModified = 1_000)
        val NEXT_VERSION = FileVersion(length = 2048, lastModified = 2_000)
    }
}
