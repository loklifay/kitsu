package dev.loklifay.kitsu.service.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.domain.service.DeletedTracks
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DeletedTracksRemovalTest {

    private val queue = mutableListOf<String>()
    private val player = mockk<Player>(relaxed = true) {
        every { mediaItemCount } answers { queue.size }
        every { getMediaItemAt(any()) } answers { MediaItem.Builder().setMediaId(queue[firstArg()]).build() }
        every { removeMediaItems(any(), any()) } answers { queue.subList(firstArg(), secondArg()).clear() }
    }
    private val deletedTracks = DeletedTracks()

    private fun attach() = DeletedTracksRemoval(deletedTracks, TestScope(UnconfinedTestDispatcher())).also {
        it.attach(
            PlaybackHost(
                exoPlayer = mockk<ExoPlayer>(relaxed = true),
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = player,
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
    }

    @Test
    fun `every entry of the deleted tracks goes and neighbours go together`() {
        queue += listOf("1", "2", "2", "3", "4", "2")
        attach()

        deletedTracks.announce(setOf(2L, 3L))

        assertEquals(listOf("1", "4"), queue)
        verifyOrder {
            player.removeMediaItems(5, 6)
            player.removeMediaItems(1, 4)
        }
        verify(exactly = 2) { player.removeMediaItems(any(), any()) }
    }

    @Test
    fun `a track not in the queue and a detached service change nothing`() {
        queue += listOf("1", "2")
        val removal = attach()

        deletedTracks.announce(setOf(9L))
        removal.detach()
        deletedTracks.announce(setOf(1L))

        assertEquals(listOf("1", "2"), queue)
    }
}
