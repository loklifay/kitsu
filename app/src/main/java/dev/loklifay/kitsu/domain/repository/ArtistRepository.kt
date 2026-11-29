package dev.loklifay.kitsu.domain.repository

import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.ArtistSortMode
import kotlinx.coroutines.flow.Flow

interface ArtistRepository {
    fun getById(id: Long): Flow<Artist?>
    fun search(query: String): Flow<List<Artist>>
    fun getArtistCount(): Flow<Int>
    fun getAllSortedByName(): Flow<List<Artist>>
    fun getAllSorted(mode: ArtistSortMode, descending: Boolean): Flow<List<Artist>>
    fun getTopByTrackCount(limit: Int): Flow<List<Artist>>
    suspend fun getByName(name: String): Artist?

    /** The artists a track credits, main artist first; a file outside the library is matched by name. */
    suspend fun creditedOn(trackId: Long, credit: String): List<Artist>
}
