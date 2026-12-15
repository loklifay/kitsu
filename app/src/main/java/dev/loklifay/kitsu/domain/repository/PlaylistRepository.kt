package dev.loklifay.kitsu.domain.repository

import dev.loklifay.kitsu.domain.model.Playlist
import dev.loklifay.kitsu.domain.model.RemovedEntry
import dev.loklifay.kitsu.domain.model.SmartPlaylistRuleGroup
import dev.loklifay.kitsu.domain.model.Track
import kotlinx.coroutines.flow.Flow

interface PlaylistRepository {
    fun getUserPlaylists(): Flow<List<Playlist>>
    fun getAllPlaylists(): Flow<List<Playlist>>
    fun search(query: String): Flow<List<Playlist>>
    fun getById(id: Long): Flow<Playlist?>
    fun getTracksForPlaylist(playlistId: Long): Flow<List<Track>>

    /** [getTracksForPlaylist] as ids, read once without the rows. */
    suspend fun getVisibleTrackIds(playlistId: Long): List<Long>

    fun observeTrackIdsInPlaylist(playlistId: Long): Flow<Set<Long>>

    fun observePlaylistIdsContaining(trackId: Long): Flow<Set<Long>>

    /** The playlists that already hold every one of [trackIds]; empty for an empty selection. */
    suspend fun playlistIdsContainingAll(trackIds: Collection<Long>): Set<Long>

    /** The first [limit] distinct covers of a playlist's stored entries, in their order. */
    suspend fun artworkOf(playlistId: Long, limit: Int): List<String>

    /** Up to four artwork URIs per playlist, for the auto mosaic shown without a custom cover. */
    fun observePlaylistArtwork(): Flow<Map<Long, List<String>>>

    suspend fun createPlaylist(name: String, description: String? = null, coverUri: String? = null): Long

    /** A new playlist holding [trackIds] in their order, made in one transaction: all of it or none. */
    suspend fun createWithEntries(
        name: String,
        trackIds: List<Long>,
        description: String? = null,
        icon: String = "",
    ): Long

    /** [createWithEntries] if any of [trackIds] is still in the library. Returns the number of tracks added. */
    suspend fun createFromTracks(name: String, trackIds: List<Long>): Int
    suspend fun updatePlaylistInfo(playlistId: Long, name: String, description: String?)
    suspend fun setIcon(playlistId: Long, icon: String)

    /** [sortMode] is a key the playlist screen owns; blank means the playlist's own order. */
    suspend fun setSortMode(playlistId: Long, sortMode: String)

    /**
     * Hides the playlist everywhere while keeping it whole for [restore]; null when there is no such
     * playlist. Deletion normally goes through `PendingDeletions`, which also purges it.
     */
    suspend fun softDelete(playlistId: Long): Playlist?
    suspend fun restore(playlistId: Long)

    /** Removes a soft-deleted playlist for good; false when it was restored or is gone already. */
    suspend fun purge(playlistId: Long): Boolean

    /** Purges every soft-deleted playlist but those in [keep], and returns their ids. */
    suspend fun purgeDeleted(keep: Set<Long> = emptySet()): List<Long>

    suspend fun duplicatePlaylist(playlistId: Long, newName: String): Long
    suspend fun setPinned(playlistId: Long, pinned: Boolean)
    suspend fun savePlaylistOrder(orderedIds: List<Long>)

    suspend fun addTrackToPlaylist(playlistId: Long, trackId: Long)

    /** Appends the tracks; returns the new entries' ids, which take exactly these out again. */
    suspend fun addTracksToPlaylist(playlistId: Long, trackIds: List<Long>): List<Long>

    /** Returns what [restoreEntries] needs to put the entries back. */
    suspend fun removeEntries(playlistId: Long, entryIds: Collection<Long>): List<RemovedEntry>

    /** Empties the playlist; returns what [restoreEntries] needs to refill it. */
    suspend fun clearPlaylist(playlistId: Long): List<RemovedEntry>

    /**
     * Puts removed entries back at their old places, each before whatever has taken its place since.
     * An entry whose track has left the library stays out.
     */
    suspend fun restoreEntries(playlistId: Long, removed: List<RemovedEntry>)

    /** Puts [entryIds] in this order into the places they hold now; entries not named keep theirs. */
    suspend fun reorderEntries(playlistId: Long, entryIds: List<Long>)

    suspend fun moveEntry(playlistId: Long, entryId: Long, anchorEntryId: Long, after: Boolean)

    suspend fun createSmartPlaylist(name: String, ruleGroup: SmartPlaylistRuleGroup): Long
    suspend fun updateSmartPlaylistRules(playlistId: Long, ruleGroup: SmartPlaylistRuleGroup)
    suspend fun evaluateSmartPlaylist(ruleGroup: SmartPlaylistRuleGroup): List<Track>

    /** The rules' result as ids, in the rules' order; its rows are never read. */
    suspend fun evaluateSmartPlaylistIds(ruleGroup: SmartPlaylistRuleGroup): List<Long>

    /** Copies a smart playlist into a regular one with [trackIds], or with the result of its rules when null. */
    suspend fun convertSmartToRegular(playlistId: Long, name: String, trackIds: List<Long>? = null): Long

    /** Re-evaluates the rules and stores the result, so the playlist has real rows everywhere. */
    suspend fun refreshSmartPlaylist(playlistId: Long): List<Long>
    suspend fun refreshAllSmartPlaylists()
}
