package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "folders",
    indices = [
        Index(value = ["path"], unique = true),
        Index("parent_path"),
        // The folder tree asks, for every folder under a node, whether a hidden one lies above it.
        Index("is_hidden"),
    ],
)
data class FolderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val path: String,
    val name: String,
    @ColumnInfo(name = "parent_path")
    val parentPath: String? = null,
    @ColumnInfo(name = "track_count")
    val trackCount: Int = 0,
    @ColumnInfo(name = "is_hidden")
    val isHidden: Boolean = false,
    @ColumnInfo(name = "is_pinned")
    val isPinned: Boolean = false,
    @ColumnInfo(name = "is_excluded")
    val isExcluded: Boolean = false,
    @ColumnInfo(name = "date_modified")
    val dateModified: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "name_key", defaultValue = "")
    val nameKey: String = "",
)
