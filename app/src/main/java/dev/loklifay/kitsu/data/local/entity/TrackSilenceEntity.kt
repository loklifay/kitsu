package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * Where a track's audible content starts and ends, kept out of `tracks` for the same reason as
 * [TrackStatsEntity]. [thresholdDb] is null on rows found before v25, which are analysed again.
 */
@Entity(
    tableName = "track_silence",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class TrackSilenceEntity(
    @PrimaryKey
    @ColumnInfo(name = "track_id")
    val trackId: Long,
    @ColumnInfo(name = "silence_start_ms")
    val silenceStartMs: Long,
    @ColumnInfo(name = "silence_end_ms")
    val silenceEndMs: Long,
    @ColumnInfo(name = "threshold_db")
    val thresholdDb: Int?,
)
