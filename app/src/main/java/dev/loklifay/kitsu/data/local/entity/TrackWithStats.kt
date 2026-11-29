package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded

/**
 * A track with its playback counters. The counters are nullable: the join is a LEFT one and an unplayed
 * track has no `track_stats` row.
 */
data class TrackWithStats(
    @Embedded val track: TrackEntity,
    @ColumnInfo(name = "play_count") val playCount: Int?,
    @ColumnInfo(name = "last_played_at") val lastPlayedAt: Long?,
    @ColumnInfo(name = "saved_position") val savedPosition: Long?,
)
