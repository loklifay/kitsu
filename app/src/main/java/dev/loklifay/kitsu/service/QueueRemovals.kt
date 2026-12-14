package dev.loklifay.kitsu.service

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionCommand
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.data.repository.StoredSourceList
import dev.loklifay.kitsu.util.Constants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/**
 * The queue's removals and their undo.
 * The service carries an undo out in the queue it was taken from (`QueueUndo`).
 */
class QueueRemovals(
    private val scope: CoroutineScope,
    private val queues: QueueRepository,
    private val sources: QueueSourceRepository,
    private val controller: () -> MediaBrowser?,
    private val activeQueueId: () -> Long,
    private val playbackOrder: () -> List<QueueEntry>,
    private val deferUntilConnected: (PendingAction) -> Unit,
    private val replace: (suspend () -> Unit) -> Unit,
    private val cancelReplacement: () -> Unit,
    private val cancelInsertions: () -> Unit,
    private val dropDeferred: () -> Unit,
) {

    /**
     * Takes the entries at [timelineIndices] out of the queue (never the playing one) and returns
     * what [restoreEntries] needs to put them back exactly where they were, or null when nothing went.
     */
    fun removeEntries(timelineIndices: Collection<Int>): QueueRemoval? {
        val ctrl = controller() ?: return null
        val current = ctrl.currentMediaItemIndex
        val targets = timelineIndices.filter { it != current && it in 0 until ctrl.mediaItemCount }.distinct().sorted()
        if (targets.isEmpty()) return null
        // With shuffle on, the order that plays is not the timeline's: it goes back with the items.
        val order = if (ctrl.shuffleModeEnabled) playbackOrder().map { it.timelineIndex }.toIntArray() else null
        val removed = targets.map { QueueEntry(ctrl.getMediaItemAt(it), it) }
        ctrl.removeRuns(targets)
        return QueueRemoval(activeQueueId(), removed, order)
    }

    /** Undoes [removeEntries] in the queue the entries were taken from. */
    fun restoreEntries(removal: QueueRemoval) {
        val ctrl = controller()
            ?: return deferUntilConnected(PendingAction(run = { restoreEntries(removal) }))
        val args = Bundle().apply {
            putLong(Constants.EXTRA_QUEUE_ID, removal.queueId)
            putMediaItems(removal.entries.map { it.mediaItem })
            putIntArray(Constants.EXTRA_TIMELINE_INDICES, removal.entries.map { it.timelineIndex }.toIntArray())
            putIntArray(Constants.EXTRA_SHUFFLE_ORDER, removal.shuffleOrder)
        }
        ctrl.sendCustomCommand(SessionCommand(Constants.CUSTOM_ACTION_RESTORE_ENTRIES, Bundle.EMPTY), args)
    }

    /**
     * Empties the queue and returns what [restoreQueue] needs, or null when it was empty already.
     * [positionMs] is where the playing track actually stands.
     */
    fun clearQueue(positionMs: Long): QueueSnapshot? {
        val ctrl = controller() ?: return null
        if (ctrl.mediaItemCount == 0) return null
        val queueId = activeQueueId()
        val snapshot = QueueSnapshot(
            queueId = queueId,
            items = (0 until ctrl.mediaItemCount).map(ctrl::getMediaItemAt),
            currentIndex = ctrl.currentMediaItemIndex,
            positionMs = positionMs,
            shuffleOrder = playbackOrder().takeIf { ctrl.shuffleModeEnabled }?.map { it.timelineIndex }?.toIntArray(),
            sourceLists = scope.async {
                sources.storedSourceListsOf(queueId.takeIf { it != 0L } ?: queues.activeQueueId())
            },
        )
        cancelPending()
        ctrl.clearMediaItems()
        return snapshot
    }

    /**
     * Stops and forgets the queue: nothing loading, waiting to be inserted or waiting for the session lands later.
     * The service does the stop because it also drops the resume point, which the pause listener would race.
     */
    fun dismiss() {
        dropDeferred()
        cancelPending()
        controller()?.sendCustomCommand(SessionCommand(Constants.CUSTOM_ACTION_DISMISS, Bundle.EMPTY), Bundle.EMPTY)
    }

    private fun cancelPending() {
        cancelReplacement()
        cancelInsertions()
    }

    /** Undoes [clearQueue]. A later play into the same queue replaces this undo; one into another queue does not. */
    fun restoreQueue(snapshot: QueueSnapshot) {
        val ctrl = controller()
            ?: return deferUntilConnected(PendingAction(run = { restoreQueue(snapshot) }))
        val restore = suspend {
            val queueId = snapshot.queueId.takeIf { it != 0L } ?: queues.activeQueueId()
            snapshot.sourceLists.await().forEach { sources.putStoredSourceList(queueId, it) }
            ctrl.sendRestoreQueue(queueId, snapshot)
        }
        val intoPlaying = snapshot.queueId == 0L || snapshot.queueId == activeQueueId()
        if (intoPlaying) replace(restore) else scope.launch { restore() }
    }

    private fun MediaBrowser.sendRestoreQueue(queueId: Long, snapshot: QueueSnapshot) {
        val args = Bundle().apply {
            putLong(Constants.EXTRA_QUEUE_ID, queueId)
            putMediaItems(snapshot.items)
            putInt(Constants.EXTRA_CURRENT_INDEX, snapshot.currentIndex)
            putLong(Constants.EXTRA_POSITION_MS, snapshot.positionMs)
            putIntArray(Constants.EXTRA_SHUFFLE_ORDER, snapshot.shuffleOrder)
        }
        sendCustomCommand(SessionCommand(Constants.CUSTOM_ACTION_RESTORE_QUEUE, Bundle.EMPTY), args)
    }
}

internal fun MediaBrowser.sendShuffleOrder(order: IntArray) {
    sendCustomCommand(
        SessionCommand(Constants.CUSTOM_ACTION_SET_SHUFFLE_ORDER, Bundle.EMPTY),
        Bundle().apply { putIntArray(Constants.EXTRA_SHUFFLE_ORDER, order) },
    )
}

/** Entries [QueueRemovals.removeEntries] took out of [queueId], ascending by the index each had. */
class QueueRemoval internal constructor(
    internal val queueId: Long,
    val entries: List<QueueEntry>,
    /** The playback order before the removal, when shuffle made it differ from the timeline. */
    internal val shuffleOrder: IntArray?,
)

/** A queue as [QueueRemovals.clearQueue] found it; [items] in timeline order. */
class QueueSnapshot internal constructor(
    internal val queueId: Long,
    internal val items: List<MediaItem>,
    internal val currentIndex: Int,
    internal val positionMs: Long,
    internal val shuffleOrder: IntArray?,
    internal val sourceLists: Deferred<List<StoredSourceList>>,
)
