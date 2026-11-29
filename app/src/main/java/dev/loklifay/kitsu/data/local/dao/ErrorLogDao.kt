package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import dev.loklifay.kitsu.data.local.entity.ErrorLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ErrorLogDao {

    @Insert
    suspend fun insert(errorLog: ErrorLogEntity): Long

    /**
     * The newest entries the filters let through, filtered before the cap. [glob] is a case-folding GLOB
     * (`LIKE` folds ASCII only); null searches nothing.
     */
    @Query(
        "SELECT * FROM error_logs WHERE (:severity IS NULL OR severity = :severity) " +
            "AND (:category IS NULL OR category = :category) AND timestamp >= :since " +
            "AND (:glob IS NULL OR message GLOB :glob OR tag GLOB :glob) " +
            "ORDER BY timestamp DESC LIMIT :limit",
    )
    fun observeFiltered(
        severity: String?,
        category: String?,
        since: Long,
        glob: String?,
        limit: Int = SCREEN_PAGE_SIZE,
    ): Flow<List<ErrorLogEntity>>

    @Query("SELECT severity AS name, COUNT(*) AS count FROM error_logs GROUP BY severity")
    fun observeSeverityCounts(): Flow<List<LogCount>>

    @Query("SELECT DISTINCT category FROM error_logs ORDER BY category")
    fun observeCategories(): Flow<List<String>>

    @Query("SELECT * FROM error_logs ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 100): List<ErrorLogEntity>

    @Query("SELECT COUNT(*) FROM error_logs")
    fun getCount(): Flow<Int>

    @Query("DELETE FROM error_logs WHERE timestamp < :before")
    suspend fun deleteOlderThan(before: Long)

    @Query(
        """
        DELETE FROM error_logs
        WHERE id NOT IN (SELECT id FROM error_logs ORDER BY timestamp DESC LIMIT :keep)
    """,
    )
    suspend fun trimTo(keep: Int)

    @Query("DELETE FROM error_logs")
    suspend fun deleteAll()

    private companion object {
        /** How much of the log an observing screen is served at once; capped since every write re-runs it. */
        const val SCREEN_PAGE_SIZE = 300
    }
}

data class LogCount(val name: String, val count: Int)
