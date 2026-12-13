package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.FolderDao
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.FolderEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.scanner.toScanRequest
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.repository.TrackRepository
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** [statuses] holds every row's lyrics status when the list was asked for one; [next] is null after the last. */
data class ApiTrackPage(val tracks: List<TrackEntity>, val statuses: Map<Long, ApiLyricsStatus>, val next: String?)

/** The library as the public API reads it: the Wi-Fi client's order and duration limits, folders, favourites. */
@Singleton
class WifiApiTracks @Inject constructor(
    private val trackDao: TrackDao,
    private val folderDao: FolderDao,
    private val trackRepository: TrackRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val lyrics: WifiApiLyrics,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    /**
     * Up to [limit] rows after [cursor]; null when the cursor is not one this server gave out. With a [filter] a
     * request reads at most [SCAN_BUDGET] rows, so a rare status can come back short or empty with a [ApiTrackPage.next].
     */
    suspend fun page(cursor: String?, limit: Int, includeHidden: Boolean, filter: LyricsFilter?): ApiTrackPage? {
        var position = if (cursor == null) Position.START else decodeCursor(cursor) ?: return null
        val request = userPreferencesRepository.scannerPreferences.first().toScanRequest()
        var chunk = firstChunk(limit, filter)
        val taken = ArrayList<TrackEntity>(limit)
        val statuses = HashMap<Long, ApiLyricsStatus>()
        var scanned = 0
        while (true) {
            val fetch = minOf(chunk, SCAN_BUDGET - scanned)
            val rows = withContext(ioDispatcher) {
                trackDao.getTracksInDurationRangePage(
                    includeHidden,
                    request.minDurationMs,
                    request.maxDurationMs,
                    position.titleKey,
                    position.id,
                    fetch,
                )
            }
            val found = filter?.let { lyrics.statusesOf(rows) }.orEmpty()
            for (row in rows) {
                position = Position(row.titleKey, row.id)
                val status = found[row.id]
                if (filter == null || (status != null && filter.accepts(status.state))) {
                    taken += row
                    status?.let { statuses[row.id] = it }
                }
                if (taken.size == limit) return ApiTrackPage(taken, statuses, encodeCursor(position))
            }
            scanned += rows.size
            if (rows.size < fetch) return ApiTrackPage(taken, statuses, null)
            if (scanned >= SCAN_BUDGET) return ApiTrackPage(taken, statuses, encodeCursor(position))
            chunk = minOf(chunk * 2, MAX_FILTER_CHUNK)
        }
    }

    /** An unfiltered page is one read of exactly its rows. */
    private fun firstChunk(limit: Int, filter: LyricsFilter?): Int = when (filter) {
        null, LyricsFilter.ANY -> limit
        LyricsFilter.MISSING, LyricsFilter.PLAIN, LyricsFilter.SYNCED -> maxOf(limit, MIN_FILTER_CHUNK)
    }

    /** The app's own search, so a query finds here what it finds in the app; ranked as the app ranks it. */
    suspend fun search(query: String, limit: Int): List<TrackEntity> {
        val ids = trackRepository.searchMatches(query, limit).first().map { it.track.id }
        val rows = withContext(ioDispatcher) { trackDao.getTrackMap(ids) }
        return ids.mapNotNull { rows[it] }
    }

    suspend fun track(id: Long): TrackEntity? = withContext(ioDispatcher) { trackDao.getTrackById(id) }

    /** [ids] still in the library, in the order given. */
    suspend fun existing(ids: List<Long>): List<Long> {
        val found = withContext(ioDispatcher) { trackDao.getTrackMap(ids) }
        return ids.filter { it in found }
    }

    /** How many tracks this changed. */
    suspend fun setFavorites(ids: List<Long>, value: Boolean): Int =
        withContext(ioDispatcher) { trackDao.setFavorites(ids, value).size }

    suspend fun folders(): List<FolderEntity> = withContext(ioDispatcher) { folderDao.getVisibleList() }

    suspend fun folder(id: Long): FolderEntity? = withContext(ioDispatcher) { folderDao.getByIdOnce(id) }

    internal data class Position(val titleKey: String, val id: Long) {
        companion object {
            val START = Position("", -1L)
        }
    }

    internal companion object {
        /** Rows one filtered request reads before it answers with what it has. */
        const val SCAN_BUDGET = 5_000

        /** A filtered read starts small and doubles up to the larger chunk for a rare status. */
        private const val MIN_FILTER_CHUNK = 50
        private const val MAX_FILTER_CHUNK = 500
        private const val SEPARATOR = ':'

        fun encodeCursor(position: Position): String = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("${position.id}$SEPARATOR${position.titleKey}".toByteArray(Charsets.UTF_8))

        fun decodeCursor(cursor: String): Position? {
            val decoded = try {
                Base64.getUrlDecoder().decode(cursor).toString(Charsets.UTF_8)
            } catch (_: IllegalArgumentException) {
                return null
            }
            val id = decoded.substringBefore(SEPARATOR, "").toLongOrNull() ?: return null
            return Position(decoded.substringAfter(SEPARATOR), id)
        }
    }
}
