package dev.loklifay.kitsu.service

import dev.loklifay.kitsu.domain.model.ExtendedTags
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.service.MediaItemMapper.toMediaItem
import dev.loklifay.kitsu.service.MediaItemMapper.toTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The player screen never sees the library row: it rebuilds the track from what the session
 * carries, and the caption's two halves navigate by the ids that survive that trip.
 */
@RunWith(RobolectricTestRunner::class)
class MediaItemMapperTest {

    private val track = Track(
        id = 42,
        title = "Nightcall",
        artist = "Kavinsky",
        album = "OutRun",
        albumId = 7,
        duration = 0L,
        filePath = "/music/Kavinsky/OutRun/nightcall.mp3",
        fileName = "nightcall.mp3",
        fileSize = 0L,
        folderId = 9,
    )

    @Test
    fun `the album and folder ids survive the session`() {
        val restored = track.toMediaItem(unknownArtist = "Unknown artist").toTrack()

        assertEquals(7L, restored.albumId)
        assertEquals(9L, restored.folderId)
    }

    @Test
    fun `a missing artist tag travels as the label and comes back empty`() {
        val nameless = track.copy(artist = "")

        val item = nameless.toMediaItem(unknownArtist = "Unknown artist")

        assertEquals("Unknown artist", item.mediaMetadata.artist?.toString())
        assertEquals("", item.toTrack().artist)
    }

    @Test
    fun `an artist that is really there is left alone`() {
        val restored = track.toMediaItem(unknownArtist = "Unknown artist").toTrack()

        assertEquals("Kavinsky", restored.artist)
    }

    @Test
    fun `the composer, the work and the movement survive the session`() {
        val classical = track.copy(
            extended = ExtendedTags(
                composer = "Beethoven",
                work = "Symphony No. 5",
                movement = "Andante con moto",
                movementNumber = 2,
                movementCount = 4,
                bpm = 72,
            ),
        )

        val item = classical.toMediaItem(unknownArtist = "Unknown artist")

        assertEquals(
            ExtendedTags(
                composer = "Beethoven",
                work = "Symphony No. 5",
                movement = "Andante con moto",
                movementNumber = 2,
                movementCount = 4,
            ),
            item.toTrack().extended,
        )
        assertEquals("Symphony No. 5 — II. Andante con moto", item.lineTitle(classical = true))
        assertEquals("Nightcall", item.mediaMetadata.title?.toString())
    }

    @Test
    fun `a track that belongs to neither keeps both unset`() {
        val loose = track.copy(albumId = null, folderId = null)

        val restored = loose.toMediaItem(unknownArtist = "Unknown artist").toTrack()

        assertNull(restored.albumId)
        assertNull(restored.folderId)
    }
}
