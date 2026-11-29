package dev.loklifay.kitsu.ui

import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.PlaybackStatus
import dev.loklifay.kitsu.domain.model.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Autoplay on a cold start waits out its delay, and gives way to whatever the user did in the meantime. */
@OptIn(ExperimentalCoroutinesApi::class)
class StartupAutoPlayTest {

    private val restored = PlaybackState(playbackStatus = PlaybackStatus.PAUSED, currentTrack = track(1))
    private val playback = MutableStateFlow(restored)
    private var plays = 0

    @Test
    fun `an untouched player starts once the delay is over`() = runTest {
        launch { autoPlayAfter(DELAY_MS, playback) { plays++ } }

        advanceTimeBy(DELAY_MS - 1)
        assertEquals(0, plays)
        advanceUntilIdle()

        assertEquals(1, plays)
    }

    @Test
    fun `a pause pressed during the delay is not overridden`() = runTest {
        launch { autoPlayAfter(DELAY_MS, playback) { plays++ } }

        advanceTimeBy(1_000L)
        playback.value = restored.copy(playbackStatus = PlaybackStatus.PLAYING)
        advanceTimeBy(1_000L)
        playback.value = restored
        advanceUntilIdle()

        assertEquals(0, plays)
    }

    @Test
    fun `another track picked during the delay is left paused`() = runTest {
        launch { autoPlayAfter(DELAY_MS, playback) { plays++ } }

        advanceTimeBy(1_000L)
        playback.value = restored.copy(currentTrack = track(2))
        advanceUntilIdle()

        assertEquals(0, plays)
    }

    @Test
    fun `a seek during the delay still lets it start`() = runTest {
        launch { autoPlayAfter(DELAY_MS, playback) { plays++ } }

        advanceTimeBy(1_000L)
        playback.value = restored.copy(positionMs = 60_000L)
        advanceUntilIdle()

        assertEquals(1, plays)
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
        const val DELAY_MS = 3_000L
    }
}
