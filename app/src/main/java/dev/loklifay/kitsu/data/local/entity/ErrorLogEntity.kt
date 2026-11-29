package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "error_logs",
    indices = [
        Index("severity"),
        Index("category"),
        Index("timestamp"),
    ],
)
data class ErrorLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val severity: String,
    val category: String,
    val message: String,
    @ColumnInfo(name = "stack_trace")
    val stackTrace: String? = null,
    val tag: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "device_info")
    val deviceInfo: String? = null,
    @ColumnInfo(name = "app_version")
    val appVersion: String? = null,
    @ColumnInfo(name = "is_fatal")
    val isFatal: Boolean = false,
)
