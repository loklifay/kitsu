package dev.loklifay.kitsu.domain.repository

import dev.loklifay.kitsu.data.search.toSortKey
import dev.loklifay.kitsu.domain.model.AdvancedSearchFilters
import dev.loklifay.kitsu.domain.model.SelectionSummary
import dev.loklifay.kitsu.domain.model.SystemPlaylistCounts
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackMatch
import kotlinx.coroutines.flow.Flow

interface TrackRepository {
    /** A one-off snapshot; [includeHidden] is for a backup, which must carry hidden tracks too. */
    suspend fun getTrackList(includeHidden: Boolean = false): List<Track>
    fun getAllTrackIds(): Flow<List<Long>>

    /** Without the tracks hidden from the library: what a library-wide shuffle or mix draws from. */
    fun getLibraryTrackIds(): Flow<List<Long>>
    suspend fun getRandomTrack(): Track?
    fun getById(id: Long): Flow<Track?>

    suspend fun getByIds(ids: List<Long>): List<Track>

    /** Follows the rows of a few [ids], in their order; a deleted id is missing. */
    fun observeByIds(ids: List<Long>): Flow<List<Track>>

    /** A negative [limit] means all of them. */
    fun getFavorites(limit: Int = -1): Flow<List<Track>>

    fun getRecentlyPlayed(limit: Int = 50): Flow<List<Track>>

    /** Played tracks with a resume point short of [maxProgress] of their length; see `TrackDao.getResumable`. */
    fun getResumable(excludeId: Long?, maxProgress: Float, limit: Int): Flow<List<Track>>
    fun getMostPlayed(limit: Int = 50): Flow<List<Track>>
    fun getRecentlyAdded(since: Long, limit: Int = -1): Flow<List<Track>>
    fun observeSystemPlaylistCounts(recentlyAddedSince: Long?): Flow<SystemPlaylistCounts>
    fun getTracksByAlbumId(albumId: Long): Flow<List<Track>>

    /** Every track that credits the artist, as the main one or a featured one. */
    fun getTracksByArtistId(artistId: Long): Flow<List<Track>>
    fun getTracksByFolderId(folderId: Long): Flow<List<Track>>
    fun getTracksByGenre(genre: String): Flow<List<Track>>

    /** Each hit carries how the query was rewritten to reach it; reruns on every write to the track table. */
    fun searchMatches(
        query: String,
        limit: Int = SEARCH_LIMIT,
        filters: AdvancedSearchFilters = AdvancedSearchFilters(),
    ): Flow<List<TrackMatch>>
    fun getTrackCount(): Flow<Int>
    fun getLibraryTrackCount(): Flow<Int>
    suspend fun setFavorite(trackId: Long, isFavorite: Boolean)

    /** Returns the tracks this changed: the ones that were not [isFavorite] already. */
    suspend fun setFavorites(trackIds: Collection<Long>, isFavorite: Boolean): List<Long>

    /** A selection's counts, read without its rows; an id no longer in the library is not counted. */
    suspend fun summarize(trackIds: Collection<Long>): SelectionSummary

    fun getGenresWithCount(): Flow<List<GenreWithCount>>

    /** Ordered by COMPOSERSORT; a track with several composers counts for each. */
    fun getComposersWithCount(): Flow<List<ComposerWithCount>>

    /** The tracks that name [composer], in any spelling, among their composers, album by album. */
    fun getTracksByComposer(composer: String): Flow<List<Track>>
    fun getDuplicateCandidates(): Flow<List<Track>>
    suspend fun deleteByIds(trackIds: Collection<Long>)
}

data class GenreWithCount(val genre: String, val trackCount: Int)

/**
 * [sortName] comes from COMPOSERSORT on tracks that name this composer alone; [spellings] are the ways
 * the tags write the composer, which that sort tag ties together, [name] the most used of them.
 */
data class ComposerWithCount(
    val name: String,
    val sortName: String?,
    val trackCount: Int,
    val spellings: List<String> = listOf(name),
)

/**
 * The composer [query] names: a spelling, the sort name, or the family name the sort name starts with
 * ("Bach" for "Bach, Johann Sebastian"). Two composers sharing that name go to the one with more tracks.
 */
fun List<ComposerWithCount>.composerNamed(query: String): ComposerWithCount? {
    val wanted = query.trim().toSortKey()
    if (wanted.isEmpty()) return null
    return filter { composer ->
        val names = composer.spellings + listOfNotNull(composer.sortName, composer.sortName?.substringBefore(','))
        names.any { it.trim().toSortKey() == wanted }
    }.maxByOrNull { it.trackCount }
}

/** A one-letter query can reach the whole library; the ranking only ever shows the top of it. */
const val SEARCH_LIMIT = 300
