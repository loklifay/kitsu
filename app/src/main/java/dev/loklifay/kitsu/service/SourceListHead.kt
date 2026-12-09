package dev.loklifay.kitsu.service

import androidx.media3.common.MediaItem
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.model.Track
import kotlin.random.Random
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Starts a long list as the active queue's source list, for the app and the session alike: the player gets
 * one item, and `QueueSourceFeeder` grows the window from it.
 */
class SourceListHead(
    private val ioDispatcher: CoroutineDispatcher,
    private val queues: QueueRepository,
    private val sources: QueueSourceRepository,
    private val externalMedia: ExternalMediaResolver,
    private val tracksById: suspend (List<Long>) -> List<Track>,
    private val toItem: (Track) -> MediaItem,
) {
    /**
     * Writes [ids] as the queue's only source list and returns the item to start on, tagged with its place
     * in it; null, with nothing written, when no file near [start] opens.
     */
    suspend fun write(ids: LongArray, start: Int, startTrack: Track?, source: PlaybackSource): MediaItem? {
        val (position, track) = withContext(ioDispatcher) { firstReadable(ids, start, startTrack) } ?: return null
        val generation = Random.nextLong()
        sources.replaceSourceLists(queues.activeQueueId(), generation, ids, source.encode())
        return toItem(track).fromSource(position, generation)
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
