package dev.loklifay.kitsu.service.session

import android.os.SystemClock
import androidx.media3.common.MediaItem
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.inIdOrder
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.repository.composerNamed
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** Library search behind the session: browse-search results and the car's "play …" alike. */
@ServiceScoped
class BrowseSearch @Inject constructor(
    private val trackRepository: TrackRepository,
    private val trackOrders: TrackOrderRepository,
    private val items: BrowseItemFactory,
) {

    /** A browser asks for the count and then for the pages of the same query; one search serves all. */
    @Volatile
    private var last: CachedSearch? = null

    suspend fun count(query: String): Int = hits(query)?.count ?: 0

    suspend fun rows(query: String, page: Int, pageSize: Int): List<MediaItem> {
        val bounds = BrowsePage(page, pageSize)
        val ids = hits(query)?.ids?.asList()?.page(bounds).orEmpty()
        return tracks(ids).map(items::playable)
    }

    /** Rereads [ids], as a file can move, be deleted or be hidden while a search is cached. */
    suspend fun tracks(ids: List<Long>): List<Track> =
        if (ids.isEmpty()) emptyList() else trackOrders.rows(ids).filterNot(Track::isHidden).inIdOrder(ids)

    /**
     * A composer's name brings their tracks album by album, in every spelling; anything else is ordered
     * by how often the track was played, which is what a spoken request usually means.
     */
    suspend fun hits(query: String): Hits? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null
        val now = SystemClock.elapsedRealtime()
        last?.takeIf { it.query == trimmed && now - it.atMs < CACHE_MS }?.let { return it.hits }
        val composer = trackRepository.getComposersWithCount().first().composerNamed(trimmed)
        val hits = if (composer != null) {
            Hits.Composer(composer.name, trackOrders.observeComposer(composer.name).first().ids)
        } else {
            val matches = trackRepository.searchMatches(trimmed, SEARCH_RESULT_LIMIT).first()
            Hits.Matches(LongArray(matches.size) { matches[it].track.id })
        }
        return hits.also { last = CachedSearch(trimmed, it, now) }
    }

    /** Kept as ids: a composer can have thousands of tracks, and a car reads them in pages. */
    sealed interface Hits {
        val ids: LongArray
        val count: Int get() = ids.size

        class Composer(val name: String, override val ids: LongArray) : Hits

        class Matches(override val ids: LongArray) : Hits
    }

    private class CachedSearch(val query: String, val hits: Hits, val atMs: Long)

    private companion object {
        const val SEARCH_RESULT_LIMIT = 100
        const val CACHE_MS = 30_000L
    }
}
