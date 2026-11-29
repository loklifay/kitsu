package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Cached online lyrics, one row per version of a song: folded title and artist plus the track length
 * ([durationMs] 0 means no version), since a live take and the studio cut share the first two.
 */
@Entity(
    tableName = "lyrics_cache",
    indices = [
        Index(value = ["title_key", "artist_key", "duration_ms"], unique = true),
    ],
)
data class LyricsCacheEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "title_key")
    val titleKey: String,

    @ColumnInfo(name = "artist_key")
    val artistKey: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "artist")
    val artist: String,

    @ColumnInfo(name = "album")
    val album: String? = null,

    @ColumnInfo(name = "duration_ms", defaultValue = "0")
    val durationMs: Long = 0,

    @ColumnInfo(name = "synced_lyrics")
    val syncedLyrics: String? = null,

    @ColumnInfo(name = "plain_lyrics")
    val plainLyrics: String? = null,

    @ColumnInfo(name = "provider")
    val provider: String,

    @ColumnInfo(name = "is_instrumental")
    val isInstrumental: Boolean = false,

    @ColumnInfo(name = "cached_at")
    val cachedAt: Long = System.currentTimeMillis(),
)
