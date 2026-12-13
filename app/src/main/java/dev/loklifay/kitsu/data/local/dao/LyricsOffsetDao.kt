package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import dev.loklifay.kitsu.data.local.entity.LyricsOffsetEntity
import kotlinx.coroutines.flow.Flow

/** No row means no offset: a zero is deleted rather than stored. */
@Dao
interface LyricsOffsetDao {

    @Query("SELECT offset_ms FROM lyrics_offsets WHERE track_id = :trackId")
    suspend fun offsetOf(trackId: Long): Long?

    @Query("SELECT offset_ms FROM lyrics_offsets WHERE track_id = :trackId")
    fun observe(trackId: Long): Flow<Long?>

    /** Selected through `tracks`, so a track deleted meanwhile is not written. */
    @Query(
        """
        INSERT OR REPLACE INTO lyrics_offsets (track_id, offset_ms)
        SELECT id, :offsetMs FROM tracks WHERE id = :trackId
    """,
    )
    suspend fun save(trackId: Long, offsetMs: Long)

    @Query("DELETE FROM lyrics_offsets WHERE track_id = :trackId")
    suspend fun clear(trackId: Long)

    @Query("DELETE FROM lyrics_offsets WHERE track_id = :trackId AND offset_ms = :offsetMs")
    suspend fun clearIf(trackId: Long, offsetMs: Long)

    @Query("SELECT * FROM lyrics_offsets")
    suspend fun getAll(): List<LyricsOffsetEntity>

    /** A restore never overrides an offset already set on this device; -1 for each row kept out. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(offsets: List<LyricsOffsetEntity>): List<Long>
}
