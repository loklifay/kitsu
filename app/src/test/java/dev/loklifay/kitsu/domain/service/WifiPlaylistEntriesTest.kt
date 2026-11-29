package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.PlaylistEntryRef
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The repository writes entry ids without asking which playlist they belong to, so the Wi-Fi
 * client's removals and reorders are held to the entries of the playlist they name.
 */
class WifiPlaylistEntriesTest {

    private val entries = listOf(PlaylistEntryRef(11, 1), PlaylistEntryRef(12, 2), PlaylistEntryRef(13, 1))

    @Test
    fun `a removal names only entries of this playlist`() {
        assertEquals(listOf(12L, 13L), WifiPlaylists.ownEntries(listOf(12, 13, 13), entries))
        assertNull(WifiPlaylists.ownEntries(listOf(12, 99), entries))
        assertNull(WifiPlaylists.ownEntries(emptyList(), entries))
    }

    @Test
    fun `a new order names every entry exactly once`() {
        assertTrue(WifiPlaylists.isFullOrder(listOf(13, 11, 12), entries))
        assertFalse(WifiPlaylists.isFullOrder(listOf(13, 11), entries))
        assertFalse(WifiPlaylists.isFullOrder(listOf(13, 11, 11), entries))
        assertFalse(WifiPlaylists.isFullOrder(listOf(13, 11, 99), entries))
    }
}
