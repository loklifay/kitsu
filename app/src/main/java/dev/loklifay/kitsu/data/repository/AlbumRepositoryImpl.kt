package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.local.dao.AlbumDao
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.data.search.substringGlob
import dev.loklifay.kitsu.domain.model.Album
import dev.loklifay.kitsu.domain.model.AlbumSortMode
import dev.loklifay.kitsu.domain.repository.AlbumRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class AlbumRepositoryImpl @Inject constructor(private val albumDao: AlbumDao) : AlbumRepository {

    override fun getById(id: Long): Flow<Album?> = albumDao.getById(id).map { it?.toDomain() }

    override fun getByArtistId(artistId: Long): Flow<List<Album>> =
        albumDao.getByArtistId(artistId).mapListToDomain { it.toDomain() }

    override fun search(query: String): Flow<List<Album>> =
        albumDao.search(substringGlob(query)).mapListToDomain { it.toDomain() }

    override fun getAlbumCount(): Flow<Int> = albumDao.getAlbumCount()

    override fun getAllSortedByName(): Flow<List<Album>> =
        albumDao.getAllSortedByName().mapListToDomain { it.toDomain() }

    override fun getAllSorted(mode: AlbumSortMode, descending: Boolean): Flow<List<Album>> =
        albumDao.getAllSorted(mode, descending).mapListToDomain { it.toDomain() }
}
