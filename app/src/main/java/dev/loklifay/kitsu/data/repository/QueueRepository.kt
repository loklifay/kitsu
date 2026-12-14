package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.dao.QueueDao
import dev.loklifay.kitsu.data.local.dao.QueueRow
import dev.loklifay.kitsu.data.local.dao.QueueSummary
import dev.loklifay.kitsu.data.local.entity.QueueEntity
import dev.loklifay.kitsu.data.local.entity.QueueStateEntity
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.domain.model.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The queues the user keeps side by side. The active id is a preference, not a column, so two rows cannot
 * claim it; a stale one resolves to the first queue.
 */
@Singleton
class QueueRepository @Inject constructor(
    private val queueDao: QueueDao,
    private val preferences: UserPreferencesRepository,
) {

    fun observeQueues(): Flow<List<QueueSummary>> = queueDao.observeSummaries()

    fun observeActiveQueueId(): Flow<Long> = preferences.preferenceFlow(PreferenceKeys.ACTIVE_QUEUE_ID, 0L)

    /** Serialises read-then-write paths so two first calls create one queue. */
    private val mutex = Mutex()

    suspend fun activeQueueId(): Long = mutex.withLock {
        val stored = preferences.readPreference(PreferenceKeys.ACTIVE_QUEUE_ID, 0L)
        if (stored != 0L && queueDao.getById(stored) != null) return@withLock stored
        val fallback = queueDao.getAll().firstOrNull()?.id ?: create()
        setActiveQueueId(fallback)
        fallback
    }

    suspend fun setActiveQueueId(queueId: Long) = preferences.updatePreference(PreferenceKeys.ACTIVE_QUEUE_ID, queueId)

    suspend fun exists(queueId: Long): Boolean = queueDao.exists(queueId)

    /** A blank name means "unnamed": the switcher writes "Queue N" for those, in its own language. */
    suspend fun create(name: String = "", icon: String = ""): Long =
        queueDao.insert(QueueEntity(name = name, sortOrder = queueDao.nextSortOrder(), icon = icon))

    suspend fun edit(queueId: Long, name: String, icon: String) = queueDao.edit(queueId, name, icon)

    /**
     * Hides the queue for [restore]; null, and nothing deleted, for the last queue left. The caller switches
     * the player when the active queue goes.
     */
    suspend fun softDelete(queueId: Long): QueueEntity? = mutex.withLock {
        val queue = queueDao.getById(queueId) ?: return@withLock null
        if (!queueDao.softDeleteUnlessLast(queueId)) return@withLock null
        if (preferences.readPreference(PreferenceKeys.ACTIVE_QUEUE_ID, 0L) == queueId) {
            queueDao.getAll().firstOrNull()?.let { setActiveQueueId(it.id) }
        }
        queue
    }

    /** Back in the switcher; the active queue stays the one playing since the delete. */
    suspend fun restore(queueId: Long) = queueDao.setDeleted(queueId, false)

    /** False when the queue was restored or is gone already. */
    suspend fun purge(queueId: Long): Boolean = queueDao.purge(queueId) > 0

    suspend fun purgeDeleted(keep: Set<Long> = emptySet()): List<Long> =
        queueDao.getDeletedIds().filter { it !in keep && purge(it) }

    suspend fun tracksOf(queueId: Long): List<Track> = queueDao.tracksOf(queueId).map { it.toDomain() }

    /** The queue's track ids in order, for a pass that only puts them first: no row is read whole. */
    suspend fun trackIdsOf(queueId: Long): List<Long> = queueDao.trackIdsOf(queueId)

    suspend fun entriesOf(queueId: Long): List<QueuedTrack> = queueDao.entriesOf(queueId).map {
        QueuedTrack(it.track.toDomain(), it.sourcePosition, it.sourceGeneration)
    }

    suspend fun stateOf(queueId: Long): QueueStateEntity? = queueDao.stateOf(queueId)

    suspend fun saveTracks(queueId: Long, trackIds: List<Long>) = saveRows(queueId, trackIds.map { QueueRow(it) })

    /** Skips the write when the rows are already the stored ones: a switch replays the same list. */
    suspend fun saveRows(queueId: Long, rows: List<QueueRow>) {
        if (queueDao.rowsOf(queueId) == rows) return
        queueDao.replaceTracks(queueId, rows)
    }

    /** Which of [trackIds] still have a row: an undo must not bring back a track deleted under it. */
    suspend fun existingTrackIds(trackIds: Collection<Long>): Set<Long> =
        trackIds.distinct().chunked(SQL_BIND_CHUNK).flatMapTo(HashSet()) { queueDao.existingTrackIds(it) }

    suspend fun saveState(queueId: Long, index: Int, positionMs: Long) =
        queueDao.savePosition(queueId, index, positionMs)

    /** Where the queue was started from, so "go to the list this came from" follows the switch. */
    suspend fun saveSource(queueId: Long, source: String) = queueDao.saveSource(queueId, source)

    suspend fun sourceOf(queueId: Long): String = queueDao.stateOf(queueId)?.playbackSource.orEmpty()
}

data class QueuedTrack(val track: Track, val sourcePosition: Int?, val sourceGeneration: Long?)
