package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions

/**
 * Full-text index over [TrackEntity]; `unicode61` folds Cyrillic, which LIKE and NOCASE do not. No
 * `remove_diacritics=2`: it needs SQLite 3.27 (API 30). `file_name` is left out, or "mp3" would match
 * the whole library; the GLOB fallback scans it instead.
 */
@Fts4(
    contentEntity = TrackEntity::class,
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
    tokenizerArgs = ["remove_diacritics=1"],
)
@Entity(tableName = "tracks_fts")
data class TrackFtsEntity(
    val title: String,
    val artist: String,
    val album: String?,
    @ColumnInfo(name = "album_artist")
    val albumArtist: String?,
    val genre: String?,
    val composer: String?,
    val lyricist: String?,
    val conductor: String?,
    val orchestra: String?,
    val work: String?,
)
