package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import dev.loklifay.kitsu.data.local.entity.QueueSourceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface QueueSourceDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putSource(source: QueueSourceEntity)

    @Transaction
    suspend fun replaceSources(source: QueueSourceEntity) {
        clearSources(source.queueId)
        putSource(source)
    }

    @Query("SELECT * FROM queue_sources WHERE queue_id = :queueId AND generation = :generation")
    suspend fun sourceOf(queueId: Long, generation: Long): QueueSourceEntity?

    @Query("SELECT * FROM queue_sources WHERE queue_id = :queueId")
    suspend fun sourcesOf(queueId: Long): List<QueueSourceEntity>

    @Query("SELECT generation FROM queue_sources WHERE queue_id = :queueId")
    suspend fun generationsOf(queueId: Long): List<Long>

    @Query("DELETE FROM queue_sources WHERE queue_id = :queueId")
    suspend fun clearSources(queueId: Long)

    @Query("DELETE FROM queue_sources WHERE queue_id = :queueId AND generation IN (:generations)")
    suspend fun deleteSources(queueId: Long, generations: List<Long>)

    @Query("UPDATE queue_sources SET shuffle_seed = :seed WHERE queue_id = :queueId AND generation = :generation")
    suspend fun updateSourceSeed(queueId: Long, generation: Long, seed: Long?)

    @Query(
        "UPDATE queue_sources SET remaining = :remaining, earlier = :earlier " +
            "WHERE queue_id = :queueId AND generation = :generation",
    )
    suspend fun updateSourceWindow(queueId: Long, generation: Long, remaining: Int, earlier: Int)

    @Query(
        "SELECT generation, remaining, earlier, playback_source AS playbackSource FROM queue_sources " +
            "WHERE queue_id = :queueId",
    )
    fun observeSourceWindows(queueId: Long): Flow<List<SourceWindowRow>>
}

/**
 * How much of a long list in the queue lies outside the player's window: still to come, and before
 * it. -1 for a walk that wraps round, which has neither end.
 */
data class SourceWindow(val remaining: Int, val earlier: Int)

data class SourceWindowRow(val generation: Long, val remaining: Int, val earlier: Int, val playbackSource: String)
