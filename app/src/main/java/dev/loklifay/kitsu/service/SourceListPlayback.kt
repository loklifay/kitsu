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
 * The app's half of a long queue: a list past [SourceListHead.DIRECT_LIMIT] becomes a source list, and the service
 * keeps a window of it in the player (`QueueSourceFeeder`).
 */
class SourceListPlayback(
    private val ioDispatcher: CoroutineDispatcher,
    private val queues: QueueRepository,
    private val sources: QueueSourceRepository,
    externalMedia: ExternalMediaResolver,
    tracksById: suspend (List<Long>) -> List<Track>,
    unknownArtist: () -> String,
) {
    private val head = SourceListHead(ioDispatcher, queues, sources, externalMedia, tracksById) {
        it.toMediaItem(unknownArtist())
    }

    /** How much of each of the active queue's source lists lies outside the player's window, by generation. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val windows: Flow<Map<Long, SourceListWindow>> =
        queues.observeActiveQueueId().flatMapLatest(sources::observeSourceListWindows)

    /**
     * Missing files are not checked up front: the service skips a file that does not open.
     * False when no file near [start] opens and nothing changed.
     */
    suspend fun play(
        ctrl: MediaBrowser,
        ids: LongArray,
        start: Int,
        startTrack: Track?,
        source: PlaybackSource,
    ): Boolean {
        val item = head.write(ids, start, startTrack, source) ?: return false
        ctrl.setMediaItems(listOf(item), 0, 0L)
        ctrl.prepare()
        ctrl.play()
        ctrl.sendCustomCommand(SessionCommand(Constants.CUSTOM_ACTION_QUEUE_SOURCE, Bundle.EMPTY), Bundle.EMPTY)
        return true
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
}
