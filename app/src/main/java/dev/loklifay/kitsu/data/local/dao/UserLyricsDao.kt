package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import dev.loklifay.kitsu.data.local.entity.UserLyricsEntity

@Dao
interface UserLyricsDao {

    @Query("SELECT * FROM track_lyrics WHERE track_id = :trackId")
    suspend fun find(trackId: Long): UserLyricsEntity?

    /** At most `SQL_BIND_CHUNK` ids per call. */
    @Query("SELECT * FROM track_lyrics WHERE track_id IN (:trackIds)")
    suspend fun findIn(trackIds: List<Long>): List<UserLyricsEntity>

    /** Selects through `tracks`, so a deleted track is not written; returns -1 then. */
    @Query(
        """
        INSERT OR REPLACE INTO track_lyrics (track_id, lyrics, timed, saved_at)
        SELECT id, :lyrics, :timed, :savedAt FROM tracks WHERE id = :trackId
    """,
    )
    suspend fun insertForTrack(trackId: Long, lyrics: String, timed: Boolean, savedAt: Long): Long

    /** False when `tracks` holds no such row. */
    suspend fun save(trackId: Long, lyrics: String, timed: Boolean, savedAt: Long): Boolean =
        insertForTrack(trackId, lyrics, timed, savedAt) != NOT_INSERTED

    /** [save] while the stored text, or its absence, is still [expected]; false otherwise. */
    @Transaction
    suspend fun saveIf(
        trackId: Long,
        expected: UserLyricsEntity?,
        lyrics: String,
        timed: Boolean,
        savedAt: Long,
    ): Boolean {
        val current = find(trackId)
        if (current?.lyrics != expected?.lyrics || current?.timed != expected?.timed) return false
        return save(trackId, lyrics, timed, savedAt)
    }

    @Query("DELETE FROM lyrics_offsets WHERE track_id = :trackId")
    suspend fun clearOffset(trackId: Long)

    /** [save] of another text; clears the offset, which was set against the old one. */
    @Transaction
    suspend fun replace(trackId: Long, lyrics: String, timed: Boolean, savedAt: Long): Boolean {
        clearOffset(trackId)
        return save(trackId, lyrics, timed, savedAt)
    }

    @Query("UPDATE track_lyrics SET saved_at = :savedAt WHERE track_id = :trackId")
    suspend fun touch(trackId: Long, savedAt: Long)

    @Query("DELETE FROM track_lyrics WHERE track_id = :trackId")
    suspend fun clear(trackId: Long)

    /** The number of rows deleted: none once another version has been saved over [lyrics]. */
    @Query("DELETE FROM track_lyrics WHERE track_id = :trackId AND lyrics = :lyrics AND timed = :timed")
    suspend fun clearIf(trackId: Long, lyrics: String, timed: Boolean): Int

    @Query("SELECT * FROM track_lyrics")
    suspend fun getAll(): List<UserLyricsEntity>

    /** A restore never replaces a version already made on this device; -1 for each row kept out. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(rows: List<UserLyricsEntity>): List<Long>

    private companion object {
        const val NOT_INSERTED = -1L
    }
}
