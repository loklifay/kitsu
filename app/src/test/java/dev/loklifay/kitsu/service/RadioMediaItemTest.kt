package dev.loklifay.kitsu.service

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import dev.loklifay.kitsu.domain.model.RadioStation
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.service.MediaItemMapper.isRadioStation
import dev.loklifay.kitsu.service.MediaItemMapper.radioStationId
import dev.loklifay.kitsu.service.MediaItemMapper.toRadioMediaItem
import dev.loklifay.kitsu.service.MediaItemMapper.withStreamTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A stream in the queue. Its media id is deliberately not a number: that is what keeps the queue
 * persistence, which stores row ids, from writing a station down as if it were a library track.
 */
@RunWith(RobolectricTestRunner::class)
class RadioMediaItemTest {

    private val station = RadioStation(id = 7, name = "Radio Record", url = "https://example.com/stream")

    private val track = Track(
        id = 0,
        title = "Radio Record",
        artist = "",
        duration = 0,
        filePath = "",
        fileName = "",
        fileSize = 0,
    )

    @Test
    fun `a station carries a media id no track id can collide with`() {
        val item = station.toRadioMediaItem()

        assertNull(item.mediaId.toLongOrNull())
        assertEquals(7L, item.radioStationId())
        assertTrue(item.isRadioStation())
    }

    @Test
    fun `a library track is not a station`() {
        val item = MediaItem.Builder()
            .setMediaId("7")
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Track").build())
            .build()

        assertFalse(item.isRadioStation())
        assertNull(item.radioStationId())
    }

    @Test
    fun `a stream title becomes the title and the station moves under it`() {
        val playing = track.withStreamTitle("Boards of Canada - Roygbiv")

        assertEquals("Boards of Canada - Roygbiv", playing.title)
        assertEquals("Radio Record", playing.artist)
    }

    /** Before the first ICY frame, and on a stream that sends none, the station is all there is. */
    @Test
    fun `no stream title leaves the station name alone`() {
        assertEquals(track, track.withStreamTitle(null))
        assertEquals(track, track.withStreamTitle("   "))
        assertEquals(track, track.withStreamTitle("Radio Record"))
    }
}
