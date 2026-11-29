package dev.loklifay.kitsu.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import dev.loklifay.kitsu.data.local.entity.TrackReplayGainEntity

/** Blocking on purpose: the audio thread asks, off the main thread, and cannot suspend. */
@Dao
interface TrackReplayGainDao {

    /** The file's path and album, and the stored tags only while they belong to the file as it is now. */
    @Query(
        """
        SELECT tracks.file_path AS file_path, tracks.album_id AS album_id,
            tracks.date_modified AS track_date_modified, tracks.cue_track AS cue_track,
            tracks.cue_sheet AS cue_sheet, track_replay_gain.* FROM tracks
        LEFT JOIN track_replay_gain ON track_replay_gain.track_id = tracks.id
            AND track_replay_gain.date_modified = tracks.date_modified
        WHERE tracks.id = :trackId
    """,
    )
    fun lookup(trackId: Long): StoredReplayGain?

    /**
     * Selected through `tracks`, so a track deleted while its file was read, or a file that changed
     * meanwhile, is not written.
     */
    @Query(
        """
        INSERT OR REPLACE INTO track_replay_gain
            (track_id, date_modified, track_gain_db, track_peak, album_gain_db, album_peak)
        SELECT id, date_modified, :trackGainDb, :trackPeak, :albumGainDb, :albumPeak FROM tracks
        WHERE id = :trackId AND date_modified = :dateModified
    """,
    )
    fun save(
        trackId: Long,
        dateModified: Long,
        trackGainDb: Float?,
        trackPeak: Float?,
        albumGainDb: Float?,
        albumPeak: Float?,
    )
}

data class StoredReplayGain(
    @ColumnInfo(name = "file_path") val filePath: String,
    @ColumnInfo(name = "album_id") val albumId: Long?,
    @ColumnInfo(name = "track_date_modified") val trackDateModified: Long,
    @ColumnInfo(name = "cue_track") val cueTrack: Int,
    @ColumnInfo(name = "cue_sheet") val cueSheet: String?,
    @Embedded val stored: TrackReplayGainEntity?,
)
