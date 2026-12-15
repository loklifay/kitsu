package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.repository.BookmarkRepository
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.RadioRepository
import dev.loklifay.kitsu.di.ApplicationScope
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class DeletionKind { PLAYLIST, QUEUE, RADIO_STATION, BOOKMARK }

/**
 * A delete the user can still take back. Exactly one of [undo] and [commit] takes effect; the other and any
 * repeat return null. Both run on the application scope, so a toast expiring mid-teardown still purges.
 */
class PendingDeletion internal constructor(
    val kind: DeletionKind,
    val id: Long,
    /** What the toast can name: the playlist, queue or station name, the bookmark's label; may be blank. */
    val label: String,
    private val scope: CoroutineScope,
    private val onUndo: suspend () -> Unit,
    private val onCommit: suspend () -> Unit,
) {
    private val settled = AtomicBoolean(false)

    fun undo(): Job? = settle(onUndo)

    fun commit(): Job? = settle(onCommit)

    private fun settle(action: suspend () -> Unit): Job? =
        if (settled.compareAndSet(false, true)) scope.launch { action() } else null
}

/**
 * The one way the UI deletes a playlist, queue, station or bookmark: the row is marked deleted at once, the
 * undo toast picks [PendingDeletion.undo] or [PendingDeletion.commit], and [purgeLeftovers] clears crash leftovers.
 */
@Singleton
class PendingDeletions @Inject constructor(
    private val playlists: PlaylistRepository,
    private val queues: QueueRepository,
    private val stations: RadioRepository,
    private val bookmarks: BookmarkRepository,
    private val playlistCovers: PlaylistCoverService,
    private val playlistShortcuts: PlaylistShortcutService,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    /**
     * The latest delete of each row whose toast is open; [purgeLeftovers] skips these rows.
     * An earlier delete of the same row, such as a station added again, no longer purges it.
     */
    private val pending = ConcurrentHashMap<Pair<DeletionKind, Long>, Any>()

    /** Marking a row deleted and registering its delete are one step, so no purge runs between them. */
    private val marking = Mutex()

    /**
     * Null when there was nothing to delete, or, for a queue, when it is the last one left. Deleting
     * the active queue moves the active id; switching the player to it is the caller's part.
     */
    suspend fun delete(kind: DeletionKind, id: Long): PendingDeletion? {
        val key = kind to id
        val generation = Any()
        val label = marking.withLock {
            when (kind) {
                DeletionKind.PLAYLIST -> playlists.softDelete(id)?.name
                DeletionKind.QUEUE -> queues.softDelete(id)?.name
                DeletionKind.RADIO_STATION -> stations.softDelete(id)?.name
                DeletionKind.BOOKMARK -> bookmarks.softDelete(id)?.label
            }?.also { pending[key] = generation }
        } ?: return null
        if (kind == DeletionKind.PLAYLIST) playlistShortcuts.refreshDynamicShortcuts()
        return PendingDeletion(
            kind = kind,
            id = id,
            label = label,
            scope = scope,
            onUndo = {
                try {
                    restore(kind, id)
                } finally {
                    pending.remove(key, generation)
                }
            },
            onCommit = { commit(key, generation) },
        )
    }

    private suspend fun commit(key: Pair<DeletionKind, Long>, generation: Any) {
        val (kind, id) = key
        val purged = marking.withLock { pending.remove(key, generation) && purge(kind, id) }
        if (purged && kind == DeletionKind.PLAYLIST) playlistCovers.deleteUnreferenced()
    }

    /** Called once per process from the launch work, for rows whose toast never got to decide. */
    suspend fun purgeLeftovers() {
        val purgedPlaylists = marking.withLock {
            queues.purgeDeleted(pendingIds(DeletionKind.QUEUE))
            stations.purgeDeleted(pendingIds(DeletionKind.RADIO_STATION))
            bookmarks.purgeDeleted(pendingIds(DeletionKind.BOOKMARK))
            playlists.purgeDeleted(pendingIds(DeletionKind.PLAYLIST))
        }
        if (purgedPlaylists.isNotEmpty()) playlistCovers.deleteUnreferenced()
    }

    private fun pendingIds(kind: DeletionKind): Set<Long> =
        pending.keys.filter { it.first == kind }.mapTo(mutableSetOf()) { it.second }

    private suspend fun restore(kind: DeletionKind, id: Long) {
        when (kind) {
            DeletionKind.PLAYLIST -> {
                playlists.restore(id)
                playlistShortcuts.refreshDynamicShortcuts()
            }

            DeletionKind.QUEUE -> queues.restore(id)

            DeletionKind.RADIO_STATION -> stations.restore(id)

            DeletionKind.BOOKMARK -> bookmarks.restore(id)
        }
    }

    private suspend fun purge(kind: DeletionKind, id: Long): Boolean = when (kind) {
        DeletionKind.PLAYLIST -> playlists.purge(id)
        DeletionKind.QUEUE -> queues.purge(id)
        DeletionKind.RADIO_STATION -> stations.purge(id)
        DeletionKind.BOOKMARK -> bookmarks.purge(id)
    }
}
