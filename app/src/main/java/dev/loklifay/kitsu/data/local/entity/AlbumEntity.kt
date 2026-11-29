package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * [folderPath] is empty when "folders as separate albums" is off, which keeps the unique index equivalent to
 * (name, artist). It is "" rather than NULL because SQLite treats NULLs in a unique index as distinct.
 */
@Entity(
    tableName = "albums",
    indices = [
        Index(value = ["name", "artist", "folder_path"], unique = true),
        Index("name_key"),
    ],
)
data class AlbumEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val artist: String? = null,
    @ColumnInfo(name = "album_artist")
    val albumArtist: String? = null,
    val year: Int? = null,
    @ColumnInfo(name = "artwork_uri")
    val artworkUri: String? = null,
    @ColumnInfo(name = "track_count")
    val trackCount: Int = 0,
    @ColumnInfo(name = "total_duration")
    val totalDuration: Long = 0,
    @ColumnInfo(name = "date_added")
    val dateAdded: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "folder_path", defaultValue = "")
    val folderPath: String = "",
    @ColumnInfo(name = "name_key", defaultValue = "")
    val nameKey: String = "",
    @ColumnInfo(name = "artist_key")
    val artistKey: String? = null,
    /** Taken from the tracks' sort tags by `LibraryGraphWriter.refreshSortNames`; the keys follow them. */
    @ColumnInfo(name = "name_sort")
    val nameSort: String? = null,
    @ColumnInfo(name = "artist_sort")
    val artistSort: String? = null,
)
