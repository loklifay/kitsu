package dev.loklifay.kitsu.service.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.source.ClippingMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackCue
import dev.loklifay.kitsu.service.MediaItemMapper.toMediaItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Skip-silence moves a track's end while it is playing, and only a clipping source carries the new end
 * into the period already being read. This is why every library track is built as one up front.
 */
@RunWith(RobolectricTestRunner::class)
class TrimmableMediaSourceFactoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val factory = TrimmableMediaSourceFactory(context)

    private fun libraryTrack(endMs: Long? = null) = MediaItem.Builder()
        .setMediaId("7")
        .setUri("file:///music/7.mp3")
        .build()
        .endingAt(endMs)

    private fun station() = MediaItem.Builder()
        .setMediaId("radio:3")
        .setUri("http://example.org/stream")
        .build()

    @Test
    fun `a library track is a clipping source even with nothing clipped off it`() {
        assertTrue(factory.createMediaSource(libraryTrack()) is ClippingMediaSource)
        assertTrue(factory.createMediaSource(libraryTrack(200_000L)) is ClippingMediaSource)
    }

    @Test
    fun `an end can be given to a track that carried none`() {
        val source = factory.createMediaSource(libraryTrack())

        assertTrue(source.canUpdateMediaItem(libraryTrack(200_000L)))
    }

    /**
     * Media3's own source accepts the updated item (it compares only the URI) and then ignores its
     * clipping. If a later Media3 refuses it instead, this fails and the wrapper can go.
     */
    @Test
    fun `Media3's own source takes a new end and ignores it`() {
        val source = DefaultMediaSourceFactory(context).createMediaSource(libraryTrack())

        assertFalse(source is ClippingMediaSource)
        assertTrue(source.canUpdateMediaItem(libraryTrack(200_000L)))
    }

    /** The image is loaded through the preroll under the clipping, and the item keeps the track's stretch. */
    @Test
    fun `a cue track is a clipping source that still carries its stretch of the image`() {
        val item = Track(
            id = 8,
            title = "Закрой за мной дверь",
            artist = "Кино",
            duration = 277_400L,
            filePath = "/music/image.flac",
            fileName = "image.flac",
            fileSize = 1L,
            cue = TrackCue(2, 286_000_000L, 563_400_000L, "/music/image.cue"),
        ).toMediaItem(unknownArtist = "")

        val source = factory.createMediaSource(item)

        assertTrue(source is ClippingMediaSource)
        assertEquals(286_000_000L, source.mediaItem.clippingConfiguration.startPositionUs)
        assertTrue(source.canUpdateMediaItem(item.endingAt(200_000L)))
    }

    /** A stream has no boundaries to find and no length to clip against. */
    @Test
    fun `a radio stream is left as the default source`() {
        assertFalse(factory.createMediaSource(station()) is ClippingMediaSource)
    }
}
