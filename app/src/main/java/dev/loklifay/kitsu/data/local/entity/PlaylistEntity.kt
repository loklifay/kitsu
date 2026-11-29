package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val description: String? = null,
    @ColumnInfo(name = "cover_uri")
    val coverUri: String? = null,
    @ColumnInfo(name = "is_smart")
    val isSmart: Boolean = false,
    @ColumnInfo(name = "smart_rules")
    val smartRules: String? = null,
    @ColumnInfo(name = "track_count")
    val trackCount: Int = 0,
    @ColumnInfo(name = "total_duration")
    val totalDuration: Long = 0,
    @ColumnInfo(name = "is_pinned", defaultValue = "0")
    val isPinned: Boolean = false,
    @ColumnInfo(name = "sort_order", defaultValue = "0")
    val sortOrder: Int = 0,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "name_key", defaultValue = "")
    val nameKey: String = "",
    @ColumnInfo(defaultValue = "")
    val icon: String = "",
    /** A key of the track order the playlist screen shows; blank is the playlist's own order. */
    @ColumnInfo(name = "sort_mode", defaultValue = "")
    val sortMode: String = "",
    /** Deleted but still undoable; purged when the undo is gone. See `PendingDeletions`. */
    @ColumnInfo(name = "is_deleted", defaultValue = "0")
    val isDeleted: Boolean = false,
)
