package dev.loklifay.kitsu.domain.repository

import dev.loklifay.kitsu.domain.model.Album
import dev.loklifay.kitsu.domain.model.AlbumSortMode
import kotlinx.coroutines.flow.Flow

interface AlbumRepository {
    fun getById(id: Long): Flow<Album?>
    fun getByArtistId(artistId: Long): Flow<List<Album>>
    fun search(query: String): Flow<List<Album>>
    fun getAlbumCount(): Flow<Int>
    fun getAllSortedByName(): Flow<List<Album>>
    fun getAllSorted(mode: AlbumSortMode, descending: Boolean): Flow<List<Album>>
}
