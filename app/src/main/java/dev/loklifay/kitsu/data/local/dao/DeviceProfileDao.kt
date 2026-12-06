package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceProfileDao {

    @Query("SELECT * FROM device_profiles ORDER BY lastConnected DESC")
    fun getAllProfiles(): Flow<List<DeviceProfileEntity>>

    @Query("SELECT * FROM device_profiles WHERE deviceAddress = :address LIMIT 1")
    suspend fun getProfileByAddress(address: String): DeviceProfileEntity?

    @Query("SELECT * FROM device_profiles WHERE deviceAddress = :address LIMIT 1")
    fun observeProfileByAddress(address: String): Flow<DeviceProfileEntity?>

    @Query("SELECT * FROM device_profiles")
    suspend fun getAllProfilesList(): List<DeviceProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: DeviceProfileEntity): Long

    /** -1 when the address has a profile already, which stays as it is. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(profile: DeviceProfileEntity): Long

    @Update
    suspend fun update(profile: DeviceProfileEntity)

    @Delete
    suspend fun delete(profile: DeviceProfileEntity)

    @Query("DELETE FROM device_profiles WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE device_profiles SET lastConnected = :timestamp WHERE deviceAddress = :address")
    suspend fun updateLastConnected(address: String, timestamp: Long)
}
