package dev.loklifay.kitsu.service

import androidx.media3.common.MediaItem
import androidx.media3.session.MediaBrowser
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UpcomingEntryTest {

    private val browser = mockk<MediaBrowser>(relaxed = true) {
        every { mediaItemCount } returns QUEUE.size
        every { getMediaItemAt(any()) } answers { MediaItem.Builder().setMediaId(QUEUE[firstArg()].toString()).build() }
    }

    private val queue = PlaybackQueueController(
        scope = TestScope(),
        ioDispatcher = StandardTestDispatcher(),
        queues = mockk(relaxed = true),
        sources = mockk(relaxed = true),
        externalMedia = mockk(),
        events = MutableSharedFlow(),
        controller = { browser },
        deferUntilConnected = {},
        dropDeferred = {},
        unknownArtist = { "Unknown artist" },
        isCasting = { false },
        tracksById = { emptyList() },
    )

    @Test
    fun `the second entry of a repeated track is the one jumped to`() {
        assertTrue(queue.skipToQueueItem(3, trackId = 5L))

        verify(exactly = 1) { browser.seekToDefaultPosition(3) }
    }

    @Test
    fun `an entry that is no longer there jumps nowhere`() {
        assertFalse(queue.skipToQueueItem(2, trackId = 5L))
        assertFalse(queue.skipToQueueItem(QUEUE.size, trackId = 5L))

        verify(exactly = 0) { browser.seekToDefaultPosition(any()) }
    }

    private companion object {
        val QUEUE = listOf(9L, 5L, 7L, 5L)
    }
}
