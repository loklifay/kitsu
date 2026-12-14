package dev.loklifay.kitsu.service.playback

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.service.CarriedQueue
import dev.loklifay.kitsu.service.MediaItemMapper.libraryTrackId
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.applyShuffleOrder
import dev.loklifay.kitsu.service.cast.CastCoordinator
import dev.loklifay.kitsu.service.inPlaceOf
import dev.loklifay.kitsu.service.mediaItems
import dev.loklifay.kitsu.service.session.QueueItems
import dev.loklifay.kitsu.service.sourceGeneration
import dev.loklifay.kitsu.service.toQueueRow
import dev.loklifay.kitsu.util.Constants
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Undoes a removal or a clear in its own queue: in the player when it is there, else in its stored rows.
 * Runs between switches; a later replacement of the player's queue wins.
 */
@UnstableApi
@ServiceScoped
class QueueUndo @Inject constructor(
    private val persistence: QueuePersistence,
    private val queues: QueueRepository,
    private val trackDao: TrackDao,
    private val queueItems: QueueItems,
    private val feeder: QueueSourceFeeder,
    private val castCoordinator: CastCoordinator,
    private val scope: CoroutineScope,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : PlaybackComponent {

    private var host: PlaybackHost? = null

    override fun attach(host: PlaybackHost) {
        this.host = host
    }

    override fun detach() {
        host = null
    }

    /** Ascending order of the old indices rebuilds the old timeline, which the shuffle order fits. */
    fun restoreEntries(args: Bundle) {
        val indices = args.getIntArray(Constants.EXTRA_TIMELINE_INDICES) ?: return
        undo(
            args,
            intoRows = { queueId, items -> storeEntries(queueId, closedUp(indices, items)) },
            intoPlayer = { host, items ->
                val player = host.sessionPlayer
                closedUp(indices, items).forEach { (index, item) ->
                    player.addMediaItem(index.coerceIn(0, player.mediaItemCount), item)
                }
                restoreShuffleOrder(host, args, gone = indices.filterIndexed { at, _ -> items[at] == null })
            },
        )
    }

    fun restoreQueue(args: Bundle) {
        val index = args.getInt(Constants.EXTRA_CURRENT_INDEX)
        val positionMs = args.getLong(Constants.EXTRA_POSITION_MS)
        undo(
            args,
            intoRows = { queueId, items ->
                val queue = CarriedQueue.of(items.map { it?.toQueueRow() }, index)
                queues.saveRows(queueId, queue.entries)
                queues.saveState(queueId, queue.index, if (queue.keptCurrent) positionMs else 0L)
            },
            intoPlayer = { host, items ->
                val queue = CarriedQueue.of(items, index)
                if (queue.entries.isNotEmpty()) {
                    val window = castCoordinator.windowed(queue.entries, queue.index)
                    host.sessionPlayer.setMediaItems(
                        window.items,
                        window.startIndex,
                        if (queue.keptCurrent) positionMs else 0L,
                    )
                    restoreShuffleOrder(host, args, gone = items.indices.filter { items[it] == null })
                    if (queue.entries.any { it.sourceGeneration() != null }) feeder.sourceChanged()
                }
            },
        )
    }

    private fun undo(
        args: Bundle,
        intoRows: suspend (queueId: Long, items: List<MediaItem?>) -> Unit,
        intoPlayer: (host: PlaybackHost, items: List<MediaItem?>) -> Unit,
    ) {
        val replacements = persistence.replacements
        val queueId = args.getLong(Constants.EXTRA_QUEUE_ID)
        scope.launch {
            persistence.betweenSwitches { active ->
                val items = reread(args.mediaItems())
                if (queueId != 0L && queueId != active) {
                    intoRows(queueId, items)
                } else if (replacements == persistence.replacements) {
                    host?.let { intoPlayer(it, items) }
                }
            }
        }
    }

    /** Library items rebuilt from their rows, as a file may have moved; null for a deleted track. */
    private suspend fun reread(items: List<MediaItem>): List<MediaItem?> {
        val rows = withContext(ioDispatcher) { trackDao.getTrackMap(items.mapNotNull { it.libraryTrackId() }) }
        return items.map { item ->
            val trackId = item.libraryTrackId() ?: return@map item
            rows[trackId]?.let { queueItems.of(it).inPlaceOf(item) }
        }
    }

    private suspend fun storeEntries(queueId: Long, entries: List<Pair<Int, MediaItem>>) {
        val rows = queues.rowsOf(queueId).toMutableList()
        val state = queues.stateOf(queueId)
        var current = state?.currentIndex ?: 0
        entries.forEach { (index, item) ->
            val row = item.toQueueRow() ?: return@forEach
            val at = index.coerceIn(0, rows.size)
            rows.add(at, row)
            if (at <= current) current++
        }
        queues.saveRows(queueId, rows)
        queues.saveState(queueId, current, state?.positionMs ?: 0L)
    }

    private fun restoreShuffleOrder(host: PlaybackHost, args: Bundle, gone: List<Int>) {
        val order = args.getIntArray(Constants.EXTRA_SHUFFLE_ORDER) ?: return
        if (!castCoordinator.isCasting) host.exoPlayer.applyShuffleOrder(order.without(gone.toSet()))
    }
}

/** [items] with their [indices], shifted over the missing ones. */
private fun closedUp(indices: IntArray, items: List<MediaItem?>): List<Pair<Int, MediaItem>> {
    var gone = 0
    return indices.zip(items).mapNotNull { (index, item) ->
        if (item == null) gone++
        item?.let { index - gone to it }
    }
}

/** The order without the [gone] indices, renumbered. */
internal fun IntArray.without(gone: Set<Int>): IntArray {
    if (gone.isEmpty()) return this
    return filter { it !in gone }.map { index -> index - gone.count { it < index } }.toIntArray()
}
