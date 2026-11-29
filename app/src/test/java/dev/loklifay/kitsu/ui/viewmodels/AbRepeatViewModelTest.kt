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

    private val playing = MutableStateFlow(PlaybackState(currentTrack = track(NEXT)))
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
    }
}
