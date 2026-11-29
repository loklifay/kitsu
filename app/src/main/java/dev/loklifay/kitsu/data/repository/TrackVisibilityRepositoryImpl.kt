package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.LibraryGraphWriter
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.domain.repository.TrackVisibilityRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TrackVisibilityRepositoryImpl @Inject constructor(
    private val trackDao: TrackDao,
    private val graphWriter: LibraryGraphWriter,
) : TrackVisibilityRepository {

    override suspend fun setHidden(trackIds: Collection<Long>, hidden: Boolean) =
        graphWriter.setHidden(trackIds, hidden)

    // Nothing counts these tracks differently, so no count has to follow.
    override suspend fun setHiddenFromLibrary(trackIds: Collection<Long>, hidden: Boolean) =
        trackIds.toList().chunked(SQL_BIND_CHUNK).forEach { trackDao.setHiddenFromLibrary(it, hidden) }
}
