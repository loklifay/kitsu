package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.data.datastore.LyricsPreferences
import dev.loklifay.kitsu.data.datastore.LyricsPrefetch
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.service.NetworkService
import dev.loklifay.kitsu.domain.service.NetworkState
import dev.loklifay.kitsu.domain.service.TrackLyricsResolver
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The playing and the next track are fetched once the network and the policy allow it, not only when
 * the track changes: a pair that started offline would otherwise never be fetched at all.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LyricsPrefetcherTest {

    private val network = MutableStateFlow(NetworkState(isConnected = true, isUnmetered = false))
    private val resolver = mockk<TrackLyricsResolver> { coEvery { prefetch(any()) } returns true }
    private val items = listOf(item(1), item(2))
    private val timeline = mockk<Timeline> {
        every { windowCount } returns items.size
        every { getNextWindowIndex(0, any(), any()) } returns 1
        every { getWindow(any(), any<Timeline.Window>()) } answers {
            secondArg<Timeline.Window>().apply { mediaItem = items[firstArg()] }
        }
    }
    private val player = mockk<Player>(relaxed = true) {
        every { currentTimeline } returns timeline
        every { currentMediaItemIndex } returns 0
    }

    private fun attach() = LyricsPrefetcher(
        resolver = resolver,
        networkService = mockk<NetworkService> { every { observeNetworkState() } returns network },
        userPreferencesRepository = mockk<UserPreferencesRepository> {
            every { lyricsPreferences } returns flowOf(LyricsPreferences(prefetch = LyricsPrefetch.WIFI))
        },
        scope = TestScope(UnconfinedTestDispatcher()),
    ).apply {
        attach(
            PlaybackHost(
                exoPlayer = mockk<ExoPlayer>(relaxed = true),
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = player,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
    }

    @Test
    fun `a pair that started on mobile data is fetched once Wi-Fi comes`() {
        attach()
        coVerify(exactly = 0) { resolver.prefetch(any()) }

        network.value = NetworkState(isConnected = true, isUnmetered = true)

        coVerify(exactly = 1) { resolver.prefetch(match { it.id == 1L }) }
        coVerify(exactly = 1) { resolver.prefetch(match { it.id == 2L }) }
    }

    @Test
    fun `a fetch that failed is tried again when the network comes back`() {
        coEvery { resolver.prefetch(match { it.id == 2L }) } returns false
        network.value = NetworkState(isConnected = true, isUnmetered = true)
        attach()

        network.value = NetworkState(isConnected = false)
        network.value = NetworkState(isConnected = true, isUnmetered = true)

        coVerify(exactly = 1) { resolver.prefetch(match { it.id == 1L }) }
        coVerify(exactly = 2) { resolver.prefetch(match { it.id == 2L }) }
    }

    private fun item(id: Long) = MediaItem.Builder().setMediaId("$id").build()
}
