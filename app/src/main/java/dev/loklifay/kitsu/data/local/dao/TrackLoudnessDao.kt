package dev.loklifay.kitsu.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import dev.loklifay.kitsu.data.local.entity.TrackLoudnessEntity
import dev.loklifay.kitsu.util.DecodeSpan
import kotlinx.coroutines.flow.Flow

/**
 * Rows count only while their `date_modified` matches the track's, like `track_replay_gain`. Hidden tracks
 * are neither measured nor part of an album's gain. The blocking reads serve `ReplayGainState` on the sink thread.
 */
@Dao
interface TrackLoudnessDao {

    @Query(
        """
        SELECT track_loudness.* FROM track_loudness
        JOIN tracks ON tracks.id = track_loudness.track_id AND tracks.date_modified = track_loudness.date_modified
        WHERE track_loudness.track_id = :trackId
    """,
    )
    fun track(trackId: Long): TrackLoudnessEntity?

    @Query(
        """
        SELECT
            track_loudness.track_id IS NOT NULL AS measured,
            (track_replay_gain.track_gain_db IS NOT NULL OR track_replay_gain.album_gain_db IS NOT NULL) AS tagged,
            track_loudness.histogram AS histogram,
            track_loudness.peak AS peak
        FROM tracks
        LEFT JOIN track_loudness ON track_loudness.track_id = tracks.id
            AND track_loudness.date_modified = tracks.date_modified
        LEFT JOIN track_replay_gain ON track_replay_gain.track_id = tracks.id
            AND track_replay_gain.date_modified = tracks.date_modified
        WHERE tracks.album_id = :albumId AND tracks.is_hidden = 0
    """,
    )
    fun albumTracks(albumId: Long): List<AlbumTrackRow>

    @Query(
        """
        SELECT id AS track_id, file_path, date_modified, cue_track, cue_start_us, cue_end_us FROM tracks WHERE id = :trackId
    """,
    )
    suspend fun candidate(trackId: Long): LoudnessCandidate?

    /**
     * Album by album and in track order, so an album's gain is ready as soon as possible. Tagged files
     * wait only when [includeTagged]: the measurement is then trusted over the tags.
     */
    @Query(
        """
        SELECT tracks.id AS track_id, tracks.file_path AS file_path, tracks.date_modified AS date_modified,
            tracks.cue_track AS cue_track, tracks.cue_start_us AS cue_start_us, tracks.cue_end_us AS cue_end_us
        FROM tracks
        LEFT JOIN track_loudness ON track_loudness.track_id = tracks.id
            AND track_loudness.date_modified = tracks.date_modified
        LEFT JOIN track_replay_gain ON track_replay_gain.track_id = tracks.id
            AND track_replay_gain.date_modified = tracks.date_modified
        WHERE tracks.is_hidden = 0 AND track_loudness.track_id IS NULL AND (:includeTagged
            OR (track_replay_gain.track_gain_db IS NULL AND track_replay_gain.album_gain_db IS NULL))
        ORDER BY tracks.album_id, tracks.disc_number, tracks.track_number, tracks.id
    """,
    )
    suspend fun pending(includeTagged: Boolean): List<LoudnessCandidate>

    @Query(
        """
        SELECT
            COALESCE(SUM(track_loudness.integrated_lufs IS NOT NULL), 0) AS measured,
            COALESCE(SUM(track_loudness.track_id IS NULL AND (:includeTagged OR (track_replay_gain.track_gain_db IS NULL
                AND track_replay_gain.album_gain_db IS NULL))), 0) AS waiting
        FROM tracks
        LEFT JOIN track_loudness ON track_loudness.track_id = tracks.id
            AND track_loudness.date_modified = tracks.date_modified
        LEFT JOIN track_replay_gain ON track_replay_gain.track_id = tracks.id
            AND track_replay_gain.date_modified = tracks.date_modified
        WHERE tracks.is_hidden = 0
    """,
    )
    fun observeCoverage(includeTagged: Boolean): Flow<LoudnessCoverage>

    /** Measured tracks among [trackIds], in album and track order, with the gains their tags hold now. */
    @Query(
        """
        SELECT $WRITE_TARGET_COLUMNS FROM tracks
        JOIN track_loudness ON track_loudness.track_id = tracks.id
            AND track_loudness.date_modified = tracks.date_modified
        LEFT JOIN track_replay_gain ON track_replay_gain.track_id = tracks.id
            AND track_replay_gain.date_modified = tracks.date_modified
        WHERE tracks.id IN (:trackIds) AND track_loudness.integrated_lufs IS NOT NULL
        ORDER BY tracks.album_id, tracks.disc_number, tracks.track_number, tracks.id
    """,
    )
    suspend fun writeTargets(trackIds: List<Long>): List<LoudnessWriteTarget>

    @Query(
        """
        SELECT $WRITE_TARGET_COLUMNS FROM tracks
        JOIN track_loudness ON track_loudness.track_id = tracks.id
            AND track_loudness.date_modified = tracks.date_modified
        LEFT JOIN track_replay_gain ON track_replay_gain.track_id = tracks.id
            AND track_replay_gain.date_modified = tracks.date_modified
        WHERE tracks.is_hidden = 0 AND track_loudness.integrated_lufs IS NOT NULL
        ORDER BY tracks.album_id, tracks.disc_number, tracks.track_number, tracks.id
    """,
    )
    suspend fun allWriteTargets(): List<LoudnessWriteTarget>

    /**
     * Keeps a measurement across a rewrite that changed the file's tags but not its audio, so the file
     * is not decoded again for the new `date_modified`.
     */
    @Query("UPDATE track_loudness SET date_modified = :to WHERE track_id = :trackId AND date_modified = :from")
    suspend fun carryOver(trackId: Long, from: Long, to: Long)

    /** Only for the file and version that was decoded: one moved or edited meanwhile is measured again. */
    @Query(
        """
        INSERT OR REPLACE INTO track_loudness (track_id, date_modified, integrated_lufs, peak, histogram)
        SELECT id, date_modified, :integratedLufs, :peak, :histogram FROM tracks
        WHERE id = :trackId AND date_modified = :dateModified AND file_path = :filePath
    """,
    )
    suspend fun save(
        trackId: Long,
        dateModified: Long,
        filePath: String,
        integratedLufs: Double?,
        peak: Float?,
        histogram: ByteArray?,
    )
}

private const val WRITE_TARGET_COLUMNS = """
    tracks.id AS track_id, tracks.file_path AS file_path, tracks.date_modified AS date_modified,
    tracks.album_id AS album_id, tracks.cue_track AS cue_track, tracks.cue_sheet AS cue_sheet,
    tracks.file_size AS file_size, track_loudness.integrated_lufs AS integrated_lufs, track_loudness.peak AS peak,
    track_replay_gain.track_gain_db AS tag_track_gain_db, track_replay_gain.album_gain_db AS tag_album_gain_db
"""

class AlbumTrackRow(
    @ColumnInfo(name = "measured") val measured: Boolean,
    @ColumnInfo(name = "tagged") val tagged: Boolean,
    @ColumnInfo(name = "histogram") val histogram: ByteArray?,
    @ColumnInfo(name = "peak") val peak: Float?,
)

data class LoudnessCandidate(
    @ColumnInfo(name = "track_id") val trackId: Long,
    @ColumnInfo(name = "file_path") val filePath: String,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
    @ColumnInfo(name = "cue_track") val cueTrack: Int = 0,
    @ColumnInfo(name = "cue_start_us") val cueStartUs: Long = 0,
    @ColumnInfo(name = "cue_end_us") val cueEndUs: Long? = null,
) {
    val span: DecodeSpan get() = if (cueTrack > 0) DecodeSpan(cueStartUs, cueEndUs) else DecodeSpan.WHOLE
}

/** A measured track whose tags could take the measurement; the tag gains are null when absent or unread. */
data class LoudnessWriteTarget(
    @ColumnInfo(name = "track_id") val trackId: Long,
    @ColumnInfo(name = "file_path") val filePath: String,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
    @ColumnInfo(name = "album_id") val albumId: Long?,
    @ColumnInfo(name = "cue_track") val cueTrack: Int,
    @ColumnInfo(name = "cue_sheet") val cueSheet: String?,
    @ColumnInfo(name = "file_size") val fileSize: Long,
    @ColumnInfo(name = "integrated_lufs") val integratedLufs: Double,
    @ColumnInfo(name = "peak") val peak: Float?,
    @ColumnInfo(name = "tag_track_gain_db") val tagTrackGainDb: Float?,
    @ColumnInfo(name = "tag_album_gain_db") val tagAlbumGainDb: Float?,
) {
    val tagged: Boolean get() = tagTrackGainDb != null || tagAlbumGainDb != null
}

/** [waiting] counts tracks whose tags are not read yet too: until then nobody knows they have none. */
data class LoudnessCoverage(
    @ColumnInfo(name = "measured") val measured: Int = 0,
    @ColumnInfo(name = "waiting") val waiting: Int = 0,
)
