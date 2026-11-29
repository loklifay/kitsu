package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.dao.ComposerRow
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.dao.TrackStatsDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.data.search.buildSearchPlan
import dev.loklifay.kitsu.data.search.runPasses
import dev.loklifay.kitsu.domain.model.AdvancedSearchFilters
import dev.loklifay.kitsu.domain.model.MatchSource
import dev.loklifay.kitsu.domain.model.SelectionSummary
import dev.loklifay.kitsu.domain.model.SystemPlaylistCounts
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackMatch
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import dev.loklifay.kitsu.domain.repository.GenreWithCount
import dev.loklifay.kitsu.domain.repository.TrackRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class TrackRepositoryImpl @Inject constructor(
    private val trackDao: TrackDao,
    private val graphWriter: LibraryGraphWriter,
    private val trackStatsDao: TrackStatsDao,
) : TrackRepository {

    override suspend fun getTrackList(includeHidden: Boolean): List<Track> {
        val rows = if (includeHidden) trackDao.getAllTracksList() else trackDao.getVisibleTracksList()
        return withContext(Dispatchers.Default) { rows.map { it.toDomain() } }
    }

    override fun getAllTrackIds(): Flow<List<Long>> = trackDao.getAllTrackIds()

    override fun getLibraryTrackIds(): Flow<List<Long>> = trackDao.getLibraryTrackIds()

    override suspend fun getRandomTrack(): Track? = trackDao.getRandomTracks(1).firstOrNull()?.toDomain()

    override fun getById(id: Long): Flow<Track?> = trackDao.getById(id).map { it?.toDomain() }

    override suspend fun getByIds(ids: List<Long>): List<Track> = withContext(Dispatchers.Default) {
        // A day of history can name more tracks than SQLite will bind in one statement.
        ids.chunked(SQL_BIND_CHUNK).flatMap { batch -> trackDao.getTracksByIds(batch).map { it.toDomain() } }
    }

    override fun getFavorites(limit: Int): Flow<List<Track>> =
        trackDao.getFavorites(limit).mapListToDomain { it.toDomain() }

    override fun getRecentlyPlayed(limit: Int): Flow<List<Track>> =
        trackDao.getRecentlyPlayed(limit).mapListToDomain { it.toDomain() }

    override fun getResumable(excludeId: Long?, maxProgress: Float, limit: Int): Flow<List<Track>> =
        trackStatsDao.getResumable(excludeId ?: 0L, maxProgress, limit).mapListToDomain { it.toDomain() }

    override fun getMostPlayed(limit: Int): Flow<List<Track>> =
        trackDao.getMostPlayed(limit).mapListToDomain { it.toDomain() }

    override fun getRecentlyAdded(since: Long, limit: Int): Flow<List<Track>> =
        trackDao.getRecentlyAdded(since, limit).mapListToDomain { it.toDomain() }

    override fun observeSystemPlaylistCounts(recentlyAddedSince: Long?): Flow<SystemPlaylistCounts> =
        trackDao.observeSystemPlaylistCounts(recentlyAddedSince)

    override fun getTracksByAlbumId(albumId: Long): Flow<List<Track>> =
        trackDao.getTracksByAlbumId(albumId).mapListToDomain { it.toDomain() }

    override fun getTracksByArtistId(artistId: Long): Flow<List<Track>> =
        trackDao.observeTracksByArtistId(artistId).mapListToDomain { it.toDomain() }

    override fun getTracksByFolderId(folderId: Long): Flow<List<Track>> =
        trackDao.getTracksByFolderId(folderId).mapListToDomain { it.toDomain() }

    override fun getTracksByGenre(genre: String): Flow<List<Track>> =
        trackDao.getTracksByGenre(genre).mapListToDomain { it.toDomain() }

    override fun searchMatches(query: String, limit: Int, filters: AdvancedSearchFilters): Flow<List<TrackMatch>> =
        trackDao.observeTracksChanged()
            .mapLatest { searchTracks(query, limit, filters) }
            .flowOn(Dispatchers.Default)

    internal suspend fun searchTracks(
        query: String,
        limit: Int,
        filters: AdvancedSearchFilters = AdvancedSearchFilters(),
    ): List<TrackMatch> = withContext(Dispatchers.Default) {
        val plan = buildSearchPlan(query)
        if (plan.isBlank) return@withContext emptyList()

        val sql = filters.toSql()
        val found = LinkedHashMap<Long, TrackMatch>()
        fun collect(entities: List<TrackEntity>, source: MatchSource) {
            for (entity in entities) {
                found.getOrPut(entity.id) { TrackMatch(entity.toDomain(), source) }
            }
        }

        plan.runPasses(
            isDone = { found.size >= limit },
            isEmpty = { found.isEmpty() },
            fts = { variant -> collect(trackDao.searchFtsFiltered(variant.match, limit, sql), variant.source) },
            glob = {
                val rows = trackDao.searchGlobFiltered(plan.globPattern, limit, plan.fieldScope, sql)
                collect(rows, MatchSource.SUBSTRING)
            },
        )
        found.values.toList()
    }

    override fun getTrackCount(): Flow<Int> = trackDao.getTrackCount()

    override fun getLibraryTrackCount(): Flow<Int> = trackDao.getLibraryTrackCount()

    override suspend fun setFavorite(trackId: Long, isFavorite: Boolean) = trackDao.setFavorite(trackId, isFavorite)

    override suspend fun setFavorites(trackIds: Collection<Long>, isFavorite: Boolean): List<Long> =
        trackDao.setFavorites(trackIds, isFavorite)

    override suspend fun summarize(trackIds: Collection<Long>): SelectionSummary =
        trackIds.toList().chunked(SQL_BIND_CHUNK)
            .fold(SelectionSummary()) { total, chunk -> total + trackDao.summarize(chunk) }

    override fun getComposersWithCount(): Flow<List<ComposerWithCount>> =
        trackDao.observeComposerRows().distinctUntilChanged().map(::composerCounts).flowOn(Dispatchers.Default)

    // The tags are matched whole: which tags name the composer is decided by splitting them, in Kotlin.
    override fun getTracksByComposer(composer: String): Flow<List<Track>> = trackDao.observeTagsNaming(composer)
        .flatMapLatest { tags ->
            if (tags.isEmpty()) flowOf(emptyList()) else trackDao.observeTracksWithComposerTags(tags)
        }
        .mapListToDomain { it.toDomain() }

    override fun getGenresWithCount(): Flow<List<GenreWithCount>> =
        trackDao.getGenresWithCount().mapListToDomain { GenreWithCount(genre = it.genre, trackCount = it.trackCount) }

    override fun getDuplicateCandidates(): Flow<List<Track>> =
        trackDao.getDuplicateCandidates().mapListToDomain { it.toDomain() }

    override suspend fun deleteByIds(trackIds: Collection<Long>) = graphWriter.deleteTracks(trackIds)
}

internal fun composerCounts(rows: List<ComposerRow>): List<ComposerWithCount> = ComposerIndex(rows).composers
