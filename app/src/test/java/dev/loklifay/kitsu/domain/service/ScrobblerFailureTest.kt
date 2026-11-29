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
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test
import retrofit2.HttpException
import retrofit2.Response

/**
 * Only a listen that could not reach the server waits in the queue. One the server refused (a
 * revoked token above all) would fail the same way on every retry until the queue dropped it.
 */
class ScrobblerFailureTest {

    private val api = mockk<ListenBrainzApi>(relaxed = true)
    private val queue = mockk<ScrobbleQueueDao>(relaxed = true)
    private val prefs = mockk<UserPreferencesRepository> {
        every { integrationPreferences } returns
            flowOf(IntegrationPreferences(listenbrainzEnabled = true, listenbrainzToken = "token"))
    }
    private val network = mockk<NetworkService> { every { observeNetworkState() } returns emptyFlow() }

    private val scrobbler = ScrobblerService(
        listenBrainzApi = api,
        scrobbleQueueDao = queue,
        musicBrainzDao = mockk<TrackMusicBrainzDao>().also { coEvery { it.get(any()) } returns null },
        prefsRepo = prefs,
        networkService = network,
    )

    private val track = Track(
        id = 1,
        title = "Nightcall",
        artist = "Kavinsky",
        duration = 200_000L,
        filePath = "/music/nightcall.mp3",
        fileName = "nightcall.mp3",
        fileSize = 0L,
    )

    @Test
    fun `a listen that could not reach the server is queued`() {
        coEvery { api.submitListen(any(), match { it.isListen() }) } throws IOException("offline")

        scrobbler.onTrackStarted(track)
        scrobbler.onTrackHeard()

        coVerify(timeout = TIMEOUT_MS, exactly = 1) { queue.insert(any()) }
    }

    @Test
    fun `a listen refused for its token is not queued`() {
        coEvery { api.submitListen(any(), match { it.isListen() }) } throws unauthorized()

        scrobbler.onTrackStarted(track)
        scrobbler.onTrackHeard()

        coVerify(timeout = TIMEOUT_MS, exactly = 2) { api.submitListen(any(), any()) }
        // A queued listen would be inserted right after the refused call returns.
        Thread.sleep(SETTLE_MS)
        coVerify(exactly = 0) { queue.insert(any()) }
    }

    /** A full reset empties the database; a request still in flight must not write its listen back after it. */
    @Test
    fun `a listen still in flight at a reset is not queued once it fails`() = runBlocking {
        val sending = CompletableDeferred<Unit>()
        coEvery { api.submitListen(any(), match { it.isListen() }) } coAnswers {
            sending.complete(Unit)
            delay(SETTLE_MS)
            throw IOException("offline")
        }
        scrobbler.onTrackStarted(track)
        scrobbler.onTrackHeard()
        withTimeout(TIMEOUT_MS) { sending.await() }

        scrobbler.forgetPending()
        delay(SETTLE_MS * 2)

        coVerify(exactly = 0) { queue.insert(any()) }
    }

    @Test
    fun `a listen heard after a reset is still submitted`() = runBlocking {
        scrobbler.forgetPending()

        scrobbler.onTrackStarted(track)
        scrobbler.onTrackHeard()

        coVerify(timeout = TIMEOUT_MS, exactly = 1) { api.submitListen(any(), match { it.isListen() }) }
    }

    private fun ListenBrainzSubmission.isListen() = listenType == "single"

    private fun unauthorized() = HttpException(Response.error<Unit>(HTTP_UNAUTHORIZED, "".toResponseBody()))

    private companion object {
        const val TIMEOUT_MS = 5_000L
        const val SETTLE_MS = 300L
        const val HTTP_UNAUTHORIZED = 401
    }
}
