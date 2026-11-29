package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * A track's ReplayGain tags as read from the file, kept out of `tracks` like [TrackSilenceEntity] since it is
 * written during playback. A row holds only while [dateModified] matches the track's.
 */
@Entity(
    tableName = "track_replay_gain",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class TrackReplayGainEntity(
    @PrimaryKey
    @ColumnInfo(name = "track_id")
    val trackId: Long,
    @ColumnInfo(name = "date_modified")
    val dateModified: Long,
    @ColumnInfo(name = "track_gain_db")
    val trackGainDb: Float?,
    @ColumnInfo(name = "track_peak")
    val trackPeak: Float?,
    @ColumnInfo(name = "album_gain_db")
    val albumGainDb: Float?,
    @ColumnInfo(name = "album_peak")
    val albumPeak: Float?,
)
