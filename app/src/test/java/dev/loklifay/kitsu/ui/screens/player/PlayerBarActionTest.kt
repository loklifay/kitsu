package dev.loklifay.kitsu.ui.screens.player

import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackCue
import dev.loklifay.kitsu.domain.model.isShareable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The player's bottom bar is stored as the list of buttons it shows, so the list is both the order
 * and the visibility, and an empty one has to stay empty rather than snap back to the default.
 */
class PlayerBarActionTest {

    @Test
    fun `the stored bar is what comes out`() {
        val bar = listOf(PlayerBarAction.SPEED, PlayerBarAction.FAVORITE)

        assertEquals(bar, parsePlayerBar(encodePlayerBar(bar)))
    }

    @Test
    fun `nothing stored or a damaged value means the default bar`() {
        assertEquals(DEFAULT_PLAYER_BAR_ACTIONS, parsePlayerBar(""))
        assertEquals(DEFAULT_PLAYER_BAR_ACTIONS, parsePlayerBar("not json at all"))
    }

    @Test
    fun `a bar emptied on purpose stays empty`() {
        assertEquals(emptyList<PlayerBarAction>(), parsePlayerBar(encodePlayerBar(emptyList())))
    }

    @Test
    fun `ids this build does not know are dropped, repeats collapse, and the limit holds`() {
        val parsed = parsePlayerBar(
            """["karaoke","queue","queue","lyrics","speed","share","aod","artwork","file_info"]""",
        )

        assertEquals(MAX_PLAYER_BAR_ACTIONS, parsed.size)
        assertEquals(listOf(PlayerBarAction.QUEUE, PlayerBarAction.LYRICS), parsed.take(2))
    }

    @Test
    fun `switching a button on appends it, switching it off removes it`() {
        val bar = listOf(PlayerBarAction.QUEUE)

        assertEquals(
            listOf(PlayerBarAction.QUEUE, PlayerBarAction.SHARE),
            playerBarAfterToggle(bar, PlayerBarAction.SHARE),
        )
        assertEquals(emptyList<PlayerBarAction>(), playerBarAfterToggle(bar, PlayerBarAction.QUEUE))
    }

    @Test
    fun `a full bar refuses another button but still lets one go`() {
        val full = PlayerBarAction.entries.take(MAX_PLAYER_BAR_ACTIONS)

        assertNull(playerBarAfterToggle(full, PlayerBarAction.FILE_INFO))
        assertEquals(full.drop(1), playerBarAfterToggle(full, full.first()))
    }

    @Test
    fun `the editor lists the shown buttons first and every other one after them`() {
        val order = playerBarEditorOrder(listOf(PlayerBarAction.SHARE, PlayerBarAction.FAVORITE))

        assertEquals(listOf(PlayerBarAction.SHARE, PlayerBarAction.FAVORITE), order.take(2))
        assertEquals(PlayerBarAction.entries.toSet(), order.toSet())
        assertEquals(PlayerBarAction.entries.size, order.size)
    }

    @Test
    fun `artwork and trim are dimmed until the track gives them something to act on`() {
        val bare = PlayerBarState()

        assertFalse(PlayerBarAction.ARTWORK.isEnabled(bare))
        assertFalse(PlayerBarAction.TRIM.isEnabled(bare))
        assertTrue(PlayerBarAction.TRIM.isEnabled(bare.copy(canTrim = true)))
        assertTrue(PlayerBarAction.SPEED.isEnabled(bare))
    }

    @Test
    fun `a track outside the library dims what needs its row`() {
        val stream = PlayerBarState(inLibrary = false)

        assertFalse(PlayerBarAction.FAVORITE.isEnabled(stream))
        assertFalse(PlayerBarAction.BOOKMARKS.isEnabled(stream))
        assertFalse(PlayerBarAction.ADD_TO_PLAYLIST.isEnabled(stream))
        assertTrue(PlayerBarAction.QUEUE.isEnabled(stream))
        assertTrue(PlayerBarAction.FAVORITE.isEnabled(PlayerBarState()))
    }

    @Test
    fun `only a track that is its whole library file can be shared`() {
        val file = Track(
            id = 1L,
            title = "Overture",
            artist = "Artist",
            duration = 180_000L,
            filePath = "/music/album.flac",
            fileName = "album.flac",
            fileSize = 0L,
        )
        val cueTrack = file.copy(cue = TrackCue(number = 1, startUs = 0L, endUs = null, sheetPath = "/music/album.cue"))

        assertTrue(file.isShareable)
        assertFalse(cueTrack.isShareable)
        assertFalse(file.copy(id = -1L).isShareable)
        assertFalse(PlayerBarAction.SHARE.isEnabled(PlayerBarState(canShare = false)))
        assertTrue(PlayerBarAction.SHARE.isEnabled(PlayerBarState(canShare = true)))
    }

    @Test
    fun `the more sheet offers exactly what the bar leaves out`() {
        val bar = listOf(PlayerBarAction.FAVORITE, PlayerBarAction.QUEUE, PlayerBarAction.MORE)

        val more = playerMoreActions(bar)

        assertTrue(more.none { it in bar })
        assertEquals(PlayerBarAction.entries.size - bar.size, more.size)
    }

    @Test
    fun `the menu rows skip its own tiles and what the track menu already has`() {
        val rows = playerMenuRows(listOf(PlayerBarAction.FAVORITE))

        assertTrue(PLAYER_MENU_TILES.none { it in rows })
        assertFalse(PlayerBarAction.FILE_INFO in rows)
        assertFalse(PlayerBarAction.FAVORITE in rows)
        assertTrue(PlayerBarAction.SHARE in rows)
    }
}
