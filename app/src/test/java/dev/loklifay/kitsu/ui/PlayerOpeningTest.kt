package dev.loklifay.kitsu.ui

import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.ui.navigation.PlayerRequest
import dev.loklifay.kitsu.ui.navigation.PlayerRequests
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerOpeningTest {

    private val playback = MutableStateFlow(PlaybackState())
    private val opened = mutableListOf<PlayerRequest>()

    @AfterEach
    fun tearDown() = PlayerRequests.consume()

    @Test
    fun `a request made before the queue is restored opens once it is`() = runTest {
        PlayerRequests.request(PlayerRequest.QUEUE)
        listen()

        advanceTimeBy(1_000L)
        assertEquals(emptyList<PlayerRequest>(), opened)
        playback.value = restored
        runCurrent()
        playback.value = PlaybackState()
        playback.value = restored
        runCurrent()

        assertEquals(listOf(PlayerRequest.QUEUE), opened)
        assertEquals(emptyList<PlayerRequest>(), PlayerRequests.requests.replayCache)
    }

    @Test
    fun `with a track in the player a request opens at once`() = runTest {
        playback.value = restored
        listen()

        PlayerRequests.request(PlayerRequest.PLAYER)
        runCurrent()

        assertEquals(listOf(PlayerRequest.PLAYER), opened)
    }

    @Test
    fun `a later request replaces the one still waiting`() = runTest {
        listen()
        PlayerRequests.request(PlayerRequest.QUEUE)
        runCurrent()
        PlayerRequests.request(PlayerRequest.PLAYER)
        runCurrent()

        playback.value = restored
        runCurrent()

        assertEquals(listOf(PlayerRequest.PLAYER), opened)
    }

    @Test
    fun `a track started long after an empty queue does not open the player`() = runTest {
        listen()
        PlayerRequests.request(PlayerRequest.PLAYER)

        advanceTimeBy(STARTUP_QUEUE_WAIT_MS + 1)
        playback.value = restored
        runCurrent()

        assertEquals(emptyList<PlayerRequest>(), opened)
        assertEquals(emptyList<PlayerRequest>(), PlayerRequests.requests.replayCache)
    }

    private fun TestScope.listen() {
        backgroundScope.launch { openRequestedPlayer(playback) { opened += it } }
        runCurrent()
    }

    private companion object {
        val restored = PlaybackState(
            currentTrack = Track(
                id = 1,
                title = "Track 1",
                artist = "Artist",
                duration = 180_000L,
                filePath = "/music/1.mp3",
                fileName = "1.mp3",
                fileSize = 0L,
            ),
        )
    }
}
