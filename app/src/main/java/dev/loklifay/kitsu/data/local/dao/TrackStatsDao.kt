package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import dev.loklifay.kitsu.data.local.entity.TrackStatsEntity
import dev.loklifay.kitsu.data.local.entity.TrackWithStats
import kotlinx.coroutines.flow.Flow

/**
 * The playback counters. A row exists only once a track was played or left unfinished; upserts create it.
 */
@Dao
interface TrackStatsDao {

    /**
     * Played tracks left with a resume point short of [maxProgress] of their length, last played first;
     * [excludeId] is the one in the player. Filtered before the limit, so finished ones never crowd it out.
     */
    @Query(
        """
        SELECT t.*, s.play_count, s.last_played_at, s.saved_position FROM tracks t
        INNER JOIN track_stats s ON s.track_id = t.id
        INNER JOIN playback_history h ON t.id = h.track_id
        WHERE t.is_hidden = 0 AND t.id != :excludeId AND t.duration > 0
            AND s.saved_position > 0 AND s.saved_position < t.duration * :maxProgress
        GROUP BY t.id
        ORDER BY MAX(h.played_at) DESC
        LIMIT :limit
    """,
    )
    fun getResumable(excludeId: Long, maxProgress: Float, limit: Int): Flow<List<TrackWithStats>>

    @Query("SELECT * FROM track_stats WHERE track_id = :trackId")
    suspend fun getByTrackId(trackId: Long): TrackStatsEntity?

    @Query("SELECT * FROM track_stats WHERE track_id = :trackId")
    fun observeByTrackId(trackId: Long): Flow<TrackStatsEntity?>

    @Transaction
    suspend fun incrementPlayCount(trackId: Long, timestamp: Long = System.currentTimeMillis()) {
        ensureRow(trackId)
        addPlay(trackId, timestamp)
    }

    @Transaction
    suspend fun updateSavedPosition(trackId: Long, positionMs: Long) {
        ensureRow(trackId)
        setSavedPosition(trackId, positionMs)
    }

    /** `ON CONFLICT ... DO UPDATE` needs SQLite 3.24; API 26-29 ship 3.18-3.22, so the upserts insert, then update. */
    @Query(
        """
        INSERT OR IGNORE INTO track_stats (track_id, play_count, last_played_at, saved_position)
        VALUES (:trackId, 0, NULL, 0)
    """,
    )
    suspend fun ensureRow(trackId: Long)

    @Query(
        "UPDATE track_stats SET play_count = play_count + 1, last_played_at = :timestamp WHERE track_id = :trackId",
    )
    suspend fun addPlay(trackId: Long, timestamp: Long)

    @Query("UPDATE track_stats SET saved_position = :positionMs WHERE track_id = :trackId")
    suspend fun setSavedPosition(trackId: Long, positionMs: Long)

    @Query("UPDATE track_stats SET saved_position = 0 WHERE track_id = :trackId")
    suspend fun clearSavedPosition(trackId: Long)

    @Query("DELETE FROM track_stats")
    suspend fun deleteAll()

    @Query("SELECT * FROM track_stats")
    suspend fun getAll(): List<TrackStatsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rows: List<TrackStatsEntity>)

    /**
     * Where each unfinished track was left. Kept apart from the library lists: joining `track_stats`
     * into them would re-run them on every play.
     */
    @Query("SELECT track_id AS trackId, saved_position AS savedPositionMs FROM track_stats WHERE saved_position > 0")
    fun observeResumePoints(): Flow<List<ResumePoint>>
}

/** How far into a track playback stopped; see [TrackStatsDao.observeResumePoints]. */
data class ResumePoint(val trackId: Long, val savedPositionMs: Long)
