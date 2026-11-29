package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import dev.loklifay.kitsu.data.local.entity.EqPresetEntity
import dev.loklifay.kitsu.data.search.toSortKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Dao
interface EqPresetDao {

    // A handful of rows: ordered in Kotlin, no sort-key column.
    fun observeAll(): Flow<List<EqPresetEntity>> = observeRows().map { it.sortedByName() }

    suspend fun getAll(): List<EqPresetEntity> = getRows().sortedByName()

    @Query("SELECT * FROM eq_presets")
    fun observeRows(): Flow<List<EqPresetEntity>>

    @Query("SELECT * FROM eq_presets")
    suspend fun getRows(): List<EqPresetEntity>

    @Query("SELECT * FROM eq_presets WHERE name = :name")
    suspend fun getByName(name: String): EqPresetEntity?

    /** The name is unique; saving over an existing one replaces its curve. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(preset: EqPresetEntity)

    @Query("DELETE FROM eq_presets WHERE name = :name")
    suspend fun deleteByName(name: String)
}

private fun List<EqPresetEntity>.sortedByName() = sortedBy { it.name.toSortKey() }
