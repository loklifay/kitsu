package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.entity.QueueEntity
import dev.loklifay.kitsu.data.local.entity.QueueStateEntity
import dev.loklifay.kitsu.data.local.entity.QueueTrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface QueueDao {

    @Query(
        "SELECT q.id AS id, q.name AS name, q.icon AS icon, " +
            "(SELECT COUNT(*) FROM queue_tracks WHERE queue_id = q.id) AS trackCount " +
            "FROM queues q WHERE q.is_deleted = 0 ORDER BY q.sort_order, q.id",
    )
    fun observeSummaries(): Flow<List<QueueSummary>>

    @Query("SELECT * FROM queues WHERE is_deleted = 0 ORDER BY sort_order, id")
    suspend fun getAll(): List<QueueEntity>

    @Query("SELECT * FROM queues WHERE id = :queueId AND is_deleted = 0")
    suspend fun getById(queueId: Long): QueueEntity?

    /** True for a queue deleted but not purged. */
    @Query("SELECT EXISTS(SELECT 1 FROM queues WHERE id = :queueId)")
    suspend fun exists(queueId: Long): Boolean

    @Insert
    suspend fun insert(queue: QueueEntity): Long

    @Query("UPDATE queues SET name = :name, icon = :icon WHERE id = :queueId")
    suspend fun edit(queueId: Long, name: String, icon: String)

    @Query("UPDATE queues SET is_deleted = :deleted WHERE id = :queueId")
    suspend fun setDeleted(queueId: Long, deleted: Boolean)

    /** Only a row still marked deleted; its tracks and state go with it through the cascade. */
    @Query("DELETE FROM queues WHERE id = :queueId AND is_deleted = 1")
    suspend fun purge(queueId: Long): Int

    @Query("SELECT id FROM queues WHERE is_deleted = 1")
    suspend fun getDeletedIds(): List<Long>

    @Query("SELECT COUNT(*) FROM queues WHERE is_deleted = 0")
    suspend fun count(): Int

    /** False, and nothing deleted, when [queueId] is the only queue left or is already gone. */
    @Transaction
    suspend fun softDeleteUnlessLast(queueId: Long): Boolean {
        if (getById(queueId) == null || count() <= 1) return false
        setDeleted(queueId, true)
        return true
    }

    @Query("SELECT COALESCE(MAX(sort_order), -1) + 1 FROM queues")
    suspend fun nextSortOrder(): Int

    /**
     * The queue's tracks in playing order. Rows whose track was deleted are gone through the
     * cascade, so the positions may have holes; the order is what matters, not the numbers.
     */
    @Query(
        "SELECT t.* FROM queue_tracks qt JOIN tracks t ON t.id = qt.track_id " +
            "JOIN queues q ON q.id = qt.queue_id AND q.is_deleted = 0 " +
            "WHERE qt.queue_id = :queueId ORDER BY qt.position",
    )
    suspend fun tracksOf(queueId: Long): List<TrackEntity>

    @Query(
        "SELECT t.*, qt.source_position AS sourcePosition, qt.source_generation AS sourceGeneration " +
            "FROM queue_tracks qt JOIN tracks t ON t.id = qt.track_id " +
            "JOIN queues q ON q.id = qt.queue_id AND q.is_deleted = 0 " +
            "WHERE qt.queue_id = :queueId ORDER BY qt.position",
    )
    suspend fun entriesOf(queueId: Long): List<QueuedTrackEntity>

    @Query("SELECT track_id FROM queue_tracks WHERE queue_id = :queueId ORDER BY position")
    suspend fun trackIdsOf(queueId: Long): List<Long>

    @Query(
        "SELECT track_id AS trackId, source_position AS sourcePosition, source_generation AS sourceGeneration " +
            "FROM queue_tracks " +
            "WHERE queue_id = :queueId ORDER BY position",
    )
    suspend fun rowsOf(queueId: Long): List<QueueRow>

    @Query("DELETE FROM queue_tracks WHERE queue_id = :queueId")
    suspend fun clearTracks(queueId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTracks(rows: List<QueueTrackEntity>)

    @Query("SELECT id FROM tracks WHERE id IN (:trackIds)")
    suspend fun existingTrackIds(trackIds: List<Long>): List<Long>

    /**
     * One transaction, so readers never see an empty queue.
     * Rows of tracks deleted meanwhile are left out: the foreign key would refuse the whole write.
     */
    @Transaction
    suspend fun replaceTracks(queueId: Long, rows: List<QueueRow>) {
        val place = stateOf(queueId)
        val existing = rows.map { it.trackId }.distinct().chunked(SQL_BIND_CHUNK)
            .flatMapTo(HashSet()) { existingTrackIds(it) }
        clearTracks(queueId)
        insertTracks(
            rows.filter { it.trackId in existing }.mapIndexed { position, row ->
                QueueTrackEntity(
                    queueId = queueId,
                    trackId = row.trackId,
                    position = position,
                    sourcePosition = row.sourcePosition,
                    sourceGeneration = row.sourceGeneration,
                )
            },
        )
        if (place != null) updatePosition(queueId, place.currentIndex, place.positionMs)
    }

    /**
     * `current_index` holds a row's `position`; this returns it as an index into the rows left.
     * When that row's track was deleted, the next row is returned, from its start.
     */
    @Query(
        "SELECT s.queue_id AS queue_id, " +
            "(SELECT COUNT(*) FROM queue_tracks qt " +
            "WHERE qt.queue_id = s.queue_id AND qt.position < s.current_index) AS current_index, " +
            "CASE WHEN EXISTS(SELECT 1 FROM queue_tracks qt " +
            "WHERE qt.queue_id = s.queue_id AND qt.position = s.current_index) " +
            "THEN s.position_ms ELSE 0 END AS position_ms, " +
            "s.playback_source AS playback_source " +
            "FROM queue_state s WHERE s.queue_id = :queueId",
    )
    suspend fun stateOf(queueId: Long): QueueStateEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertState(state: QueueStateEntity)

    /** [index] counts the rows as they stand; past the last one it is stored as given. */
    @Query(
        "UPDATE queue_state SET position_ms = :positionMs, current_index = COALESCE(" +
            "(SELECT position FROM queue_tracks WHERE queue_id = :queueId ORDER BY position LIMIT 1 OFFSET :index), " +
            ":index) WHERE queue_id = :queueId",
    )
    suspend fun updatePosition(queueId: Long, index: Int, positionMs: Long)

    @Query("UPDATE queue_state SET playback_source = :source WHERE queue_id = :queueId")
    suspend fun updateSource(queueId: Long, source: String)

    /**
     * The row has two writers (the service records playback state, the app the source list), so each
     * updates only its own columns.
     */
    @Transaction
    suspend fun savePosition(queueId: Long, index: Int, positionMs: Long) {
        insertState(QueueStateEntity(queueId))
        updatePosition(queueId, index, positionMs)
    }

    @Transaction
    suspend fun saveSource(queueId: Long, source: String) {
        insertState(QueueStateEntity(queueId))
        updateSource(queueId, source)
    }
}

/** What the queue switcher shows: a name, its icon and how much is in it. */
data class QueueSummary(val id: Long, val name: String, val icon: String, val trackCount: Int)

/** A queue row as written: the track, and its place in one of the queue's source lists when it came from one. */
data class QueueRow(val trackId: Long, val sourcePosition: Int? = null, val sourceGeneration: Long? = null)

data class QueuedTrackEntity(@Embedded val track: TrackEntity, val sourcePosition: Int?, val sourceGeneration: Long?)
