package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import dev.loklifay.kitsu.data.local.entity.ScrobbleQueueEntity

@Dao
interface ScrobbleQueueDao {

    @Insert
    suspend fun insert(entry: ScrobbleQueueEntity)

    @Query("SELECT * FROM scrobble_queue ORDER BY timestamp ASC LIMIT :limit")
    suspend fun getPending(limit: Int = 50): List<ScrobbleQueueEntity>

    @Query("DELETE FROM scrobble_queue WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE scrobble_queue SET retry_count = retry_count + 1 WHERE id = :id")
    suspend fun incrementRetry(id: Long)

    @Query("DELETE FROM scrobble_queue WHERE retry_count >= :maxRetries")
    suspend fun deleteFailed(maxRetries: Int = 10)
}
