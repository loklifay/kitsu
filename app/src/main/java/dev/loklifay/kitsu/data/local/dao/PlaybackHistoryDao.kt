package dev.loklifay.kitsu.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import dev.loklifay.kitsu.data.local.entity.PlaybackHistoryEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/** A fully hidden track leaves the statistics. */
private const val OF_VISIBLE_TRACK = "track_id NOT IN (SELECT id FROM tracks WHERE is_hidden = 1)"

@Dao
interface PlaybackHistoryDao {

    @Insert
    suspend fun insert(entry: PlaybackHistoryEntity): Long

    @Query("DELETE FROM playback_history WHERE played_at < :timestamp")
    suspend fun deleteOlderThan(timestamp: Long)

    @Query("DELETE FROM playback_history")
    suspend fun deleteAll()

    @Insert
    suspend fun insertAll(entries: List<PlaybackHistoryEntity>)

    /** The whole history, for a backup. Row ids stay behind: they mean nothing anywhere else. */
    @Query("SELECT * FROM playback_history ORDER BY played_at")
    suspend fun getAllForBackup(): List<PlaybackHistoryEntity>

    /** What a restore already has, so a second import of the same file adds nothing. */
    @Query("SELECT track_id AS trackId, played_at AS playedAt FROM playback_history")
    suspend fun getPlayKeys(): List<PlayKey>

    @Query(
        "SELECT COALESCE(SUM(duration_played), 0) FROM playback_history " +
            "WHERE played_at BETWEEN :startMs AND :endMs AND in_statistics = 1 AND $OF_VISIBLE_TRACK",
    )
    fun getListeningTimeInRange(startMs: Long, endMs: Long): Flow<Long>

    @Query(
        "SELECT COALESCE(SUM(duration_played), 0) FROM playback_history " +
            "WHERE track_id = :trackId AND in_statistics = 1",
    )
    fun observeListeningTime(trackId: Long): Flow<Long>

    /**
     * Statistics read only rows "Save statistics" kept; a skip adds its seconds to the time and nothing to the
     * plays. [byTime] ranks by time listened, otherwise by plays; the other measure breaks ties.
     */
    @Query(
        """
        SELECT t.*, SUM(h.heard) AS plays, SUM(h.duration_played) AS listenedMs FROM tracks t
        INNER JOIN playback_history h ON t.id = h.track_id
        WHERE h.played_at BETWEEN :startMs AND :endMs AND h.in_statistics = 1 AND t.is_hidden = 0
        GROUP BY t.id
        ORDER BY CASE WHEN :byTime THEN listenedMs ELSE plays END DESC,
            CASE WHEN :byTime THEN plays ELSE listenedMs END DESC
        LIMIT :limit
    """,
    )
    fun getTopTracksInRange(startMs: Long, endMs: Long, limit: Int, byTime: Boolean = true): Flow<List<TrackPlays>>

    /** A play counts for every artist the track credits, as the artists tab does. */
    @Query(
        """
        SELECT a.id AS artistId, a.name AS artist, a.artwork_uri AS artworkUri,
            SUM(h.heard) AS plays, SUM(h.duration_played) AS listenedMs
        FROM playback_history h
        INNER JOIN tracks t ON t.id = h.track_id
        INNER JOIN track_artists ta ON ta.track_id = t.id
        INNER JOIN artists a ON a.id = ta.artist_id
        WHERE h.played_at BETWEEN :startMs AND :endMs AND h.in_statistics = 1 AND t.is_hidden = 0
        GROUP BY a.id
        ORDER BY CASE WHEN :byTime THEN listenedMs ELSE plays END DESC,
            CASE WHEN :byTime THEN plays ELSE listenedMs END DESC
        LIMIT :limit
    """,
    )
    fun getTopArtistsInRange(startMs: Long, endMs: Long, limit: Int, byTime: Boolean = false): Flow<List<ArtistPlays>>

    /** Grouped by album row, so two albums that share a name stay two. */
    @Query(
        """
        SELECT a.id AS albumId, a.name AS album, a.artist AS artist, SUM(h.heard) AS plays,
            SUM(h.duration_played) AS listenedMs,
            COALESCE(NULLIF(a.artwork_uri, ''), MAX(t.artwork_uri)) AS artworkUri
        FROM playback_history h
        INNER JOIN tracks t ON t.id = h.track_id
        INNER JOIN albums a ON a.id = t.album_id
        WHERE h.played_at BETWEEN :startMs AND :endMs AND h.in_statistics = 1 AND t.is_hidden = 0
            AND TRIM(a.name) <> ''
        GROUP BY a.id
        ORDER BY CASE WHEN :byTime THEN listenedMs ELSE plays END DESC,
            CASE WHEN :byTime THEN plays ELSE listenedMs END DESC
        LIMIT :limit
    """,
    )
    fun getTopAlbumsInRange(startMs: Long, endMs: Long, limit: Int, byTime: Boolean = false): Flow<List<AlbumPlays>>

    @Query(
        "SELECT COUNT(DISTINCT track_id) FROM playback_history " +
            "WHERE played_at BETWEEN :startMs AND :endMs AND in_statistics = 1 AND $OF_VISIBLE_TRACK",
    )
    fun getUniqueTrackCountInRange(startMs: Long, endMs: Long): Flow<Int>

    @Query(
        """
        SELECT COALESCE(SUM(heard), 0) AS plays, COALESCE(SUM(duration_played), 0) AS listenedMs,
            COUNT(DISTINCT track_id) AS uniqueTracks
        FROM playback_history
        WHERE played_at BETWEEN :startMs AND :endMs AND in_statistics = 1 AND $OF_VISIBLE_TRACK
    """,
    )
    fun observeTotalsInRange(startMs: Long, endMs: Long): Flow<PlayTotals>

    @RawQuery(observedEntities = [PlaybackHistoryEntity::class, TrackEntity::class])
    fun getBucketTotals(query: SupportSQLiteQuery): Flow<List<BucketTotals>>

    /**
     * Plays and listening time per bucket, empty ones included. Boundaries come from the caller's calendar;
     * `strftime(…, 'localtime')` uses the process's zone and bypasses the index on `played_at`.
     */
    fun observeBucketTotals(boundaries: List<LongRange>): Flow<List<BucketTotals>> {
        if (boundaries.isEmpty()) return flowOf(emptyList())
        val values = boundaries.joinToString(", ") { "(?, ?, ?)" }
        val args = boundaries.flatMapIndexed { index, range -> listOf<Any>(index, range.first, range.last) }
        return getBucketTotals(
            SimpleSQLiteQuery(
                "WITH buckets(idx, start_ms, end_ms) AS (VALUES $values) " +
                    "SELECT b.idx AS bucket, COALESCE(SUM(h.heard), 0) AS plays, " +
                    "COALESCE(SUM(h.duration_played), 0) AS listenedMs " +
                    "FROM buckets b LEFT JOIN playback_history h " +
                    "ON h.played_at BETWEEN b.start_ms AND b.end_ms AND h.in_statistics = 1 AND $OF_VISIBLE_TRACK " +
                    "GROUP BY b.idx ORDER BY b.idx",
                args.toTypedArray(),
            ),
        )
    }

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playback_history h ON t.id = h.track_id
        WHERE t.is_hidden = 0 AND h.in_history = 1
        GROUP BY t.id
        ORDER BY MAX(h.played_at) DESC
        LIMIT :limit
    """,
    )
    suspend fun getRecentTracks(limit: Int = 50): List<dev.loklifay.kitsu.data.local.entity.TrackEntity>

    /**
     * When each play since [startMs] happened. Days are cut in Kotlin: SQLite's `localtime` follows the C
     * library's zone, not necessarily the app's.
     */
    @Query(
        "SELECT played_at FROM playback_history " +
            "WHERE played_at >= :startMs AND in_statistics = 1 AND heard = 1 AND $OF_VISIBLE_TRACK",
    )
    fun observePlayTimesSince(startMs: Long): Flow<List<Long>>

    @Query("SELECT MIN(played_at) FROM playback_history WHERE in_history = 1")
    suspend fun getEarliestPlayedAt(): Long?

    @Query("SELECT MIN(played_at) FROM playback_history WHERE in_statistics = 1 AND $OF_VISIBLE_TRACK")
    fun observeEarliestCountedPlayAt(): Flow<Long?>

    @RawQuery(observedEntities = [PlaybackHistoryEntity::class, TrackEntity::class])
    fun getTracksPlayedInWindows(query: SupportSQLiteQuery): Flow<List<TrackEntity>>

    /**
     * Visible tracks played on this calendar day in earlier years, last played first.
     * `strftime(..., 'localtime')` uses the C library's zone and bypasses the index on `played_at`.
     */
    fun getOnThisDay(month: Int, day: Int, todayStartMs: Long, limit: Int): Flow<List<TrackEntity>> = flow {
        val earliest = getEarliestPlayedAt()
        val windows = earliest?.let { dayWindows(month, day, it, todayStartMs) }.orEmpty()
        if (windows.isEmpty()) {
            emit(emptyList())
            return@flow
        }

        val clause = windows.joinToString(" OR ") { "h.played_at BETWEEN ? AND ?" }
        val args = windows.flatMap { listOf<Any>(it.first, it.last) } + limit
        emitAll(
            getTracksPlayedInWindows(
                SimpleSQLiteQuery(
                    "SELECT t.* FROM tracks t INNER JOIN playback_history h ON t.id = h.track_id " +
                        "WHERE t.is_hidden = 0 AND h.in_history = 1 AND ($clause) " +
                        "GROUP BY t.id ORDER BY MAX(h.played_at) DESC LIMIT ?",
                    args.toTypedArray(),
                ),
            ),
        )
    }

    @Query(
        """
        SELECT h.played_at AS playedAt, h.duration_played AS durationPlayed, h.heard AS heard
        FROM playback_history h
        INNER JOIN tracks t ON t.id = h.track_id
        INNER JOIN track_artists ta ON ta.track_id = h.track_id
        WHERE ta.artist_id = :artistId AND h.played_at BETWEEN :startMs AND :endMs
            AND h.in_statistics = 1 AND t.is_hidden = 0
    """,
    )
    fun observeArtistPlays(artistId: Long, startMs: Long, endMs: Long): Flow<List<PlayInstant>>

    @Query(
        """
        SELECT h.played_at AS playedAt, h.duration_played AS durationPlayed, h.heard AS heard
        FROM playback_history h
        INNER JOIN tracks t ON t.id = h.track_id
        WHERE t.album_id = :albumId AND h.played_at BETWEEN :startMs AND :endMs
            AND h.in_statistics = 1 AND t.is_hidden = 0
    """,
    )
    fun observeAlbumPlays(albumId: Long, startMs: Long, endMs: Long): Flow<List<PlayInstant>>
}

/**
 * One play, for the week the stats card shows. Days are cut in Kotlin: SQL `'localtime'` resolves against
 * the process's zone at query time, not the zone each play happened in.
 */
data class PlayInstant(val playedAt: Long, val durationPlayed: Long, val heard: Boolean = true)

/** Identifies one listen without its row id, which a backup cannot carry anywhere. */
data class PlayKey(val trackId: Long, val playedAt: Long)

data class TrackPlays(
    @Embedded val track: TrackEntity,
    @ColumnInfo(name = "plays") val plays: Int,
    @ColumnInfo(name = "listenedMs") val listenedMs: Long,
)

data class ArtistPlays(
    val artistId: Long,
    val artist: String,
    val artworkUri: String?,
    val plays: Int,
    val listenedMs: Long,
)

data class AlbumPlays(
    val albumId: Long,
    val album: String,
    val artist: String?,
    val plays: Int,
    val listenedMs: Long,
    val artworkUri: String?,
)

data class PlayTotals(val plays: Int, val listenedMs: Long, val uniqueTracks: Int)

/** [bucket] is the index of the range it was asked for. */
data class BucketTotals(val bucket: Int, val plays: Int, val listenedMs: Long)

/**
 * The [month]/[day] of every year the history spans, as `played_at` ranges ending before [untilMs]. Each
 * year uses the zone's own rules, so a 23 or 25 hour DST day is still one day.
 */
internal fun dayWindows(
    month: Int,
    day: Int,
    fromMs: Long,
    untilMs: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): List<LongRange> {
    val firstYear = Instant.ofEpochMilli(fromMs).atZone(zone).year
    val lastYear = Instant.ofEpochMilli(untilMs).atZone(zone).year
    return (firstYear..lastYear).mapNotNull { year ->
        if (!YearMonth.of(year, month).isValidDay(day)) return@mapNotNull null
        val date = LocalDate.of(year, month, day)
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        if (start >= untilMs) null else start..minOf(end, untilMs - 1)
    }
}
