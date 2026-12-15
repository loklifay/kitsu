package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.IntegrationPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.ScrobbleQueueDao
import dev.loklifay.kitsu.data.local.dao.TrackMusicBrainzDao
import dev.loklifay.kitsu.data.local.entity.ScrobbleQueueEntity
import dev.loklifay.kitsu.data.local.entity.TrackMusicBrainzEntity
import dev.loklifay.kitsu.data.remote.api.ListenBrainzApi
import dev.loklifay.kitsu.data.remote.api.ListenBrainzSubmission
import dev.loklifay.kitsu.domain.model.Track
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A listen carries the file's MusicBrainz ids so ListenBrainz links the exact recording, and a listen
 * queued offline keeps them for the retry.
 */
class ScrobblerMusicBrainzTest {

    private val api = mockk<ListenBrainzApi>(relaxed = true)
    private val pending = CopyOnWriteArrayList<ScrobbleQueueEntity>()
    private val queueIds = AtomicLong()
    private val queue = mockk<ScrobbleQueueDao> {
        coEvery { insert(any()) } answers {
            pending += firstArg<ScrobbleQueueEntity>().copy(id = queueIds.incrementAndGet())
        }
        coEvery { getPending(any()) } answers { pending.take(firstArg()) }
        coEvery { delete(any()) } answers { pending.removeAll { it.id == firstArg<Long>() } }
    }
    private val prefs = mockk<UserPreferencesRepository> {
        every { integrationPreferences } returns
            flowOf(IntegrationPreferences(listenbrainzEnabled = true, listenbrainzToken = "token"))
    }
    private val network = mockk<NetworkService> { every { observeNetworkState() } returns emptyFlow() }
    private val ids = TrackMusicBrainzEntity(
        trackId = 1,
        recordingId = RECORDING,
        releaseTrackId = null,
        releaseId = RELEASE,
        releaseGroupId = null,
        artistIds = "$ARTIST;$GUEST",
        albumArtistIds = null,
        workIds = null,
    )

    private val scrobbler = ScrobblerService(
        listenBrainzApi = api,
        scrobbleQueueDao = queue,
        musicBrainzDao = mockk<TrackMusicBrainzDao>().also { coEvery { it.get(1) } returns ids },
        prefsRepo = prefs,
        networkService = network,
    )

    private val track = Track(
        id = 1,
        title = "Nightcall",
        artist = "Kavinsky feat. Lovefoxxx",
        duration = 200_000L,
        filePath = "/music/nightcall.mp3",
        fileName = "nightcall.mp3",
        fileSize = 0L,
    )

    @Test
    fun `a listen carries the MusicBrainz ids the library holds for the track`() {
        val submitted = mutableListOf<ListenBrainzSubmission>()
        coEvery { api.submitListen(any(), capture(submitted)) } returns mockk(relaxed = true)

        scrobbler.onTrackStarted(track, STARTED_AT_MS)
        scrobbler.onTrackHeard(STARTED_AT_MS)

        coVerify(timeout = TIMEOUT_MS, exactly = 2) { api.submitListen(any(), any()) }
        val info = submitted.single { it.listenType == "single" }.payload.single().trackMetadata.additionalInfo
        assertEquals(RECORDING, info?.recordingMbid)
        assertEquals(RELEASE, info?.releaseMbid)
        assertEquals(listOf(ARTIST, GUEST), info?.artistMbids)
        assertEquals(null, info?.workMbids)
    }

    @Test
    fun `a listen queued while offline keeps its ids for the retry`() {
        coEvery { api.submitListen(any(), match { it.listenType == "single" }) } throws IOException("offline")
        val queued = slot<ScrobbleQueueEntity>()

        scrobbler.onTrackStarted(track, STARTED_AT_MS)
        scrobbler.onTrackHeard(STARTED_AT_MS)

        coVerify(timeout = TIMEOUT_MS, exactly = 1) { queue.insert(capture(queued)) }
        assertEquals(RECORDING, queued.captured.recordingMbid)
        assertEquals("$ARTIST;$GUEST", queued.captured.artistMbids)
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
        const val STARTED_AT_MS = 1_700_000_000_000L
        const val RECORDING = "b1c2f6d9-1f6d-4b6a-9b0c-6a1e8c1d4e7f"
        const val RELEASE = "0f3c1a9e-5d2b-4c8a-8e7f-2b9d6c4a1e3b"
        const val ARTIST = "4e1a2b3c-6d7e-4f80-9a1b-2c3d4e5f6a7b"
        const val GUEST = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d"
    }
}
