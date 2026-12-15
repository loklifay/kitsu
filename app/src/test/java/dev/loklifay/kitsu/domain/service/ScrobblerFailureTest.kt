package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.IntegrationPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.ScrobbleQueueDao
import dev.loklifay.kitsu.data.local.dao.TrackMusicBrainzDao
import dev.loklifay.kitsu.data.local.entity.ScrobbleQueueEntity
import dev.loklifay.kitsu.data.remote.api.ListenBrainzApi
import dev.loklifay.kitsu.data.remote.api.ListenBrainzSubmission
import dev.loklifay.kitsu.domain.model.Track
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import retrofit2.HttpException
import retrofit2.Response

/**
 * Every listen is queued before it is sent and leaves the queue only once the server has answered for
 * it: an unreachable server and a refused token both keep it for later.
 */
class ScrobblerFailureTest {

    private val api = mockk<ListenBrainzApi>(relaxed = true)
    private val pending = CopyOnWriteArrayList<ScrobbleQueueEntity>()
    private val ids = AtomicLong()
    private val queue = mockk<ScrobbleQueueDao> {
        coEvery { insert(any()) } answers {
            pending += firstArg<ScrobbleQueueEntity>().copy(id = ids.incrementAndGet())
        }
        coEvery { getPending(any()) } answers { pending.take(firstArg()) }
        coEvery { delete(any()) } answers { pending.removeAll { it.id == firstArg<Long>() } }
    }
    private val integration = MutableStateFlow(
        IntegrationPreferences(listenbrainzEnabled = true, listenbrainzToken = "token"),
    )
    private val prefs = mockk<UserPreferencesRepository> { every { integrationPreferences } returns integration }
    private val connection = MutableStateFlow(NetworkState(isConnected = true))
    private val network = mockk<NetworkService> { every { observeNetworkState() } returns connection }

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
    fun `a listen that could not reach the server stays queued`() {
        coEvery { api.submitListen(any(), match { it.isListen() }) } throws IOException("offline")

        scrobbler.onTrackStarted(track, STARTED_AT_MS)
        scrobbler.onTrackHeard(STARTED_AT_MS)

        coVerify(timeout = TIMEOUT_MS, exactly = 1) { api.submitListen(any(), match { it.isListen() }) }
        Thread.sleep(SETTLE_MS)
        assertEquals(listOf("Nightcall"), pending.map { it.title })
    }

    @Test
    fun `a listen goes out of the queue with the track's duration to the millisecond`() {
        val submitted = mutableListOf<ListenBrainzSubmission>()
        coEvery { api.submitListen(any(), capture(submitted)) } returns mockk(relaxed = true)

        scrobbler.onTrackStarted(track.copy(duration = 200_499L), STARTED_AT_MS)
        scrobbler.onTrackHeard(STARTED_AT_MS)

        coVerify(timeout = TIMEOUT_MS, exactly = 1) { api.submitListen(any(), match { it.isListen() }) }
        val info = submitted.single { it.isListen() }.payload.single().trackMetadata.additionalInfo
        assertEquals(200_499L, info?.durationMs)
    }

    @Test
    fun `a listen refused for its token waits for the next token`() {
        coEvery { api.submitListen("Token token", match { it.isListen() }) } throws unauthorized()

        scrobbler.onTrackStarted(track, STARTED_AT_MS)
        scrobbler.onTrackHeard(STARTED_AT_MS)
        coVerify(timeout = TIMEOUT_MS, exactly = 1) { api.submitListen("Token token", match { it.isListen() }) }
        Thread.sleep(SETTLE_MS)
        assertEquals(1, pending.size)

        integration.value = integration.value.copy(listenbrainzToken = "fresh")

        coVerify(timeout = TIMEOUT_MS, exactly = 1) { api.submitListen("Token fresh", match { it.isListen() }) }
        Thread.sleep(SETTLE_MS)
        assertEquals(emptyList<ScrobbleQueueEntity>(), pending)
        coVerify(exactly = 1) { api.submitListen("Token token", match { it.isListen() }) }
    }

    @Test
    fun `a refused token is reported until a new token replaces it`() = runBlocking {
        coEvery { api.submitListen("Token token", match { it.isListen() }) } throws unauthorized()

        scrobbler.onTrackStarted(track, STARTED_AT_MS)
        scrobbler.onTrackHeard(STARTED_AT_MS)
        withTimeout(TIMEOUT_MS) { scrobbler.tokenRejected.first { it } }

        integration.value = integration.value.copy(listenbrainzToken = "fresh")

        withTimeout(TIMEOUT_MS) { scrobbler.tokenRejected.first { !it } }
        coVerify(timeout = TIMEOUT_MS, exactly = 1) { api.submitListen("Token fresh", match { it.isListen() }) }
    }

    @Test
    fun `turning ListenBrainz off clears a refused token`() = runBlocking {
        coEvery { api.submitListen(any(), match { it.isListen() }) } throws unauthorized()
        scrobbler.onTrackStarted(track, STARTED_AT_MS)
        scrobbler.onTrackHeard(STARTED_AT_MS)
        withTimeout(TIMEOUT_MS) { scrobbler.tokenRejected.first { it } }

        integration.value = integration.value.copy(listenbrainzEnabled = false)

        withTimeout(TIMEOUT_MS) { scrobbler.tokenRejected.first { !it } }
        coVerify(exactly = 1) { api.submitListen(any(), match { it.isListen() }) }
    }

    @Test
    fun `a reset clears a refused token before it wipes the queue`() = runBlocking {
        coEvery { api.submitListen(any(), match { it.isListen() }) } throws unauthorized()
        scrobbler.onTrackStarted(track, STARTED_AT_MS)
        scrobbler.onTrackHeard(STARTED_AT_MS)
        withTimeout(TIMEOUT_MS) { scrobbler.tokenRejected.first { it } }

        val rejectedDuringReset = scrobbler.stoppedFor {
            pending.clear()
            scrobbler.tokenRejected.value
        }

        assertFalse(rejectedDuringReset)
    }

    /** A full reset empties the database; a request still in flight must not write its listen back after it. */
    @Test
    fun `a listen still in flight at a reset is not written back once it fails`() = runBlocking {
        val sending = CompletableDeferred<Unit>()
        coEvery { api.submitListen(any(), match { it.isListen() }) } coAnswers {
            sending.complete(Unit)
            delay(SETTLE_MS)
            throw IOException("offline")
        }
        scrobbler.onTrackStarted(track, STARTED_AT_MS)
        scrobbler.onTrackHeard(STARTED_AT_MS)
        withTimeout(TIMEOUT_MS) { sending.await() }

        scrobbler.stoppedFor { pending.clear() }
        delay(SETTLE_MS * 2)

        assertEquals(emptyList<ScrobbleQueueEntity>(), pending)
        coVerify(exactly = 1) { queue.insert(any()) }
    }

    @Test
    fun `a reset stops a pass the network started and sends nothing until the wipe is done`() = runBlocking {
        connection.value = NetworkState(isConnected = false)
        delay(SETTLE_MS)
        repeat(QUEUED) { index ->
            pending += ScrobbleQueueEntity(
                id = ids.incrementAndGet(),
                title = "Track $index",
                artist = "Kavinsky",
                timestamp = index.toLong(),
            )
        }
        val sending = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        coEvery { api.submitListen(any(), match { it.isListen() }) } coAnswers {
            sending.complete(Unit)
            release.await()
            mockk(relaxed = true)
        }
        connection.value = NetworkState(isConnected = true)
        withTimeout(TIMEOUT_MS) { sending.await() }

        scrobbler.stoppedFor {
            release.complete(Unit)
            delay(SETTLE_MS * 2)
            coVerify(exactly = 1) { api.submitListen(any(), match { it.isListen() }) }
            pending.clear()
        }
        delay(SETTLE_MS * 2)

        coVerify(exactly = 1) { api.submitListen(any(), match { it.isListen() }) }
    }

    @Test
    fun `a listen heard after a reset is still submitted`() = runBlocking {
        scrobbler.stoppedFor { pending.clear() }

        scrobbler.onTrackStarted(track, STARTED_AT_MS)
        scrobbler.onTrackHeard(STARTED_AT_MS)

        coVerify(timeout = TIMEOUT_MS, exactly = 1) { api.submitListen(any(), match { it.isListen() }) }
    }

    @Test
    fun `a reset that fails midway leaves the sender running`() {
        assertThrows(IOException::class.java) {
            runBlocking { scrobbler.stoppedFor { throw IOException("disk full") } }
        }

        scrobbler.onTrackStarted(track, STARTED_AT_MS)
        scrobbler.onTrackHeard(STARTED_AT_MS)

        coVerify(timeout = TIMEOUT_MS, exactly = 1) { api.submitListen(any(), match { it.isListen() }) }
    }

    @Test
    fun `only the listen a track was announced for is submitted, once, with its own date`() {
        scrobbler.onTrackStarted(track, STARTED_AT_MS)

        scrobbler.onTrackHeard(STARTED_AT_MS + 60_000L)
        scrobbler.onTrackHeard(STARTED_AT_MS)
        scrobbler.onTrackHeard(STARTED_AT_MS)

        coVerify(timeout = TIMEOUT_MS) { queue.insert(any()) }
        Thread.sleep(SETTLE_MS)
        coVerify(exactly = 1) { queue.insert(match { it.timestamp == STARTED_AT_MS / 1_000L }) }
        coVerify(exactly = 1) { queue.insert(any()) }
    }

    private fun ListenBrainzSubmission.isListen() = listenType == "single"

    private fun unauthorized() = HttpException(Response.error<Unit>(HTTP_UNAUTHORIZED, "".toResponseBody()))

    private companion object {
        const val TIMEOUT_MS = 5_000L
        const val STARTED_AT_MS = 1_700_000_000_000L
        const val SETTLE_MS = 300L
        const val QUEUED = 3
        const val HTTP_UNAUTHORIZED = 401
    }
}
