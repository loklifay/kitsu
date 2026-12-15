package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.local.dao.PlayTotals
import dev.loklifay.kitsu.data.local.dao.PlaybackHistoryDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.data.repository.mapListToDomain
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.util.CalendarDays
import dev.loklifay.kitsu.util.requireOutputStream
import java.io.OutputStreamWriter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class StatisticsService @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val playbackHistoryDao: PlaybackHistoryDao,
    private val trackDao: TrackDao,
    private val calendarDays: CalendarDays,
) {
    private val json = Json { prettyPrint = true }

    fun getStatistics(period: StatsPeriod, metric: StatsMetric): Flow<ListeningStats> =
        combine(totalsOf(period), getTopTracks(period, metric)) { totals, tracks ->
            ListeningStats(
                totalListeningTimeMs = totals.listenedMs,
                topTracks = tracks,
                uniqueTracksPlayed = totals.uniqueTracks,
                period = period,
            )
        }

    private fun totalsOf(period: StatsPeriod): Flow<PlayTotals> =
        startOf(period).flatMapLatest { playbackHistoryDao.observeTotalsInRange(it, Long.MAX_VALUE) }

    fun getTotalTrackCount(): Flow<Int> = trackDao.getTrackCount()

    /** The period's most heard tracks; also what the "top of the period" system playlist plays. */
    fun getTopTracks(period: StatsPeriod, metric: StatsMetric, limit: Int = TOP_LIMIT): Flow<List<TrackPlayStats>> =
        startOf(period)
            .flatMapLatest { playbackHistoryDao.getTopTracksInRange(it, Long.MAX_VALUE, limit, metric.byTime) }
            .mapListToDomain {
                TrackPlayStats(track = it.track.toDomain(), playCount = it.plays, listenedMs = it.listenedMs)
            }

    fun getTopArtists(period: StatsPeriod, metric: StatsMetric, limit: Int = TOP_LIMIT): Flow<List<ArtistPlayStats>> =
        startOf(period)
            .flatMapLatest { playbackHistoryDao.getTopArtistsInRange(it, Long.MAX_VALUE, limit, metric.byTime) }
            .mapListToDomain {
                ArtistPlayStats(
                    artist = it.artist,
                    playCount = it.plays,
                    totalDurationMs = it.listenedMs,
                    artistId = it.artistId,
                    artworkUri = it.artworkUri,
                )
            }

    fun getTopAlbums(period: StatsPeriod, metric: StatsMetric, limit: Int = TOP_LIMIT): Flow<List<AlbumPlayStats>> =
        startOf(period)
            .flatMapLatest { playbackHistoryDao.getTopAlbumsInRange(it, Long.MAX_VALUE, limit, metric.byTime) }
            .mapListToDomain {
                AlbumPlayStats(
                    albumId = it.albumId,
                    album = it.album,
                    artist = it.artist.orEmpty(),
                    playCount = it.plays,
                    artworkUri = it.artworkUri,
                    totalDurationMs = it.listenedMs,
                )
            }

    /** The period's totals beside the same stretch just before it, for the deltas. */
    fun getSummary(period: StatsPeriod): Flow<PeriodSummary> = windowOf(period).flatMapLatest { window ->
        val current = playbackHistoryDao.observeTotalsInRange(window.startMs, Long.MAX_VALUE)
            .map { it.toTotals(window.elapsedDays) }
        val previous = window.previous
            ?.let { range -> playbackHistoryDao.observeTotalsInRange(range.first, range.last) }
            ?.map { it.toTotals(window.previousDays) }
            ?: flowOf(null)
        combine(current, previous) { now, before -> PeriodSummary(now, before) }
    }

    /** Plays and listening time per hour, day, month or year of the period, for its chart. */
    fun getTimeline(period: StatsPeriod): Flow<ListeningTimeline> = windowOf(period).flatMapLatest { window ->
        playbackHistoryDao.observeBucketTotals(window.buckets).map { rows ->
            ListeningTimeline(
                unit = window.unit,
                buckets = rows.map { ListeningBucket(window.bucketStarts[it.bucket], it.plays, it.listenedMs) },
            )
        }
    }

    /** Emits again on a new calendar day and, for all time, with the first counted play. */
    private fun windowOf(period: StatsPeriod): Flow<StatsWindow> = calendarDays.observe().flatMapLatest { now ->
        if (period != StatsPeriod.ALL_TIME) return@flatMapLatest flowOf(period.window(now))
        playbackHistoryDao.observeEarliestCountedPlayAt()
            .distinctUntilChanged()
            .map { earliest -> period.window(now, earliest) }
    }

    /** Open-ended, so plays made while the screen is open are counted. */
    private fun startOf(period: StatsPeriod): Flow<Long> =
        calendarDays.observe().map { period.window(it).startMs }.distinctUntilChanged()

    suspend fun exportJson(period: StatsPeriod, metric: StatsMetric, targetUri: Uri) {
        val exportData = exportData(period, metric)
        writeTo(targetUri) { writer -> writer.write(json.encodeToString(exportData)) }
    }

    /** Ranks all three tops by [metric]. */
    private suspend fun exportData(period: StatsPeriod, metric: StatsMetric): StatsExportData {
        val stats = getStatistics(period, metric).first()
        val topArtists = getTopArtists(period, metric).first()
        val topAlbums = getTopAlbums(period, metric).first()

        return StatsExportData(
            period = period.name,
            totalListeningTimeMs = stats.totalListeningTimeMs,
            formattedListeningTime = stats.exportListeningTime,
            uniqueTracksPlayed = stats.uniqueTracksPlayed,
            topTracks = stats.topTracks.map { (track, playCount, listenedMs) ->
                TrackStats(
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    playCount = playCount,
                    duration = track.duration,
                    listenedMs = listenedMs,
                )
            },
            topArtists = topArtists.map { a ->
                ArtistExportStats(
                    artist = a.artist,
                    playCount = a.playCount,
                    totalDurationMs = a.totalDurationMs,
                )
            },
            topAlbums = topAlbums.map { a ->
                AlbumExportStats(
                    album = a.album,
                    artist = a.artist,
                    playCount = a.playCount,
                    totalDurationMs = a.totalDurationMs,
                )
            },
        )
    }

    private suspend fun writeTo(targetUri: Uri, write: (OutputStreamWriter) -> Unit) = withContext(Dispatchers.IO) {
        OutputStreamWriter(context.contentResolver.requireOutputStream(targetUri)).use(write)
    }

    suspend fun exportCsv(period: StatsPeriod, metric: StatsMetric, targetUri: Uri) {
        val stats = exportData(period, metric)

        writeTo(targetUri) { writer ->
            writer.appendLine("# Statistics for ${stats.period}")
            writer.appendLine("Total Listening Time,${stats.formattedListeningTime}")
            writer.appendLine("Unique Tracks Played,${stats.uniqueTracksPlayed}")
            writer.appendLine()

            writer.appendLine("# Top Tracks")
            writer.appendLine("Title,Artist,Album,Play Count,Duration (ms),Listened (ms)")
            stats.topTracks.forEach { track ->
                writer.appendLine(
                    "${track.title.csvEscape()},${track.artist.csvEscape()}," +
                        "${track.album.orEmpty().csvEscape()},${track.playCount},${track.duration},${track.listenedMs}",
                )
            }
            writer.appendLine()

            writer.appendLine("# Top Artists")
            writer.appendLine("Artist,Play Count,Total Duration (ms)")
            stats.topArtists.forEach { a ->
                writer.appendLine("${a.artist.csvEscape()},${a.playCount},${a.totalDurationMs}")
            }
            writer.appendLine()

            writer.appendLine("# Top Albums")
            writer.appendLine("Album,Artist,Play Count,Total Duration (ms)")
            stats.topAlbums.forEach { a ->
                writer.appendLine(
                    "${a.album.csvEscape()},${a.artist.csvEscape()},${a.playCount},${a.totalDurationMs}",
                )
            }
        }
    }

    private fun String.csvEscape(): String = if (contains(",") || contains("\"") || contains("\n")) {
        """"${replace("\"", "\"\"")}""""
    } else {
        this
    }
}

enum class StatsPeriod {
    TODAY,
    WEEK,
    MONTH,
    YEAR,
    ALL_TIME,
}

data class ListeningStats(
    val totalListeningTimeMs: Long = 0,
    val topTracks: List<TrackPlayStats> = emptyList(),
    val uniqueTracksPlayed: Int = 0,
    val period: StatsPeriod = StatsPeriod.ALL_TIME,
) {
    /**
     * For the export files: read by other tools, so it does not follow the interface language.
     * The screen formats [totalListeningTimeMs] itself.
     */
    val exportListeningTime: String
        get() {
            val hours = totalListeningTimeMs / MS_PER_HOUR
            val minutes = (totalListeningTimeMs % MS_PER_HOUR) / MS_PER_MINUTE
            return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
        }
}

/** Every count in these is of listens inside the period, not the all-time counter. */
data class TrackPlayStats(val track: Track, val playCount: Int, val listenedMs: Long = 0)

/** [totalDurationMs] is the time actually listened in the period; [artworkUri] is the artist's own picture. */
data class ArtistPlayStats(
    val artist: String,
    val playCount: Int,
    val totalDurationMs: Long,
    val artistId: Long = 0,
    val artworkUri: String? = null,
)

data class AlbumPlayStats(
    val albumId: Long,
    val album: String,
    val artist: String,
    val playCount: Int,
    val artworkUri: String? = null,
    val totalDurationMs: Long = 0,
)

/** What a top list is ranked by; the other measure breaks ties. */
enum class StatsMetric(internal val byTime: Boolean) {
    LISTENING_TIME(byTime = true),
    PLAYS(byTime = false),
}

data class PeriodTotals(
    val plays: Int,
    val listenedMs: Long,
    val uniqueTracks: Int,
    /** Over the calendar days the period has had so far, today included. */
    val averagePerDayMs: Long,
)

/** [previous] is null for all time, which has nothing before it. */
data class PeriodSummary(val current: PeriodTotals, val previous: PeriodTotals?)

data class ListeningBucket(val startMs: Long, val plays: Int, val listenedMs: Long)

data class ListeningTimeline(val unit: StatsBucketUnit, val buckets: List<ListeningBucket>)

private fun PlayTotals.toTotals(days: Long) = PeriodTotals(
    plays = plays,
    listenedMs = listenedMs,
    uniqueTracks = uniqueTracks,
    averagePerDayMs = if (days > 0) listenedMs / days else listenedMs,
)

@Serializable
data class StatsExportData(
    val period: String,
    val totalListeningTimeMs: Long,
    val formattedListeningTime: String,
    val uniqueTracksPlayed: Int,
    val topTracks: List<TrackStats>,
    val topArtists: List<ArtistExportStats>,
    val topAlbums: List<AlbumExportStats>,
)

@Serializable
data class TrackStats(
    val title: String,
    val artist: String,
    val album: String?,
    val playCount: Int,
    val duration: Long,
    val listenedMs: Long,
)

@Serializable
data class ArtistExportStats(val artist: String, val playCount: Int, val totalDurationMs: Long)

@Serializable
data class AlbumExportStats(val album: String, val artist: String, val playCount: Int, val totalDurationMs: Long)

private const val TOP_LIMIT = 10
private const val MS_PER_HOUR = 3_600_000L
private const val MS_PER_MINUTE = 60_000L
