package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import dev.loklifay.kitsu.data.local.entity.SearchHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SearchHistoryDao {

    /**
     * IGNORE, not REPLACE: REPLACE would reset `frequency` to 1. Returns -1 when the query is already in
     * the history.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entry: SearchHistoryEntity): Long

    @Query(
        """
        UPDATE search_history
        SET frequency = frequency + 1, searched_at = :timestamp
        WHERE query = :query
    """,
    )
    suspend fun incrementFrequency(query: String, timestamp: Long = System.currentTimeMillis())

    /** The newest searches made after [after], so rows a pending clear hides do not take up the [limit]. */
    @Query("SELECT * FROM search_history WHERE searched_at > :after ORDER BY searched_at DESC LIMIT :limit")
    fun getRecent(after: Long = Long.MIN_VALUE, limit: Int = 20): Flow<List<SearchHistoryEntity>>

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun deleteByQuery(query: String)

    /** Leaves what was searched after the clear, a repeated old query included: it was stamped again. */
    @Query("DELETE FROM search_history WHERE searched_at <= :clearedAt")
    suspend fun clearUpTo(clearedAt: Long)

    @Query(
        """
        DELETE FROM search_history
        WHERE id NOT IN (SELECT id FROM search_history ORDER BY searched_at DESC LIMIT :keep)
    """,
    )
    suspend fun trimOldEntries(keep: Int = 100)
}
