package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions

/**
 * Full-text index over cached lyrics; LIKE is slow on whole texts and case-sensitive for Cyrillic.
 * `snippet()` gives the matched line.
 */
@Fts4(
    contentEntity = LyricsCacheEntity::class,
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
    tokenizerArgs = ["remove_diacritics=1"],
)
@Entity(tableName = "lyrics_fts")
data class LyricsFtsEntity(
    val title: String,
    val artist: String,
    @ColumnInfo(name = "plain_lyrics")
    val plainLyrics: String?,
    @ColumnInfo(name = "synced_lyrics")
    val syncedLyrics: String?,
)
