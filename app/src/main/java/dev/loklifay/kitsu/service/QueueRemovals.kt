package dev.loklifay.kitsu.service

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionCommand
import dev.loklifay.kitsu.data.local.dao.QueueRow
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.data.repository.StoredSourceList
import dev.loklifay.kitsu.domain.service.CarriedQueue
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.util.Constants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/**
 * The queue's removals and their undo. An undo belongs to the queue it was taken from: one switched
 * away from since gets its stored rows back, never the queue playing now.
 */
class QueueRemovals(
    private val scope: CoroutineScope,
    private val queues: QueueRepository,
    private val sources: QueueSourceRepository,
    private val controller: () -> MediaBrowser?,
    private val activeQueueId: () -> Long,
    private val playbackOrder: () -> List<QueueEntry>,
    private val replace: (suspend () -> Unit) -> Unit,
    private val cancelReplacement: () -> Unit,
    private val cancelInsertions: () -> Unit,
    private val dropDeferred: () -> Unit,
) {

    /**
     * Drops every queue entry of [trackIds] after a file delete, so Media3 advances instead of erroring
     * on a missing file. Neighbours go in one call because each removal rewrites the queue.
     */
    fun removeTracksById(trackIds: Set<Long>) {
        val ctrl = controller() ?: return
        val targets = (0 until ctrl.mediaItemCount).filter { index ->
            ctrl.getMediaItemAt(index).mediaId.toLongOrNull()?.let { it in trackIds } == true
        }
        ctrl.removeRuns(targets)
    }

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

    /**
     * The undo half of [removeEntries]. Inserting in ascending order of the old indices rebuilds the
     * old timeline exactly, which keeps the saved shuffle order valid.
     */
    fun restoreEntries(removal: QueueRemoval) {
        scope.launch {
            val gone = goneIndices(removal.entries.map { it.timelineIndex to it.mediaItem })
            val back = removal.entries.filter { it.timelineIndex !in gone }
                .map { it.copy(timelineIndex = it.timelineIndex - gone.count { index -> index < it.timelineIndex }) }
            val active = queues.activeQueueId()
            if (removal.queueId != 0L && removal.queueId != active) {
                restoreStoredEntries(removal.queueId, back)
                return@launch
            }
            val ctrl = controller() ?: return@launch
            back.forEach { entry ->
                ctrl.addMediaItem(entry.timelineIndex.coerceIn(0, ctrl.mediaItemCount), entry.mediaItem)
            }
            removal.shuffleOrder?.let { ctrl.sendShuffleOrder(it.without(gone)) }
        }
    }

    /** Stored rows are the timeline in order, so the entries go back at the indices they had there. */
    private suspend fun restoreStoredEntries(queueId: Long, entries: List<QueueEntry>) {
        val rows = queues.entriesOf(queueId)
            .mapTo(ArrayList()) { QueueRow(it.track.id, it.sourcePosition, it.sourceGeneration) }
        var current = queues.stateOf(queueId)?.currentIndex ?: 0
        entries.forEach { entry ->
            val row = entry.mediaItem.toQueueRow() ?: return@forEach
            val at = entry.timelineIndex.coerceIn(0, rows.size)
            rows.add(at, row)
            if (at <= current) current++
        }
        queues.saveRows(queueId, rows)
        queues.saveState(queueId, current, queues.stateOf(queueId)?.positionMs ?: 0L)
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

    /**
     * The undo half of [clearQueue], into the queue it was cleared from: the playing one is replaced,
     * one switched away from since gets its stored rows back, outside the replacement slot.
     */
    fun restoreQueue(snapshot: QueueSnapshot) {
        val queueId = snapshot.queueId
        if (queueId == 0L || queueId == activeQueueId()) return replace { restoreIntoPlayer(snapshot) }
        scope.launch {
            restoreStoredQueue(queueId, snapshot)
            // Switched to meanwhile: the switch may have loaded the rows before they were written.
            if (queueId == queues.activeQueueId()) replace { restoreIntoPlayer(snapshot) }
        }
    }

    private suspend fun restoreStoredQueue(queueId: Long, snapshot: QueueSnapshot) {
        snapshot.sourceLists.await().forEach { sources.putStoredSourceList(queueId, it) }
        val gone = goneIndices(snapshot.items.withIndex().map { (index, item) -> index to item })
        val stored = CarriedQueue.of(
            snapshot.items.mapIndexed { index, item -> item.toQueueRow()?.takeIf { index !in gone } },
            snapshot.currentIndex,
        )
        queues.saveRows(queueId, stored.entries)
        queues.saveState(queueId, stored.index, snapshot.positionWithout(gone))
    }

    /** Where the playing track stood, or its start when that track was deleted while the undo waited. */
    private fun QueueSnapshot.positionWithout(gone: Set<Int>): Long = positionMs.takeIf { currentIndex !in gone } ?: 0L

    private suspend fun restoreIntoPlayer(snapshot: QueueSnapshot) {
        val active = queues.activeQueueId()
        val queueId = snapshot.queueId.takeIf { it != 0L } ?: active
        if (queueId != active) return restoreStoredQueue(queueId, snapshot)
        val lists = snapshot.sourceLists.await()
        lists.forEach { sources.putStoredSourceList(queueId, it) }
        val gone = goneIndices(snapshot.items.withIndex().map { (index, item) -> index to item })
        val kept = CarriedQueue.of(
            snapshot.items.mapIndexed { index, item -> item.takeIf { index !in gone } },
            snapshot.currentIndex,
        )
        if (kept.entries.isEmpty()) return
        val ctrl = controller() ?: return
        ctrl.setMediaItems(kept.entries, kept.index, snapshot.positionWithout(gone))
        snapshot.shuffleOrder?.let { ctrl.sendShuffleOrder(it.without(gone)) }
        if (lists.isNotEmpty()) {
            ctrl.sendCustomCommand(SessionCommand(Constants.CUSTOM_ACTION_QUEUE_SOURCE, Bundle.EMPTY), Bundle.EMPTY)
        }
    }

    /** The timeline indices of library items whose track was deleted while the undo waited. */
    private suspend fun goneIndices(items: List<Pair<Int, MediaItem>>): Set<Int> {
        val ids = items.mapNotNull { (_, item) -> item.libraryTrackId() }
        if (ids.isEmpty()) return emptySet()
        val existing = queues.existingTrackIds(ids)
        return items.filter { (_, item) -> item.libraryTrackId()?.let { it !in existing } == true }
            .mapTo(HashSet()) { (index, _) -> index }
    }
}

/** The order over a timeline with [gone] taken out, renumbered for the indices that closed up. */
internal fun IntArray.without(gone: Set<Int>): IntArray {
    if (gone.isEmpty()) return this
    return filter { it !in gone }.map { index -> index - gone.count { it < index } }.toIntArray()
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
