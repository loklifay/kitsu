package dev.loklifay.kitsu.ui.viewmodels

import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.service.PlaybackManager
import dev.loklifay.kitsu.service.playback.AbLoop
import dev.loklifay.kitsu.service.playback.AbRepeatState
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A zone bookmark's bounds are its own track's: a menu opened before a skip must not loop the next one. */
class AbRepeatViewModelTest {

    private val playing = MutableStateFlow(PlaybackState(currentTrack = track(NEXT), durationMs = DURATION_MS))
    private val playbackManager = mockk<PlaybackManager>(relaxed = true) {
        every { playbackState } returns playing
    }
    private val loop = AbLoop()
    private val viewModel = AbRepeatViewModel(playbackManager, mockk(relaxed = true), loop)

    @Test
    fun `a zone of the track that played before leaves the loop alone`() {
        viewModel.loopRange(PREVIOUS, startMs = 10_000L, endMs = 20_000L)

        assertEquals(AbRepeatState(), loop.state.value)
    }

    @Test
    fun `a zone of the playing track loops it`() {
        viewModel.loopRange(NEXT, startMs = 10_000L, endMs = 20_000L)

        assertEquals(
            AbRepeatState(trackId = NEXT, pointAMs = 10_000L, pointBMs = 20_000L, isActive = true),
            loop.state.value,
        )
    }

    @Test
    fun `B set where A is widens the loop to its minimum`() {
        viewModel.setPointA(42_000L)
        viewModel.setPointB(42_000L)

        assertEquals(42_000L to 42_500L, loop.state.value.pointAMs to loop.state.value.pointBMs)
    }

    @Test
    fun `a loop set at the very end grows backwards`() {
        viewModel.setPointA(DURATION_MS)
        viewModel.setPointB(DURATION_MS)

        assertEquals(DURATION_MS - 500L to DURATION_MS, loop.state.value.pointAMs to loop.state.value.pointBMs)
    }

    @Test
    fun `B is not nudged past the end of the track`() {
        viewModel.loopRange(NEXT, startMs = 10_000L, endMs = DURATION_MS - 200L)

        viewModel.nudgeB(500L)

        assertEquals(DURATION_MS, loop.state.value.pointBMs)
    }

    @Test
    fun `a track shorter than the shortest loop is not looped`() {
        playing.value = PlaybackState(currentTrack = track(NEXT), durationMs = 300L)

        viewModel.setPointA(0L)
        viewModel.setPointB(200L)

        assertEquals(AbRepeatState(), loop.state.value)
    }

    @Test
    fun `a radio stream takes no points`() {
        playing.value = PlaybackState(currentTrack = track(0L))

        viewModel.setPointA(10_000L)

        assertEquals(AbRepeatState(), loop.state.value)
    }

    private fun track(id: Long) = Track(
        id = id,
        title = "Track $id",
        artist = "Artist",
        duration = 180_000L,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 0L,
    )

    private companion object {
        const val PREVIOUS = 1L
        const val NEXT = 2L
        const val DURATION_MS = 180_000L
    }
}
