package dev.loklifay.kitsu.service

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionCommand
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.data.repository.SourceListWindow
import dev.loklifay.kitsu.data.repository.StoredSourceList
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.QueueSequence
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.service.MediaItemMapper.toMediaItem
import dev.loklifay.kitsu.service.MediaItemMapper.trackId
import dev.loklifay.kitsu.util.Constants
import kotlin.random.Random
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.withContext

/**
 * The app's half of a long queue: a list past [DIRECT_LIMIT] becomes a source list, and the service
 * keeps a window of it in the player (`QueueSourceFeeder`).
 */
class SourceListPlayback(
    private val ioDispatcher: CoroutineDispatcher,
    private val queues: QueueRepository,
    private val sources: QueueSourceRepository,
    private val externalMedia: ExternalMediaResolver,
    private val tracksById: suspend (List<Long>) -> List<Track>,
    private val unknownArtist: () -> String,
) {
    /** How much of each of the active queue's source lists lies outside the player's window, by generation. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val windows: Flow<Map<Long, SourceListWindow>> =
        queues.observeActiveQueueId().flatMapLatest(sources::observeSourceListWindows)

    /**
     * Missing files are not swept up front: a hundred thousand stats would outlast the tap, and the
     * service steps over a file that will not open. Runs as the controller's replacement, which a newer one cancels.
     */
    suspend fun play(ctrl: MediaBrowser, ids: LongArray, start: Int, startTrack: Track?, source: PlaybackSource) {
        val label = unknownArtist()
        val (position, track) = withContext(ioDispatcher) { firstReadable(ids, start, startTrack) } ?: return
        val queueId = queues.activeQueueId()
        val generation = Random.nextLong()
        sources.replaceSourceLists(queueId, generation, ids, source.encode())
        ctrl.setMediaItems(listOf(track.toMediaItem(label).fromSource(position, generation)), 0, 0L)
        ctrl.prepare()
        ctrl.play()
        ctrl.sendCustomCommand(SessionCommand(Constants.CUSTOM_ACTION_QUEUE_SOURCE, Bundle.EMPTY), Bundle.EMPTY)
    }

    /**
     * Not cancelled by a later [play]: the list it writes is dropped once its items have been in the
     * player and all left it.
     */
    suspend fun queue(ctrl: MediaBrowser, ids: LongArray, next: Boolean, source: PlaybackSource) {
        val generation = Random.nextLong()
        val queueId = queues.activeQueueId()
        sources.addSourceList(queueId, generation, ids, source.encode())
        ctrl.sendCustomCommand(
            SessionCommand(Constants.CUSTOM_ACTION_ADD_QUEUE_SOURCE, Bundle.EMPTY),
            Bundle().apply {
                putLong(Constants.EXTRA_SOURCE_GENERATION, generation)
                putLong(Constants.EXTRA_QUEUE_ID, queueId)
                putBoolean(Constants.EXTRA_PLAY_NEXT, next)
            },
        )
    }

    /**
     * The queue as the user sees it: each source list's yet-to-come part, from where the service stopped
     * loading it, follows its last item in [items]. A repeating walk has no end to add up to, so it stays the window.
     */
    suspend fun wholeQueue(items: List<MediaItem>, repeatsAll: Boolean): List<Long> {
        val lastAt = HashMap<Long, Int>()
        items.forEachIndexed { index, item ->
            val generation = item.sourceGeneration()
            if (generation != null && item.sourcePosition() != null) lastAt[generation] = index
        }
        val queueId = queues.activeQueueId()
        val lists = sources.storedSourceListsOf(queueId).filter { it.generation in lastAt }
            .associateBy(StoredSourceList::generation)
        val cyclic = repeatsAll && lists.size == 1
        return withContext(ioDispatcher) {
            buildList {
                items.forEachIndexed { index, item ->
                    item.trackId()?.let(::add)
                    val generation = item.sourceGeneration() ?: return@forEachIndexed
                    val list = lists[generation]?.takeIf { lastAt[generation] == index && !cyclic }
                    val position = item.sourcePosition()
                    if (list == null || position == null) return@forEachIndexed
                    val sequence = QueueSequence(list.trackIds, list.seed)
                    // Endless shuffle walks round with no stored end; it goes on from the last item.
                    val remaining = list.window.remaining
                    val from = if (remaining >= 0) sequence.size - remaining else sequence.stepOf(position) + 1
                    for (step in from until sequence.size) {
                        add(sequence.ids[sequence.positionAt(step)])
                    }
                }
            }
        }
    }

    /** The row at [start] when its file is readable, else the next one that is, looked up a page at a time. */
    private suspend fun firstReadable(ids: LongArray, start: Int, startTrack: Track?): Pair<Int, Track>? {
        if (startTrack != null && externalMedia.isAccessible(startTrack)) return start to startTrack
        var from = start
        while (from < ids.size && from - start < MAX_UNREADABLE_LOOKAHEAD) {
            val page = ids.copyOfRange(from, minOf(ids.size, from + READABLE_PAGE)).asList()
            val rows = tracksById(page).associateBy(Track::id)
            page.forEachIndexed { offset, id ->
                rows[id]?.takeIf(externalMedia::isAccessible)?.let { return from + offset to it }
            }
            from += page.size
        }
        return null
    }

    companion object {
        /**
         * Past this a list becomes the queue's source list. A few hundred items are cheap anywhere, and
         * the window the service keeps is of that size.
         */
        const val DIRECT_LIMIT = 500

        private const val READABLE_PAGE = 50
        private const val MAX_UNREADABLE_LOOKAHEAD = 500
    }
}
