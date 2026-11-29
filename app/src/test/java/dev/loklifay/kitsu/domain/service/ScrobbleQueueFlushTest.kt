package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.IntegrationPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.ScrobbleQueueDao
import dev.loklifay.kitsu.data.local.dao.TrackMusicBrainzDao
import dev.loklifay.kitsu.data.local.entity.ScrobbleQueueEntity
import dev.loklifay.kitsu.data.remote.api.ListenBrainzApi
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import okhttp3.ResponseBody.Companion.toResponseBody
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

    private companion object {
        const val QUEUED = 120L
        const val TIMEOUT_MS = 5_000L
        const val UNAUTHORIZED = 401
    }
}
