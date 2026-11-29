package dev.loklifay.kitsu.ui.screens.player.components

import dev.loklifay.kitsu.domain.model.Track
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Whatever the caption's second half names has to be where it goes, and a track without an album
 * tag has to say something at all.
 */
class TrackOriginTest {

    private fun track(album: String? = null, albumId: Long? = null, folderId: Long? = null) = Track(
        id = 1,
        title = "Nightcall",
        artist = "Kavinsky",
        album = album,
        albumId = albumId,
        duration = 0L,
        filePath = "/music/Kavinsky/OutRun/nightcall.mp3",
        fileName = "nightcall.mp3",
        fileSize = 0L,
        folderId = folderId,
    )

    @Test
    fun `an album tag names the album and opens it`() {
        var opened: Long? = null

        val origin = trackOrigin(
            track = track(album = "OutRun", albumId = 7, folderId = 9),
            onNavigateToAlbum = { opened = it },
            onNavigateToFolder = { error("the album is what the caption says") },
        )
        origin?.onClick?.invoke()

        assertEquals("OutRun", origin?.label)
        assertEquals(7L, opened)
    }

    @Test
    fun `without an album tag the folder takes over, name and destination both`() {
        var opened: Long? = null

        val origin = trackOrigin(
            track = track(folderId = 9),
            onNavigateToAlbum = { error("there is no album to open") },
            onNavigateToFolder = { opened = it },
        )
        origin?.onClick?.invoke()

        assertEquals("OutRun", origin?.label)
        assertEquals(9L, opened)
    }

    @Test
    fun `a label survives what cannot be opened`() {
        val unknownAlbum = trackOrigin(track(album = "OutRun"), onNavigateToAlbum = {}, onNavigateToFolder = {})
        val neighbourSlot = trackOrigin(track(album = "OutRun", albumId = 7), null, null)

        assertNotNull(unknownAlbum)
        assertNull(unknownAlbum?.onClick)
        assertEquals("OutRun", neighbourSlot?.label)
        assertNull(neighbourSlot?.onClick)
    }

    @Test
    fun `no track means no second half`() {
        assertNull(trackOrigin(null, onNavigateToAlbum = {}, onNavigateToFolder = {}))
    }
}
