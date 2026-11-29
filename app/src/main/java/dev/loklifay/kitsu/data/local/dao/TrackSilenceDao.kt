package dev.loklifay.kitsu.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import dev.loklifay.kitsu.data.local.entity.TrackSilenceEntity

@Dao
interface TrackSilenceDao {

    @Query("SELECT * FROM track_silence WHERE track_id = :trackId")
    suspend fun getByTrackId(trackId: Long): TrackSilenceEntity?

    /** Boundaries of many tracks at once, each with the track length that tells whether they are plausible. */
    @Query(
        """
        SELECT track_silence.*, tracks.duration AS track_duration FROM track_silence
        JOIN tracks ON tracks.id = track_silence.track_id
        WHERE track_silence.track_id IN (:trackIds)
    """,
    )
    suspend fun getWithDurations(trackIds: List<Long>): List<StoredSilence>

    /** Selected through `tracks`, so a track deleted during analysis is not written. */
    @Query(
        """
        INSERT OR REPLACE INTO track_silence (track_id, silence_start_ms, silence_end_ms, threshold_db)
        SELECT id, :silenceStartMs, :silenceEndMs, :thresholdDb FROM tracks WHERE id = :trackId
    """,
    )
    suspend fun save(trackId: Long, silenceStartMs: Long, silenceEndMs: Long, thresholdDb: Int)

    @Query("DELETE FROM track_silence WHERE track_id IN (SELECT id FROM tracks WHERE file_path IN (:filePaths))")
    suspend fun deleteByFilePaths(filePaths: List<String>)
}

data class StoredSilence(
    @Embedded val silence: TrackSilenceEntity,
    @ColumnInfo(name = "track_duration") val durationMs: Long,
)
