package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import dev.loklifay.kitsu.data.local.entity.RadioStationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RadioStationDao {

    @Query("SELECT * FROM radio_stations WHERE is_deleted = 0 ORDER BY sort_order, id")
    fun observeAll(): Flow<List<RadioStationEntity>>

    @Query("SELECT * FROM radio_stations WHERE is_deleted = 0 ORDER BY sort_order, id")
    suspend fun getAllOnce(): List<RadioStationEntity>

    @Query("SELECT * FROM radio_stations WHERE id = :stationId AND is_deleted = 0")
    suspend fun getById(stationId: Long): RadioStationEntity?

    /** The url is unique; a second add of the same stream returns -1. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(station: RadioStationEntity): Long

    /** Deleted rows included: the unique url still belongs to them until they are purged. */
    @Query("SELECT id FROM radio_stations WHERE url = :url")
    suspend fun idOf(url: String): Long?

    @Query("UPDATE radio_stations SET name = :name, url = :url WHERE id = :stationId")
    suspend fun update(stationId: Long, name: String, url: String)

    /**
     * False, and nothing written, when another station holds [url]. A station waiting for its undo gives the
     * url up and is purged, since the unique index would reject the edit.
     */
    @Transaction
    suspend fun updateUnlessTaken(stationId: Long, name: String, url: String): Boolean {
        val owner = idOf(url)
        if (owner != null && owner != stationId && purge(owner) == 0) return false
        update(stationId, name, url)
        return true
    }

    @Query("UPDATE radio_stations SET is_deleted = :deleted WHERE id = :stationId")
    suspend fun setDeleted(stationId: Long, deleted: Boolean)

    /** Only a row still marked deleted: re-adding the stream in the meantime revives it. */
    @Query("DELETE FROM radio_stations WHERE id = :stationId AND is_deleted = 1")
    suspend fun purge(stationId: Long): Int

    @Query("SELECT id FROM radio_stations WHERE is_deleted = 1")
    suspend fun getDeletedIds(): List<Long>

    @Query("UPDATE radio_stations SET last_played_at = :timestamp WHERE id = :stationId")
    suspend fun markPlayed(stationId: Long, timestamp: Long)

    @Query("SELECT COALESCE(MAX(sort_order), -1) + 1 FROM radio_stations")
    suspend fun nextSortOrder(): Int

    @Query("UPDATE radio_stations SET sort_order = :sortOrder WHERE id = :stationId")
    suspend fun setSortOrder(stationId: Long, sortOrder: Int)

    /** [stationIds] in their new order; a station left out keeps its place value. */
    @Transaction
    suspend fun reorder(stationIds: List<Long>) {
        stationIds.forEachIndexed { index, id -> setSortOrder(id, index) }
    }
}
