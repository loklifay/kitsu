package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Offline ListenBrainz listens, kept until connectivity returns.
 */
@Entity(tableName = "scrobble_queue")
data class ScrobbleQueueEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "artist")
    val artist: String,

    @ColumnInfo(name = "album")
    val album: String? = null,

    @ColumnInfo(name = "duration_seconds")
    val durationSeconds: Int? = null,

    @ColumnInfo(name = "timestamp")
    val timestamp: Long,

    /** Not read: a listen stays queued however many times sending it failed. */
    @ColumnInfo(name = "retry_count")
    val retryCount: Int = 0,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),

    /** The track's MusicBrainz identifiers at the time it was heard, `;`-joined where several. */
    @ColumnInfo(name = "recording_mbid")
    val recordingMbid: String? = null,

    @ColumnInfo(name = "release_mbid")
    val releaseMbid: String? = null,

    @ColumnInfo(name = "release_group_mbid")
    val releaseGroupMbid: String? = null,

    @ColumnInfo(name = "track_mbid")
    val trackMbid: String? = null,

    @ColumnInfo(name = "artist_mbids")
    val artistMbids: String? = null,

    @ColumnInfo(name = "work_mbids")
    val workMbids: String? = null,
)
