package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.IntegrationPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.ScrobbleQueueDao
import dev.loklifay.kitsu.data.local.dao.TrackMusicBrainzDao
import dev.loklifay.kitsu.data.remote.api.ListenBrainzApi
import dev.loklifay.kitsu.data.remote.api.ListenBrainzSubmission
import dev.loklifay.kitsu.domain.model.Track
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A missing artist tag is an empty string and ListenBrainz rejects a listen without an artist, so such
 * a track is never submitted, not even under the interface's "Unknown artist" label.
 */
class ScrobblerArtistTest {

    private val api = mockk<ListenBrainzApi>(relaxed = true)
    private val prefs = mockk<UserPreferencesRepository> {
        every { integrationPreferences } returns
            flowOf(IntegrationPreferences(listenbrainzEnabled = true, listenbrainzToken = "token"))
    }
    private val network = mockk<NetworkService> { every { observeNetworkState() } returns emptyFlow() }
    private val queue = mockk<ScrobbleQueueDao>(relaxed = true)

    private val scrobbler = ScrobblerService(
        listenBrainzApi = api,
        scrobbleQueueDao = queue,
        musicBrainzDao = mockk<TrackMusicBrainzDao>().also { coEvery { it.get(any()) } returns null },
        prefsRepo = prefs,
        networkService = network,
    )

    private fun track(artist: String) = Track(
        id = 1,
        title = "Nightcall",
        artist = artist,
        duration = 200_000L,
        filePath = "/music/nightcall.mp3",
        fileName = "nightcall.mp3",
        fileSize = 0L,
    )

    @Test
    fun `a track without an artist tag is not submitted`() {
        val submitted = slot<ListenBrainzSubmission>()

        scrobbler.onTrackStarted(track(""), STARTED_AT_MS)
        scrobbler.onTrackHeard(STARTED_AT_MS)
        // The next track is the barrier: once its "playing now" arrives, the blank one had its turn.
        scrobbler.onTrackStarted(track("Kavinsky"), STARTED_AT_MS)

        // Captured from the recorded call: a slot filled by the stub's answer may still be empty when
        // the verification already sees the call.
        coVerify(timeout = TIMEOUT_MS, exactly = 1) { api.submitListen(any(), capture(submitted)) }
        assertEquals("Kavinsky", submitted.captured.payload.first().trackMetadata.artistName)
        coVerify(exactly = 0) { queue.insert(any()) }
    }
}

private const val TIMEOUT_MS = 5_000L
private const val STARTED_AT_MS = 1_700_000_000_000L
