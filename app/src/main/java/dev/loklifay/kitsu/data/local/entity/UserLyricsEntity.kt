package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * The user's own lyrics for a track; they win over every other source. [timed] text is LRC; untimed text is
 * the editor's plain form, where "=" marks a translation. A `.lrc` newer than [savedAt] is offered to the user.
 */
@Entity(
    tableName = "track_lyrics",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class UserLyricsEntity(
    @PrimaryKey
    @ColumnInfo(name = "track_id")
    val trackId: Long,
    @ColumnInfo(name = "lyrics")
    val lyrics: String,
    @ColumnInfo(name = "timed")
    val timed: Boolean,
    @ColumnInfo(name = "saved_at")
    val savedAt: Long,
)
