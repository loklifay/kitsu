package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "playback_history",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("track_id"),
        Index("played_at"),
    ],
)
data class PlaybackHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "track_id")
    val trackId: Long,
    @ColumnInfo(name = "played_at")
    val playedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "duration_played")
    val durationPlayed: Long = 0,
    @ColumnInfo(name = "completed_playback")
    val completedPlayback: Boolean = false,
    /** Half the track or four minutes: a play, which a skip is not; the time counts either way. */
    @ColumnInfo(name = "heard", defaultValue = "0")
    val heard: Boolean = true,
    /** Shown among recent plays and "on this day"; the "Save history" setting. */
    @ColumnInfo(name = "in_history", defaultValue = "1")
    val inHistory: Boolean = true,
    /** Counted on the statistics screen and the cards; the "Save statistics" setting. */
    @ColumnInfo(name = "in_statistics", defaultValue = "1")
    val inStatistics: Boolean = true,
)
