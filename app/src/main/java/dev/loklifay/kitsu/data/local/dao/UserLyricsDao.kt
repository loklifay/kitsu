package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import dev.loklifay.kitsu.data.local.entity.UserLyricsEntity

@Dao
interface UserLyricsDao {

    @Query("SELECT * FROM track_lyrics WHERE track_id = :trackId")
    suspend fun find(trackId: Long): UserLyricsEntity?

    /** At most `SQL_BIND_CHUNK` ids per call. */
    @Query("SELECT * FROM track_lyrics WHERE track_id IN (:trackIds)")
    suspend fun findIn(trackIds: List<Long>): List<UserLyricsEntity>

    /** Selected through `tracks`, so a track deleted meanwhile is not written. */
    @Query(
        """
        INSERT OR REPLACE INTO track_lyrics (track_id, lyrics, timed, saved_at)
        SELECT id, :lyrics, :timed, :savedAt FROM tracks WHERE id = :trackId
    """,
    )
    suspend fun save(trackId: Long, lyrics: String, timed: Boolean, savedAt: Long)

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
}
