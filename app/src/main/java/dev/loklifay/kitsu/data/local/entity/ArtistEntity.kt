package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "artists",
    indices = [
        Index(value = ["name"], unique = true),
        Index("name_key"),
    ],
)
data class ArtistEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "artwork_uri")
    val artworkUri: String? = null,
    @ColumnInfo(name = "track_count")
    val trackCount: Int = 0,
    @ColumnInfo(name = "album_count")
    val albumCount: Int = 0,
    @ColumnInfo(name = "name_key", defaultValue = "")
    val nameKey: String = "",
    /** Taken from the tracks' sort tags by `LibraryGraphWriter.refreshSortNames`; the key follows it. */
    @ColumnInfo(name = "name_sort")
    val nameSort: String? = null,
)
