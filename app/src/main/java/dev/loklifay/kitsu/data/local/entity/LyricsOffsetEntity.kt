package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * How far the user moved a track's lyrics against its audio; a positive [offsetMs] shows them sooner, as LRC's
 * `[offset:]` does. It applies to whatever text the track resolves to.
 */
@Entity(
    tableName = "lyrics_offsets",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class LyricsOffsetEntity(
    @PrimaryKey
    @ColumnInfo(name = "track_id")
    val trackId: Long,
    @ColumnInfo(name = "offset_ms")
    val offsetMs: Long,
)
