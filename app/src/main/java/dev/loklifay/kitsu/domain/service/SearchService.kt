package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.local.dao.LyricsCacheDao
import dev.loklifay.kitsu.data.local.dao.SearchHistoryDao
import dev.loklifay.kitsu.data.local.entity.SearchHistoryEntity
import dev.loklifay.kitsu.data.search.buildSearchPlan
import dev.loklifay.kitsu.domain.model.AdvancedSearchFilters
import dev.loklifay.kitsu.domain.model.Artist
import dev.loklifay.kitsu.domain.model.SearchResult
import dev.loklifay.kitsu.domain.model.SearchResults
import dev.loklifay.kitsu.domain.repository.AlbumRepository
import dev.loklifay.kitsu.domain.repository.ArtistRepository
import dev.loklifay.kitsu.domain.repository.ComposerWithCount
import dev.loklifay.kitsu.domain.repository.FolderRepository
import dev.loklifay.kitsu.domain.repository.GenreWithCount
import dev.loklifay.kitsu.domain.repository.LibraryFacetsRepository
import dev.loklifay.kitsu.domain.repository.PlaylistRepository
import dev.loklifay.kitsu.domain.repository.TrackRepository
import dev.loklifay.kitsu.domain.repository.composerNamed
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest

enum class SearchFilter {
    ALL,
    TRACKS,
    ALBUMS,
    ARTISTS,
    PLAYLISTS,
    FOLDERS,
    LYRICS,
    ;

    fun includes(kind: SearchFilter): Boolean = this == ALL || this == kind
}

data class LyricsSearchHit(
    val trackId: Long,
    val trackTitle: String,
    val artistName: String,
    val matchedLine: String,
    val artworkUri: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class SearchService @Inject constructor(
    private val trackRepository: TrackRepository,
    private val albumRepository: AlbumRepository,
    private val artistRepository: ArtistRepository,
    private val playlistRepository: PlaylistRepository,
    private val folderRepository: FolderRepository,
    private val facetsRepository: LibraryFacetsRepository,
    private val searchHistoryDao: SearchHistoryDao,
    private val lyricsCacheDao: LyricsCacheDao,
) {
    /** Advanced filters apply to tracks only, in SQL; fuzzy scoring ranks what the repositories matched. */
    fun search(
        query: String,
        filter: SearchFilter = SearchFilter.ALL,
        advancedFilters: AdvancedSearchFilters = AdvancedSearchFilters(),
    ): Flow<SearchResults> {
        if (query.isBlank()) return flowOf(SearchResults())

        val normalizedQuery = query.trim().lowercase()

        val tracksFlow = if (filter.includes(SearchFilter.TRACKS)) {
            trackRepository.searchMatches(normalizedQuery, filters = advancedFilters).map { matches ->
                matches
                    .map { match ->
                        val score = calculateRelevance(
                            normalizedQuery,
                            match.track.title,
                            match.track.artist,
                            match.track.album,
                            match.track.extended.composer,
                            match.track.extended.work,
                        )
                        // A rewritten query never outranks a literal one, whatever the field score.
                        SearchResult.TrackResult(match.track, score * match.source.weight)
                    }.sortedByDescending { it.relevanceScore }
            }
        } else {
            flowOf(emptyList())
        }

        val albumsFlow = if (filter.includes(SearchFilter.ALBUMS)) {
            albumRepository.search(normalizedQuery).map { albums ->
                albums.map { album ->
                    val score = calculateRelevance(
                        normalizedQuery,
                        album.name,
                        album.artist,
                    )
                    SearchResult.AlbumResult(album, score)
                }.sortedByDescending { it.relevanceScore }
            }
        } else {
            flowOf(emptyList())
        }

        val artistsFlow = if (filter.includes(SearchFilter.ARTISTS)) {
            artistRepository.search(normalizedQuery).map { artists ->
                artists.map { artist ->
                    val score = calculateRelevance(normalizedQuery, artist.name)
                    SearchResult.ArtistResult(artist, score)
                }.sortedByDescending { it.relevanceScore }
            }
        } else {
            flowOf(emptyList())
        }

        val playlistsFlow = if (filter.includes(SearchFilter.PLAYLISTS)) {
            playlistRepository.search(normalizedQuery).map { playlists ->
                playlists.map { playlist ->
                    val score = calculateRelevance(
                        normalizedQuery,
                        playlist.name,
                        playlist.description,
                    )
                    SearchResult.PlaylistResult(playlist, score)
                }.sortedByDescending { it.relevanceScore }
            }
        } else {
            flowOf(emptyList())
        }

        val foldersFlow = if (filter.includes(SearchFilter.FOLDERS)) {
            folderRepository.search(normalizedQuery).map { folders ->
                folders.map { folder ->
                    val score = calculateRelevance(normalizedQuery, folder.name)
                    SearchResult.FolderResult(folder, score)
                }.sortedByDescending { it.relevanceScore }
            }
        } else {
            flowOf(emptyList())
        }

        val lyricsFlow: Flow<List<LyricsSearchHit>> =
            if (filter.includes(SearchFilter.LYRICS)) {
                // A fetch, or a track hidden or retagged, while the results are open has to reach them.
                lyricsCacheDao.observeSearchInputs().mapLatest { searchLyrics(normalizedQuery) }
            } else {
                flowOf(emptyList())
            }

        val composerFlow = if (filter == SearchFilter.ALL) {
            trackRepository.getComposersWithCount().map { it.composerNamed(normalizedQuery) }
        } else {
            flowOf(null)
        }

        return combine(
            tracksFlow,
            albumsFlow,
            artistsFlow,
            playlistsFlow,
            foldersFlow,
        ) { tracks, albums, artists, playlists, folders ->
            SearchResults(
                tracks = tracks,
                albums = albums,
                artists = artists,
                playlists = playlists,
                folders = folders,
            )
        }.combine(lyricsFlow) { results, lyrics ->
            results.copy(lyrics = lyrics)
        }.combine(composerFlow) { results, composer ->
            results.copy(composer = composer)
        }.flowOn(Dispatchers.Default)
    }

    fun getGenresWithCount(): Flow<List<GenreWithCount>> = trackRepository.getGenresWithCount()

    /** The span the year filter can cover; null when no track carries a year. */
    fun observeYearRange(): Flow<IntRange?> = facetsRepository.observeYearRange()

    /** How many tracks [search] would find for [query] under [filters], past its display limit. */
    suspend fun countTrackMatches(query: String, filters: AdvancedSearchFilters): Int =
        facetsRepository.countMatches(query.trim().lowercase(), filters)

    /**
     * Full-text search over cached lyrics.
     * A text belongs to the track closest in length, so a track appears at most once.
     */
    suspend fun searchLyrics(query: String): List<LyricsSearchHit> {
        val plan = buildSearchPlan(query)
        if (plan.isBlank) return emptyList()
        val rows = plan.variants
            .firstNotNullOfOrNull { variant ->
                lyricsCacheDao.searchFts(variant.match, LYRICS_LIMIT * LYRICS_OWNERLESS_SHARE).ifEmpty { null }
            }
            .orEmpty()
        if (rows.isEmpty()) return emptyList()
        val songs = rows.mapTo(HashSet()) { it.titleKey to it.artistKey }
        val owners = lyricsCacheDao.tracksOf(songs).groupBy { lyricsCacheKey(it.title) to lyricsCacheKey(it.artist) }
        val lengths = lyricsCacheDao.findLengthsOf(songs.map { it.first }.distinct())
            .groupBy({ it.titleKey to it.artistKey }, { it.durationMs })
        return rows.mapNotNull { row ->
            val song = row.titleKey to row.artistKey
            val versions = lengths[song].orEmpty()
            val owner = owners[song].orEmpty()
                .filter { track -> pickLyricsVersion(versions, track.durationMs) { it } == row.durationMs }
                .minByOrNull { track -> abs(track.durationMs - row.durationMs) }
                ?: return@mapNotNull null
            LyricsSearchHit(
                trackId = owner.trackId,
                trackTitle = owner.title,
                artistName = owner.artist,
                matchedLine = row.snippet.stripLrcTimestamps(),
                artworkUri = owner.artworkUri,
            )
        }.take(LYRICS_LIMIT)
    }

    /** A snippet taken from synced lyrics can start mid-tag, so drop what is left of one. */
    private fun String.stripLrcTimestamps(): String = replace(LRC_TIMESTAMP, " ").replace(WHITESPACE_RUN, " ").trim()

    fun getRecentSearches(after: Long = Long.MIN_VALUE, limit: Int = 20): Flow<List<String>> =
        searchHistoryDao.getRecent(after, limit).map { list -> list.map { it.query } }

    suspend fun saveSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return

        // IGNORE returns -1 for a query the history already holds ("searched again"), saving a COUNT.
        if (searchHistoryDao.insert(SearchHistoryEntity(query = trimmed)) == -1L) {
            searchHistoryDao.incrementFrequency(trimmed)
        }
        searchHistoryDao.trimOldEntries()
    }

    suspend fun deleteSearchEntry(query: String) {
        searchHistoryDao.deleteByQuery(query)
    }

    suspend fun clearSearchHistory(clearedAt: Long) {
        searchHistoryDao.clearUpTo(clearedAt)
    }

    fun getPopularArtists(limit: Int = 5): Flow<List<Artist>> = artistRepository.getTopByTrackCount(limit)

    /** The composers with the most tracks, spellings already tied together. */
    fun getPopularComposers(limit: Int = 3): Flow<List<ComposerWithCount>> =
        trackRepository.getComposersWithCount().map { composers ->
            composers.sortedByDescending { it.trackCount }.take(limit)
        }

    /**
     * Relevance (0..1) from exact, prefix and contains matches, then Levenshtein distance.
     */
    private fun calculateRelevance(query: String, vararg fields: String?): Float {
        var bestScore = 0f
        for (field in fields) {
            if (field == null) continue
            val normalized = field.lowercase()
            val score = when {
                normalized == query -> 1.0f

                normalized.startsWith(query) -> SCORE_PREFIX

                normalized.contains(query) -> SCORE_CONTAINS

                else -> {
                    val words = normalized.split(" ", "-", "_", ".", ",")
                    val bestWordScore = words.maxOfOrNull { word ->
                        fuzzyScore(query, word)
                    } ?: 0f
                    bestWordScore
                }
            }
            if (score > bestScore) bestScore = score
        }
        return bestScore
    }

    private fun fuzzyScore(query: String, target: String): Float {
        if (query.isEmpty() || target.isEmpty()) return 0f

        if (target.startsWith(query)) return 0.85f

        val maxLen = maxOf(query.length, target.length)
        val threshold = when {
            query.length <= SHORT_QUERY -> FUZZY_THRESHOLD_SHORT
            query.length <= MEDIUM_QUERY -> FUZZY_THRESHOLD_MEDIUM
            else -> 0.5f
        }

        // The distance is at least the length difference, so this caps the similarity from above:
        // a candidate that cannot reach the threshold is rejected without running the matrix.
        val bestPossible = 1f - abs(query.length - target.length).toFloat() / maxLen
        if (bestPossible < threshold) return 0f

        val similarity = 1f - (levenshteinDistance(query, target).toFloat() / maxLen)
        return if (similarity >= threshold) similarity * FUZZY_SCORE_WEIGHT else 0f
    }

    companion object {
        /** Exact Levenshtein distance; the caller short-circuits on the length difference. */
        fun levenshteinDistance(s1: String, s2: String): Int {
            val len1 = s1.length
            val len2 = s2.length

            if (len1 == 0) return len2
            if (len2 == 0) return len1

            // Rows run over the shorter string: O(min(m, n)) memory.
            val (short, long) = if (len1 < len2) s1 to s2 else s2 to s1
            val shortLen = short.length
            val longLen = long.length

            var prevRow = IntArray(shortLen + 1) { it }
            var currRow = IntArray(shortLen + 1)

            for (i in 1..longLen) {
                currRow[0] = i
                for (j in 1..shortLen) {
                    val cost = if (long[i - 1] == short[j - 1]) 0 else 1
                    currRow[j] = minOf(
                        currRow[j - 1] + 1, // insertion
                        prevRow[j] + 1, // deletion
                        prevRow[j - 1] + cost, // substitution
                    )
                }
                val temp = prevRow
                prevRow = currRow
                currRow = temp
            }

            return prevRow[shortLen]
        }
    }
}

/** Ranking weights: an exact prefix beats a substring, and a fuzzy hit never beats either. */
private const val SCORE_PREFIX = 0.9f
private const val SCORE_CONTAINS = 0.7f
private const val FUZZY_SCORE_WEIGHT = 0.6f

private const val LYRICS_LIMIT = 50

/** Texts are matched before their tracks are found, and some have none left: read this many times over. */
private const val LYRICS_OWNERLESS_SHARE = 2
private val LRC_TIMESTAMP = Regex("""\[\d{1,2}:\d{2}([.:]\d{1,3})?]""")
private val WHITESPACE_RUN = Regex("\\s+")

/** Short queries need to match more closely: one wrong letter out of three means nothing. */
private const val SHORT_QUERY = 3
private const val MEDIUM_QUERY = 6
private const val FUZZY_THRESHOLD_SHORT = 0.7f
private const val FUZZY_THRESHOLD_MEDIUM = 0.6f
