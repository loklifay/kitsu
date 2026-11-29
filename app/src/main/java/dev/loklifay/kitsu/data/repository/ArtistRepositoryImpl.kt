package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.local.dao.ArtistDao
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.data.search.substringGlob
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.ArtistSortMode
import dev.loklifay.kitsu.domain.model.creditedArtists
import dev.loklifay.kitsu.domain.repository.ArtistRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class ArtistRepositoryImpl @Inject constructor(private val artistDao: ArtistDao) : ArtistRepository {

    override fun getById(id: Long): Flow<Artist?> = artistDao.getById(id).map { it?.toDomain() }

    override fun search(query: String): Flow<List<Artist>> =
        artistDao.search(substringGlob(query)).mapListToDomain { it.toDomain() }

    override fun getArtistCount(): Flow<Int> = artistDao.getArtistCount()

    override fun getAllSortedByName(): Flow<List<Artist>> =
        artistDao.getAllSortedByName().mapListToDomain { it.toDomain() }

    override fun getAllSorted(mode: ArtistSortMode, descending: Boolean): Flow<List<Artist>> =
        artistDao.getAllSorted(mode, descending).mapListToDomain { it.toDomain() }

    override fun getTopByTrackCount(limit: Int): Flow<List<Artist>> =
        artistDao.getTopByTrackCount(limit).mapListToDomain { it.toDomain() }

    override suspend fun getByName(name: String): Artist? = artistDao.getByName(name)?.toDomain()

    override suspend fun creditedOn(trackId: Long, credit: String): List<Artist> {
        val linked = if (trackId > 0) artistDao.getArtistsOfTrack(trackId) else emptyList()
        return linked.ifEmpty { creditedArtists(credit).mapNotNull { artistDao.getByName(it) } }.map { it.toDomain() }
    }
}
