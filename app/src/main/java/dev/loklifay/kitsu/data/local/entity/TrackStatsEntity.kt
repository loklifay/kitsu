package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * What playback writes about a track. Kept out of `tracks`: Room invalidates per table, so a write on every
 * pause would re-run every open library query.
 */
@Entity(
    tableName = "track_stats",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("play_count"),
        Index("last_played_at"),
    ],
)
data class TrackStatsEntity(
    @PrimaryKey
    @ColumnInfo(name = "track_id")
    val trackId: Long,
    @ColumnInfo(name = "play_count")
    val playCount: Int = 0,
    @ColumnInfo(name = "last_played_at")
    val lastPlayedAt: Long? = null,
    @ColumnInfo(name = "saved_position")
    val savedPosition: Long = 0,
)
