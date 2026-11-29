package dev.loklifay.kitsu.service.cast

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.google.android.gms.cast.MediaQueueItem
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackCue
import dev.loklifay.kitsu.service.MediaItemMapper.toMediaItem
import dev.loklifay.kitsu.service.playback.endingAt
import dev.loklifay.kitsu.util.Constants
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A receiver knows nothing about Media3's clipping, so the end skip-silence gives a track has to travel
 * as the queue item's playback duration, otherwise the trimmed silence plays on the TV.
 */
@RunWith(RobolectricTestRunner::class)
class CastMediaItemConverterTest {

    private val server = mockk<CastMediaServer> {
        every { urlFor(any()) } returns "http://192.168.1.5:8080/media/token"
    }
    private val converter = CastMediaItemConverter(server)

    private fun track(endMs: Long? = null) = MediaItem.Builder()
        .setMediaId("7")
        .setUri("file:///music/7.mp3")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("Numb")
                .setExtras(android.os.Bundle().apply { putString(Constants.EXTRA_FILE_PATH, "/music/7.mp3") })
                .build(),
        )
        .build()
        .endingAt(endMs)

    @Test
    fun `a trimmed track is sent as a queue item that stops at the same place`() {
        val queueItem = converter.toMediaQueueItem(track(endMs = 235_000L))

        assertEquals(235.0, queueItem.playbackDuration, 0.001)
    }

    @Test
    fun `an untrimmed track plays to its own end`() {
        val queueItem = converter.toMediaQueueItem(track())

        assertEquals(MediaQueueItem.DEFAULT_PLAYBACK_DURATION, queueItem.playbackDuration, 0.0)
    }

    @Test
    fun `a cue track is sent as its image from its start, for its own length`() {
        val queueItem = converter.toMediaQueueItem(cueTrack())

        assertEquals(286.0, queueItem.startTime, 0.001)
        assertEquals(277.4, queueItem.playbackDuration, 0.001)
    }

    /** Media3's timeline knows a receiver item by its content id, which the tracks of one image must not share. */
    @Test
    fun `the tracks of one image reach the receiver as distinct items`() {
        val queueItem = converter.toMediaQueueItem(cueTrack())

        assertEquals("8", queueItem.media?.contentId)
        assertEquals("http://192.168.1.5:8080/media/token", queueItem.media?.contentUrl)
    }

    @Test
    fun `a cue track read back keeps its stretch of the image`() {
        val item = converter.toMediaItem(converter.toMediaQueueItem(cueTrack()))

        assertEquals(286_000L, item.clippingConfiguration.startPositionMs)
        assertEquals(563_400L, item.clippingConfiguration.endPositionMs)
    }

    private fun cueTrack() = Track(
        id = 8,
        title = "Закрой за мной дверь",
        artist = "Кино",
        duration = 277_400L,
        filePath = "/music/image.flac",
        fileName = "image.flac",
        fileSize = 1L,
        cue = TrackCue(2, 286_000_000L, 563_400_000L, "/music/image.cue"),
    ).toMediaItem(unknownArtist = "")

    /** A session resumed from elsewhere is read back through the converter, clipping included. */
    @Test
    fun `a queue item that stops early comes back as a trimmed track`() {
        val queueItem = converter.toMediaQueueItem(track(endMs = 235_000L))

        val item = converter.toMediaItem(queueItem)

        assertEquals(235_000L, item.clippingConfiguration.endPositionMs)
    }
}
