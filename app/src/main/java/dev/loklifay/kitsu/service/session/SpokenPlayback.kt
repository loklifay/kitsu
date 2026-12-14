package dev.loklifay.kitsu.service.session

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.di.IoDispatcher
import dev.loklifay.kitsu.domain.model.PlaybackSource
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.service.ExternalMediaResolver
import dev.loklifay.kitsu.service.SourceListHead
import dev.loklifay.kitsu.service.playback.QueueSourceFeeder
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** The queue a car's "play …" asks for; a long composer goes in as the queue's source list, as in the app. */
@UnstableApi
@ServiceScoped
class SpokenPlayback @Inject constructor(
    private val search: BrowseSearch,
    private val queueItems: QueueItems,
    private val trackOrders: TrackOrderRepository,
    private val queues: QueueRepository,
    private val feeder: QueueSourceFeeder,
    sources: QueueSourceRepository,
    externalMedia: ExternalMediaResolver,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val head = SourceListHead(ioDispatcher, queues, sources, externalMedia, trackOrders::rows, queueItems::of)

    /** Call on the main thread: a long list restarts the feeder's walk. */
    suspend fun items(query: String): List<MediaItem> = when (val hits = search.hits(query)) {
        null -> emptyList()
        is BrowseSearch.Hits.Matches -> queued(hits.ids)
        is BrowseSearch.Hits.Composer -> composer(hits)
    }

    private suspend fun composer(hits: BrowseSearch.Hits.Composer): List<MediaItem> {
        val source = PlaybackSource.composer(hits.name)
        // The cached search can be stale, and a long list is queued as ids.
        val ids = trackOrders.observeComposer(hits.name).first().ids
        val items = if (ids.size > SourceListHead.DIRECT_LIMIT) {
            val item = head.write(ids, start = 0, startTrack = null, source) ?: return emptyList()
            feeder.sourceChanged()
            listOf(item)
        } else {
            queued(ids)
        }
        if (items.isNotEmpty()) queues.saveSource(queues.activeQueueId(), source.encode())
        return items
    }

    private suspend fun queued(ids: LongArray): List<MediaItem> =
        withContext(ioDispatcher) { search.tracks(ids.asList()).map(queueItems::of) }
}
