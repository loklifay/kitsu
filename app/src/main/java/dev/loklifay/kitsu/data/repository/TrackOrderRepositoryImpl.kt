package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.local.dao.ComposerOrderRow
import dev.loklifay.kitsu.data.local.dao.ComposerRow
import dev.loklifay.kitsu.data.local.dao.EntryOrderRow
import dev.loklifay.kitsu.data.local.dao.GroupedOrderRow
import dev.loklifay.kitsu.data.local.dao.LibrarySortSql
import dev.loklifay.kitsu.data.local.dao.OrderRow
import dev.loklifay.kitsu.data.local.dao.TimedOrderRow
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.search.substringGlob
import dev.loklifay.kitsu.data.search.toSortKey
import dev.loklifay.kitsu.domain.model.LibrarySort
import dev.loklifay.kitsu.domain.model.PlaylistTrackOrder
import dev.loklifay.kitsu.domain.model.RailLetters
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackGrouping
import dev.loklifay.kitsu.domain.model.TrackOrder
import dev.loklifay.kitsu.domain.model.TrackRun
import dev.loklifay.kitsu.domain.model.TrackSortMode
import dev.loklifay.kitsu.domain.model.WorkSpot
import dev.loklifay.kitsu.domain.model.indexLetter
import dev.loklifay.kitsu.domain.model.workStarts
import dev.loklifay.kitsu.domain.repository.TrackOrderRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class TrackOrderRepositoryImpl @Inject constructor(
    private val trackDao: TrackDao,
    private val trackRepository: TrackRepository,
    private val composerIndexes: ComposerIndexes,
) : TrackOrderRepository {

    override fun observeLibrary(sort: LibrarySort<TrackSortMode>, filter: String): Flow<TrackOrder> {
        val query = LibrarySortSql.trackOrder(sort.mode, sort.descending, filter)
        val rows = if (sort.mode == TrackSortMode.PLAY_COUNT) {
            trackDao.observeOrderWithStats(query)
        } else {
            trackDao.observeOrder(query)
        }
        val named = sort.mode in NAMED_SORTS
        return rows.map { it.toOrder(named) }.flowOn(Dispatchers.Default)
    }

    override fun observeLibraryGrouped(grouping: TrackGrouping, filter: String): Flow<TrackOrder> =
        trackDao.observeGroupedOrder(LibrarySortSql.groupedTrackOrder(grouping, filter))
            .map { rows -> if (grouping == TrackGrouping.COMPOSER) rows.composerRuns() else rows.runs(grouping) }
            .flowOn(Dispatchers.Default)

    override fun observeGenre(genre: String, filter: String): Flow<TrackOrder> =
        trackDao.observeGenreOrder(genre, filter.glob()).timed()

    override fun observeFolder(folderId: Long, filter: String): Flow<TrackOrder> =
        trackDao.observeFolderOrder(folderId, filter.glob()).timed()

    override fun observeAlbum(albumId: Long, filter: String): Flow<TrackOrder> =
        trackDao.observeAlbumOrder(albumId, filter.glob()).timed()

    override fun observeArtist(artistId: Long, filter: String): Flow<TrackOrder> =
        trackDao.observeArtistOrder(artistId, filter.glob()).timed()

    override fun observeComposer(composer: String): Flow<TrackOrder> = composerIndexes.tagsNaming(composer)
        .flatMapLatest { tags ->
            if (tags.isEmpty()) flowOf(TrackOrder.EMPTY) else trackDao.observeComposerOrder(tags).map { it.toOrder() }
        }
        .flowOn(Dispatchers.Default)

    override fun observeFavorites(filter: String): Flow<TrackOrder> =
        trackDao.observeFavoritesOrder(filter.glob()).timed()

    override fun observeRecentlyAdded(since: Long, filter: String): Flow<TrackOrder> =
        trackDao.observeRecentlyAddedOrder(since, filter.glob()).timed()

    override fun observePlaylistEntries(
        playlistId: Long,
        order: PlaylistTrackOrder,
        filter: String,
    ): Flow<TrackOrder> = trackDao.observeEntryOrder(LibrarySortSql.playlistEntries(playlistId, order, filter))
        .map { rows ->
            TrackOrder(
                ids = LongArray(rows.size) { rows[it].id },
                totalDurationMs = rows.sumOf(EntryOrderRow::duration),
                entryIds = LongArray(rows.size) { rows[it].entryId },
            )
        }
        .flowOn(Dispatchers.Default)

    override fun observePlaylist(playlistId: Long): Flow<TrackOrder> = trackDao.observePlaylistOrder(playlistId).timed()

    override suspend fun rows(ids: List<Long>): List<Track> = trackRepository.getByIds(ids)

    private fun String.glob(): String? = takeIf(String::isNotBlank)?.let(::substringGlob)

    private fun Flow<List<TimedOrderRow>>.timed(): Flow<TrackOrder> = map { rows ->
        TrackOrder(ids = LongArray(rows.size) { rows[it].id }, totalDurationMs = rows.sumOf(TimedOrderRow::duration))
    }.flowOn(Dispatchers.Default)

    private companion object {
        val NAMED_SORTS = setOf(TrackSortMode.TITLE, TrackSortMode.ARTIST, TrackSortMode.ALBUM)
    }
}

private fun List<ComposerOrderRow>.toOrder() = TrackOrder(
    ids = LongArray(size) { this[it].id },
    totalDurationMs = sumOf(ComposerOrderRow::duration),
    headings = workStarts(map { WorkSpot(it.work, it.albumId, it.discNumber ?: 1) }),
)

internal fun List<OrderRow>.toOrder(named: Boolean): TrackOrder = TrackOrder(
    ids = LongArray(size) { this[it].id },
    letters = if (named) RailLetters(CharArray(size) { this[it].railKey.indexLetter }) else null,
)

/**
 * Cuts rows that arrive ordered by the group into runs. Genres have no sort-key column, so SQL only
 * keeps each one together and the runs are put in folded order here; blank goes last.
 */
private fun List<GroupedOrderRow>.runs(grouping: TrackGrouping): TrackOrder {
    val runs = mutableListOf<IntRange>()
    var runStart = 0
    for (index in 1..size) {
        if (index < size && sameGroup(this[index - 1], this[index], grouping)) continue
        runs += runStart until index
        runStart = index
    }
    val labelled = runs.map { it to this[it.first].groupLabel(grouping) }
    val ordered = if (grouping == TrackGrouping.GENRE) {
        labelled.sortedWith(compareBy<Pair<IntRange, String>> { it.second.isBlank() }.thenBy { it.second.toSortKey() })
    } else {
        labelled
    }
    return assemble(ordered.map { (range, label) -> label to range.map { this[it].id } })
}

/**
 * One run per composer as the composers tab merges them, so "Bach" and "J. S. Bach" sharing a sort tag
 * are one run; a tag naming several composers is a run of its own. In COMPOSERSORT order, blank last.
 */
private fun List<GroupedOrderRow>.composerRuns(): TrackOrder {
    val index = ComposerIndex(
        groupingBy { it.composer to it.composerSort }.eachCount().mapNotNull { (key, count) ->
            key.first?.let { ComposerRow(it, key.second, count) }
        },
    )
    val sortNames = index.composers.associate { it.name to (it.sortName ?: it.name) }
    val groups = groupBy { index.composersOfTag(it.composer) }
        .map { (composers, rows) ->
            val order = composers.joinToString(GROUP_SEPARATOR) { sortNames[it] ?: it }
            Triple(composers.joinToString(GROUP_SEPARATOR), rows.map { it.id }, order)
        }
        .sortedWith(
            compareBy<Triple<String, List<Long>, String>> { it.first.isBlank() }.thenBy { it.third.toSortKey() },
        )
    return assemble(groups.map { it.first to it.second })
}

private fun assemble(groups: List<Pair<String, List<Long>>>): TrackOrder {
    val ids = LongArray(groups.sumOf { it.second.size })
    val runs = ArrayList<TrackRun>(groups.size)
    var start = 0
    for ((label, members) in groups) {
        members.forEachIndexed { offset, id -> ids[start + offset] = id }
        runs += TrackRun(label, start, members.size)
        start += members.size
    }
    return TrackOrder(ids, runs = runs)
}

private const val GROUP_SEPARATOR = "; "

private fun sameGroup(previous: GroupedOrderRow, next: GroupedOrderRow, grouping: TrackGrouping): Boolean =
    when (grouping) {
        TrackGrouping.ARTIST -> previous.artistKey == next.artistKey
        TrackGrouping.ALBUM -> previous.albumId == next.albumId
        TrackGrouping.YEAR -> previous.year == next.year
        TrackGrouping.GENRE -> previous.genre == next.genre
        TrackGrouping.COMPOSER -> previous.composer == next.composer
    }

private fun GroupedOrderRow.groupLabel(grouping: TrackGrouping): String = when (grouping) {
    TrackGrouping.ARTIST -> artist
    TrackGrouping.ALBUM -> if (albumId == null) "" else album.orEmpty()
    TrackGrouping.YEAR -> year?.toString().orEmpty()
    TrackGrouping.GENRE -> genre.orEmpty()
    TrackGrouping.COMPOSER -> composer.orEmpty()
}
