package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.IntegrationPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.ScrobbleQueueDao
import dev.loklifay.kitsu.data.local.dao.TrackMusicBrainzDao
import dev.loklifay.kitsu.data.local.entity.ScrobbleQueueEntity
import dev.loklifay.kitsu.data.remote.api.ListenBrainzApi
import dev.loklifay.kitsu.data.remote.api.ListenBrainzSubmission
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import retrofit2.HttpException
import retrofit2.Response

/**
 * A long offline stretch leaves more listens than one page of the queue; the network coming back once
 * has to send them all, and a new token has to send what the old one could not.
 */
class ScrobbleQueueFlushTest {

    private val api = mockk<ListenBrainzApi>(relaxed = true)
    private val pending = (1L..QUEUED).map { id ->
        ScrobbleQueueEntity(id = id, title = "Track $id", artist = "Kavinsky", timestamp = id)
    }.toMutableList()
    private val queue = mockk<ScrobbleQueueDao>(relaxed = true) {
        coEvery { getPending(any()) } answers { pending.take(firstArg()) }
        coEvery { delete(any()) } answers { pending.removeAll { it.id == firstArg<Long>() } }
    }
    private val integration = MutableStateFlow(
        IntegrationPreferences(listenbrainzEnabled = true, listenbrainzToken = "a"),
    )
    private val prefs = mockk<UserPreferencesRepository> { every { integrationPreferences } returns integration }
    private val network = mockk<NetworkService> {
        every { observeNetworkState() } answers { flowOf(NetworkState(isConnected = true)) }
    }

    private fun scrobbler() = ScrobblerService(
        listenBrainzApi = api,
        scrobbleQueueDao = queue,
        musicBrainzDao = mockk<TrackMusicBrainzDao>().also { coEvery { it.get(any()) } returns null },
        prefsRepo = prefs,
        networkService = network,
    )

    @Test
    fun `the network coming back sends the whole queue, page after page`() {
        scrobbler()

        coVerify(timeout = TIMEOUT_MS, exactly = QUEUED.toInt()) { api.submitListen("Token a", any()) }
    }

    @Test
    fun `a new token sends the queue again with no change in the network`() {
        coEvery { api.submitListen("Token a", any()) } throws
            HttpException(Response.error<Unit>(UNAUTHORIZED, "".toResponseBody()))
        scrobbler()
        coVerify(timeout = TIMEOUT_MS) { api.submitListen("Token a", any()) }

        integration.value = integration.value.copy(listenbrainzToken = "b")

        coVerify(timeout = TIMEOUT_MS, exactly = QUEUED.toInt()) { api.submitListen("Token b", any()) }
    }

    @Test
    fun `a listen stays queued through any number of transient failures`() {
        val attempts = AtomicInteger()
        val sent = mutableListOf<ListenBrainzSubmission>()
        coEvery { api.submitListen("Token a", capture(sent)) } answers {
            if (attempts.incrementAndGet() <= TRANSIENT_FAILURES) throw busy()
            mockk(relaxed = true)
        }
        scrobbler()

        coVerify(timeout = TIMEOUT_MS, exactly = TRANSIENT_FAILURES + QUEUED.toInt()) {
            api.submitListen("Token a", any())
        }
        assertEquals("Track 1", sent[TRANSIENT_FAILURES].payload.single().trackMetadata.trackName)
        coVerify(exactly = 1) { queue.delete(1) }
    }

    @Test
    fun `turning ListenBrainz off stops a pass after the request in flight and keeps the rest`() = runBlocking {
        val (reached, release) = holdFirstListen()
        scrobbler()
        withTimeout(TIMEOUT_MS) { reached.await() }

        integration.value = integration.value.copy(listenbrainzEnabled = false)
        delay(SETTLE_MS)
        release.complete(Unit)
        delay(SETTLE_MS)

        coVerify(exactly = 1) { api.submitListen(any(), any()) }
        assertEquals(QUEUED.toInt() - 1, pending.size)
    }

    @Test
    fun `a new token takes over a pass after the request in flight`() = runBlocking {
        val (reached, release) = holdFirstListen()
        scrobbler()
        withTimeout(TIMEOUT_MS) { reached.await() }

        integration.value = integration.value.copy(listenbrainzToken = "b")
        delay(SETTLE_MS)
        release.complete(Unit)

        coVerify(timeout = TIMEOUT_MS, exactly = QUEUED.toInt() - 1) { api.submitListen("Token b", any()) }
        coVerify(exactly = 1) { api.submitListen("Token a", any()) }
    }

    /** Holds the first listen sent with token "a" until the second deferred completes. */
    private fun holdFirstListen(): Pair<CompletableDeferred<Unit>, CompletableDeferred<Unit>> {
        val reached = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        coEvery { api.submitListen("Token a", any()) } coAnswers {
            if (calls.getAndIncrement() == 0) {
                reached.complete(Unit)
                release.await()
            }
            mockk(relaxed = true)
        }
        return reached to release
    }

    /** A 429 asking to come back at once keeps the test off the backoff's minutes. */
    private fun busy() = HttpException(
        Response.error<Unit>(
            "".toResponseBody(),
            okhttp3.Response.Builder()
                .request(Request.Builder().url("https://api.listenbrainz.org/1/submit-listens").build())
                .protocol(Protocol.HTTP_1_1)
                .code(TOO_MANY_REQUESTS)
                .message("Too Many Requests")
                .header("Retry-After", "0")
                .build(),
        ),
    )

    private companion object {
        const val QUEUED = 120L
        const val TIMEOUT_MS = 5_000L
        const val SETTLE_MS = 300L
        const val UNAUTHORIZED = 401
        const val TOO_MANY_REQUESTS = 429
        const val TRANSIENT_FAILURES = 10
    }
}
