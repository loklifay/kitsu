package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteQuery
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistTrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.withSortKeys
import dev.loklifay.kitsu.data.search.toSortKey
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {

    suspend fun insert(playlist: PlaylistEntity): Long = insertRow(playlist.withSortKeys())

    /** Writes the sort key as given; everything else goes through [insert]. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRow(playlist: PlaylistEntity): Long

    /** Soft delete: readers skip the row until [purge] removes it; entries, counts and cover are kept for an undo. */
    @Query("UPDATE playlists SET is_deleted = :deleted WHERE id = :playlistId")
    suspend fun setDeleted(playlistId: Long, deleted: Boolean)

    /** Only a row still marked deleted, so an earlier undo keeps its playlist. */
    @Query("DELETE FROM playlists WHERE id = :playlistId AND is_deleted = 1")
    suspend fun purge(playlistId: Long): Int

    @Query("SELECT id FROM playlists WHERE is_deleted = 1")
    suspend fun getDeletedIds(): List<Long>

    /** Deleted playlists included: an undo must find its cover still there. */
    @Query("SELECT cover_uri FROM playlists WHERE cover_uri IS NOT NULL")
    suspend fun getAllCoverUris(): List<String>

    @Query("SELECT id, cover_uri AS coverUri FROM playlists WHERE cover_uri IS NOT NULL")
    suspend fun getCovers(): List<PlaylistCover>

    @Query("SELECT * FROM playlists WHERE id = :id AND is_deleted = 0")
    fun getById(id: Long): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlists WHERE id = :id AND is_deleted = 0")
    suspend fun getByIdOnce(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE is_smart = 0 AND is_deleted = 0 ORDER BY updated_at DESC")
    fun getAllUserPlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE is_smart = 1 AND is_deleted = 0")
    suspend fun getSmartPlaylistsList(): List<PlaylistEntity>

    @Query("SELECT * FROM playlists WHERE is_deleted = 0 ORDER BY sort_order ASC, updated_at DESC")
    fun getAllNonSystemPlaylists(): Flow<List<PlaylistEntity>>

    @Query(
        """
        SELECT * FROM playlists
        WHERE is_deleted = 0 AND (name GLOB :pattern OR description GLOB :pattern)
        ORDER BY name_key ASC
    """,
    )
    fun search(pattern: String): Flow<List<PlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addTrackToPlaylist(entry: PlaylistTrackEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addTracksToPlaylist(entries: List<PlaylistTrackEntity>): List<Long>

    @Query("DELETE FROM playlist_tracks WHERE playlist_id = :playlistId")
    suspend fun removeAllTracksFromPlaylist(playlistId: Long)

    @Transaction
    suspend fun replaceTracks(playlistId: Long, entries: List<PlaylistTrackEntity>) {
        removeAllTracksFromPlaylist(playlistId)
        if (entries.isNotEmpty()) addTracksToPlaylist(entries)
    }

    // Hidden tracks stay in the playlist rows (unhiding brings them back) but never show up.
    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playlist_tracks pt ON t.id = pt.track_id
        INNER JOIN playlists p ON p.id = pt.playlist_id AND p.is_deleted = 0
        WHERE pt.playlist_id = :playlistId AND t.is_hidden = 0
        ORDER BY pt.position ASC, pt.id ASC
    """,
    )
    fun getTracksForPlaylist(playlistId: Long): Flow<List<TrackEntity>>

    /** [getTracksForPlaylist]'s ids under its conditions, for a playlist played or queued without its rows. */
    @Query(
        """
        SELECT pt.track_id FROM playlist_tracks pt
        INNER JOIN tracks t ON t.id = pt.track_id
        INNER JOIN playlists p ON p.id = pt.playlist_id AND p.is_deleted = 0
        WHERE pt.playlist_id = :playlistId AND t.is_hidden = 0
        ORDER BY pt.position ASC, pt.id ASC
    """,
    )
    suspend fun getVisibleTrackIds(playlistId: Long): List<Long>

    @Query("DELETE FROM playlist_tracks WHERE id IN (:entryIds)")
    suspend fun deleteEntries(entryIds: List<Long>)

    /** Every entry, hidden tracks included, in stored order: what a rewrite of the order works on. */
    @Query("SELECT id, position FROM playlist_tracks WHERE playlist_id = :playlistId ORDER BY position, id")
    suspend fun getEntryPositions(playlistId: Long): List<EntryPosition>

    @Update(entity = PlaylistTrackEntity::class)
    suspend fun updatePositions(positions: List<EntryPosition>)

    @Query("SELECT * FROM playlist_tracks WHERE id IN (:entryIds)")
    suspend fun getEntries(entryIds: List<Long>): List<PlaylistTrackEntity>

    @Query("SELECT * FROM playlist_tracks WHERE playlist_id = :playlistId ORDER BY position, id")
    suspend fun getAllEntries(playlistId: Long): List<PlaylistTrackEntity>

    @Query("SELECT id FROM tracks WHERE id IN (:trackIds)")
    suspend fun existingTrackIds(trackIds: List<Long>): List<Long>

    @Query("SELECT track_id FROM playlist_tracks WHERE playlist_id = :playlistId ORDER BY position ASC")
    suspend fun getTrackIdsForPlaylist(playlistId: Long): List<Long>

    /** Entries without their tracks, hidden ones included: an order written back must name every row. */
    @Query(
        "SELECT id AS entryId, track_id AS trackId FROM playlist_tracks " +
            "WHERE playlist_id = :playlistId ORDER BY position ASC",
    )
    suspend fun getEntryRefs(playlistId: Long): List<PlaylistEntryRef>

    @Query(
        "SELECT DISTINCT pt.track_id FROM playlist_tracks pt " +
            "INNER JOIN playlists p ON p.id = pt.playlist_id AND p.is_deleted = 0 WHERE pt.playlist_id = :playlistId",
    )
    fun observeTrackIdsForPlaylist(playlistId: Long): Flow<List<Long>>

    @Query(
        "SELECT DISTINCT pt.playlist_id FROM playlist_tracks pt " +
            "INNER JOIN playlists p ON p.id = pt.playlist_id AND p.is_deleted = 0 WHERE pt.track_id = :trackId",
    )
    fun observePlaylistIdsContaining(trackId: Long): Flow<List<Long>>

    /** The playlists that hold every one of [trackIds]; [distinctCount] is how many different ids that is. */
    @Query(
        """
        SELECT pt.playlist_id FROM playlist_tracks pt
        INNER JOIN playlists p ON p.id = pt.playlist_id AND p.is_deleted = 0
        WHERE pt.track_id IN (:trackIds)
        GROUP BY pt.playlist_id
        HAVING COUNT(DISTINCT pt.track_id) = :distinctCount
    """,
    )
    suspend fun getPlaylistIdsContainingAll(trackIds: List<Long>, distinctCount: Int): List<Long>

    /**
     * Artwork of the first visible tracks with a cover in every playlist, for the auto mosaic.
     * `CROSS JOIN` keeps the playlists outermost, so the head is read once per playlist.
     */
    @Query(
        """
        SELECT p.id AS playlistId, t.artwork_uri AS artworkUri
        FROM playlists p
        CROSS JOIN playlist_tracks pt
        CROSS JOIN tracks t
        WHERE p.is_deleted = 0 AND t.id = pt.track_id AND pt.id IN (
            SELECT head.id FROM playlist_tracks head
            INNER JOIN tracks covered ON covered.id = head.track_id
            WHERE head.playlist_id = p.id AND covered.artwork_uri IS NOT NULL AND covered.is_hidden = 0
            ORDER BY head.position ASC, head.id ASC
            LIMIT :headSize
        )
        ORDER BY p.id ASC, pt.position ASC, pt.id ASC
    """,
    )
    fun observePlaylistArtwork(headSize: Int = ARTWORK_HEAD_SIZE): Flow<List<PlaylistArtworkRow>>

    /** The first [limit] distinct covers in the playlist's order: all a mosaic draws, read without the rows. */
    @Query(
        """
        SELECT t.artwork_uri FROM playlist_tracks pt
        INNER JOIN tracks t ON t.id = pt.track_id
        WHERE pt.playlist_id = :playlistId AND t.artwork_uri IS NOT NULL AND t.is_hidden = 0
        GROUP BY t.artwork_uri
        ORDER BY MIN(pt.position)
        LIMIT :limit
    """,
    )
    suspend fun getMosaicArtwork(playlistId: Long, limit: Int): List<String>

    @Query("UPDATE playlists SET is_pinned = :pinned, updated_at = :now WHERE id = :playlistId")
    suspend fun setPinned(playlistId: Long, pinned: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE playlists SET sort_order = :sortOrder WHERE id = :playlistId")
    suspend fun updateSortOrder(playlistId: Long, sortOrder: Int)

    @Query("SELECT MAX(position) FROM playlist_tracks WHERE playlist_id = :playlistId")
    suspend fun getMaxPosition(playlistId: Long): Int?

    /** Deleted playlists included: their counts must still be right if the delete is undone. */
    @Query("SELECT DISTINCT playlist_id FROM playlist_tracks WHERE track_id IN (:trackIds)")
    suspend fun getPlaylistIdsContaining(trackIds: List<Long>): List<Long>

    /** Count and duration of the visible entries, recomputed in the one statement that stores them. */
    @Query(
        """
        UPDATE playlists SET
            track_count = (
                SELECT COUNT(*) FROM playlist_tracks pt JOIN tracks t ON t.id = pt.track_id
                WHERE pt.playlist_id = :playlistId AND t.is_hidden = 0
            ),
            total_duration = (
                SELECT COALESCE(SUM(t.duration), 0) FROM playlist_tracks pt JOIN tracks t ON t.id = pt.track_id
                WHERE pt.playlist_id = :playlistId AND t.is_hidden = 0
            ),
            updated_at = :now
        WHERE id = :playlistId
    """,
    )
    suspend fun refreshCounts(playlistId: Long, now: Long = System.currentTimeMillis())

    /** Same, but leaves updated_at alone: a background smart-playlist refresh is not a user edit. */
    @Query(
        """
        UPDATE playlists SET
            track_count = (
                SELECT COUNT(*) FROM playlist_tracks pt JOIN tracks t ON t.id = pt.track_id
                WHERE pt.playlist_id = :playlistId AND t.is_hidden = 0
            ),
            total_duration = (
                SELECT COALESCE(SUM(t.duration), 0) FROM playlist_tracks pt JOIN tracks t ON t.id = pt.track_id
                WHERE pt.playlist_id = :playlistId AND t.is_hidden = 0
            )
        WHERE id = :playlistId
    """,
    )
    suspend fun refreshCountsQuietly(playlistId: Long)

    /**
     * [refreshCountsQuietly] for every playlist whose stored numbers differ from its entries.
     * The others are not written, so their observers are not notified.
     */
    @Query(
        """
        UPDATE playlists SET
            track_count = (
                SELECT COUNT(*) FROM playlist_tracks pt JOIN tracks t ON t.id = pt.track_id
                WHERE pt.playlist_id = playlists.id AND t.is_hidden = 0
            ),
            total_duration = (
                SELECT COALESCE(SUM(t.duration), 0) FROM playlist_tracks pt JOIN tracks t ON t.id = pt.track_id
                WHERE pt.playlist_id = playlists.id AND t.is_hidden = 0
            )
        WHERE track_count != (
                SELECT COUNT(*) FROM playlist_tracks pt JOIN tracks t ON t.id = pt.track_id
                WHERE pt.playlist_id = playlists.id AND t.is_hidden = 0
            )
            OR total_duration != (
                SELECT COALESCE(SUM(t.duration), 0) FROM playlist_tracks pt JOIN tracks t ON t.id = pt.track_id
                WHERE pt.playlist_id = playlists.id AND t.is_hidden = 0
            )
    """,
    )
    suspend fun refreshOutdatedCounts(): Int

    @Query(
        "UPDATE playlists SET name = :name, name_key = :nameKey, description = :description, updated_at = :now " +
            "WHERE id = :playlistId",
    )
    suspend fun updatePlaylistInfo(
        playlistId: Long,
        name: String,
        description: String?,
        now: Long = System.currentTimeMillis(),
        nameKey: String = name.toSortKey(),
    )

    /** Leaves updated_at alone: the playlist list is ordered by it, and a re-sort is not an edit. */
    @Query("UPDATE playlists SET sort_mode = :sortMode WHERE id = :playlistId")
    suspend fun updateSortMode(playlistId: Long, sortMode: String)

    @Query("UPDATE playlists SET icon = :icon, updated_at = :now WHERE id = :playlistId")
    suspend fun updateIcon(playlistId: Long, icon: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE playlists SET cover_uri = :coverUri, updated_at = :now WHERE id = :playlistId")
    suspend fun updateCoverUri(playlistId: Long, coverUri: String?, now: Long = System.currentTimeMillis())

    @Query("UPDATE playlists SET smart_rules = :rules, updated_at = :now WHERE id = :playlistId")
    suspend fun updateSmartRules(playlistId: Long, rules: String, now: Long = System.currentTimeMillis())

    @RawQuery
    suspend fun querySmartTracks(query: SupportSQLiteQuery): List<TrackEntity>

    /** The same rules for the ids alone: what a stored result and a playback need. */
    @RawQuery
    suspend fun querySmartIds(query: SupportSQLiteQuery): List<Long>

    @Query("SELECT * FROM playlists WHERE is_deleted = 0 ORDER BY updated_at DESC")
    suspend fun getAllPlaylistsList(): List<PlaylistEntity>

    @Query("SELECT * FROM playlists WHERE is_deleted = 0 ORDER BY updated_at DESC LIMIT :limit OFFSET :offset")
    suspend fun getPlaylistsPage(limit: Int, offset: Int): List<PlaylistEntity>

    /** Pinned first, then recently changed; only the columns a launcher shortcut shows. */
    @Query(
        """
        SELECT id, name, cover_uri AS coverUri, icon, is_smart AS isSmart FROM playlists
        WHERE is_deleted = 0
        ORDER BY is_pinned DESC, updated_at DESC, id DESC
        LIMIT :limit
    """,
    )
    fun observeShortcutPlaylists(limit: Int): Flow<List<PlaylistShortcut>>

    @Query(
        "SELECT id, name, cover_uri AS coverUri, icon, is_smart AS isSmart FROM playlists " +
            "WHERE id = :id AND is_deleted = 0",
    )
    suspend fun getShortcutPlaylist(id: Long): PlaylistShortcut?

    /** Includes playlists pending an undo. */
    @Query("SELECT id FROM playlists")
    fun observeStoredIds(): Flow<List<Long>>

    @Query("SELECT * FROM playlists WHERE name = :name AND is_deleted = 0 LIMIT 1")
    suspend fun getByName(name: String): PlaylistEntity?

    private companion object {
        const val ARTWORK_HEAD_SIZE = 8
    }
}

data class PlaylistArtworkRow(val playlistId: Long, val artworkUri: String)

data class PlaylistEntryRef(val entryId: Long, val trackId: Long)

data class EntryPosition(val id: Long, val position: Int)

data class PlaylistCover(val id: Long, val coverUri: String)

data class PlaylistShortcut(
    val id: Long,
    val name: String,
    val coverUri: String?,
    val icon: String,
    val isSmart: Boolean,
)
