package dev.loklifay.kitsu.ui.paging

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import dev.loklifay.kitsu.domain.model.OrderEntry
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.model.TrackRun
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What a paged track list draws at one position of its [TrackOrder]. */
sealed interface TrackEntry {
    /** Stable across pages and snapshots, so the lazy list keeps its place when rows load or move. */
    val key: Any

    data class Header(val run: TrackRun, val index: Int) : TrackEntry {
        override val key: Any get() = "run:$index:${run.label}"
    }

    /** [entryId] is set in a playlist, where one track can be two rows. */
    data class Row(val row: Int, val track: Track, val entryId: Long? = null) : TrackEntry {
        override val key: Any get() = entryId ?: track.id
    }

    /**
     * A row deleted after its order was read. It draws nothing; the deletion is a write to the tracks,
     * so the order without it is already on its way. [id] is the track's, or in a playlist the entry's.
     */
    data class Gone(val row: Int, val id: Long) : TrackEntry {
        override val key: Any get() = "gone:$id"
    }
}

/**
 * Pages of [order], each a range of positions loaded by id. Positions come from the order, not from what has
 * loaded, so a jump to any row loads that page alone.
 */
class TrackOrderPagingSource(val order: TrackOrder, private val rows: suspend (List<Long>) -> List<Track>) :
    PagingSource<Int, TrackEntry>() {

    override val jumpingSupported: Boolean get() = true

    override fun getRefreshKey(state: PagingState<Int, TrackEntry>): Int? =
        state.anchorPosition?.let { (it - state.config.initialLoadSize / 2).coerceAtLeast(0) }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, TrackEntry> {
        val total = order.entryCount
        val key = params.key ?: 0
        val start: Int
        val end: Int
        if (params is LoadParams.Prepend) {
            end = key.coerceIn(0, total)
            start = (end - params.loadSize).coerceAtLeast(0)
        } else {
            start = key.coerceIn(0, total)
            end = (start + params.loadSize).coerceAtMost(total)
        }
        val entries = (start until end).map(order::entryAt)
        val wanted = entries.mapNotNull { (it as? OrderEntry.Row)?.let { row -> order.ids[row.row] } }
        val loaded = if (wanted.isEmpty()) emptyMap() else rows(wanted).associateBy(Track::id)
        val items = entries.map { entry ->
            when (entry) {
                is OrderEntry.Header -> {
                    val runs = requireNotNull(order.runs) { "A header outside a grouped order" }
                    TrackEntry.Header(runs[entry.run], entry.run)
                }

                is OrderEntry.Row -> {
                    val id = order.ids[entry.row]
                    val entryId = order.entryIds?.get(entry.row)
                    loaded[id]?.let { TrackEntry.Row(entry.row, it, entryId) }
                        ?: TrackEntry.Gone(entry.row, entryId ?: id)
                }
            }
        }
        return LoadResult.Page(
            data = items,
            prevKey = start.takeIf { it > 0 },
            nextKey = end.takeIf { it < total },
            itemsBefore = start,
            itemsAfter = total - end,
        )
    }

    companion object {
        val CONFIG = PagingConfig(
            pageSize = 60,
            prefetchDistance = 60,
            initialLoadSize = 120,
            enablePlaceholders = true,
            maxSize = 600,
            jumpThreshold = 180,
        )
    }
}

/**
 * Pages of whichever order [this] holds last. A new order does not start a new list: it invalidates the
 * source, and Paging reloads the new one around the position the list stands at.
 */
fun Flow<TrackOrder>.paged(rows: suspend (List<Long>) -> List<Track>): Flow<PagingData<TrackEntry>> {
    val orders = this
    return channelFlow {
        val latest = MutableStateFlow<TrackOrder?>(null)
        val current = AtomicReference<TrackOrderPagingSource?>(null)
        launch {
            orders.collect { order ->
                latest.value = order
                current.get()?.invalidate()
            }
        }
        latest.filterNotNull().first()
        val pager = Pager(TrackOrderPagingSource.CONFIG) {
            val order = checkNotNull(latest.value)
            TrackOrderPagingSource(order, rows).also { source ->
                current.set(source)
                // An order that arrived while this source was being built must still invalidate it.
                if (latest.value !== order) source.invalidate()
            }
        }
        launch { pager.flow.collect { send(it) } }
        awaitClose()
    }
}
