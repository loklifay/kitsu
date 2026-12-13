package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import dev.loklifay.kitsu.data.local.entity.LyricsCacheEntity
import dev.loklifay.kitsu.data.search.toCaseFoldingGlob
import kotlinx.coroutines.flow.Flow

@Dao
interface LyricsCacheDao {

    /** Every version cached for one song; which of them a track reads is `pickLyricsVersion`'s call. */
    @Query("SELECT * FROM lyrics_cache WHERE title_key = :titleKey AND artist_key = :artistKey")
    suspend fun findVersions(titleKey: String, artistKey: String): List<LyricsCacheEntity>

    /** [findVersions] for up to `SQL_BIND_CHUNK` titles per call, whatever the artist. */
    @Query("SELECT * FROM lyrics_cache WHERE title_key IN (:titleKeys)")
    suspend fun findVersionsOf(titleKeys: List<String>): List<LyricsCacheEntity>

    @Query(
        "SELECT title_key AS titleKey, artist_key AS artistKey, duration_ms AS durationMs FROM lyrics_cache " +
            "WHERE title_key IN (:titleKeys)",
    )
    suspend fun findLengthsOf(titleKeys: List<String>): List<LyricsLength>

    @Query("SELECT * FROM lyrics_cache WHERE title_key = :titleKey AND artist_key = :artistKey")
    fun observeVersions(titleKey: String, artistKey: String): Flow<List<LyricsCacheEntity>>

    @Query(
        """
        SELECT title_key AS titleKey, artist_key AS artistKey, duration_ms AS durationMs, cached_at AS cachedAt,
               (synced_lyrics IS NULL AND plain_lyrics IS NULL AND is_instrumental = 0) AS isNotFound
        FROM lyrics_cache
        """,
    )
    suspend fun getAnswers(): List<LyricsCacheAnswer>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrReplace(entity: LyricsCacheEntity)

    /** The answers stored for the version whose length lies in [fromMs]..[toMs]. */
    @Query(
        "DELETE FROM lyrics_cache WHERE title_key = :titleKey AND artist_key = :artistKey " +
            "AND duration_ms BETWEEN :fromMs AND :toMs",
    )
    suspend fun deleteVersion(titleKey: String, artistKey: String, fromMs: Long, toMs: Long)

    @Query(
        "SELECT * FROM lyrics_cache WHERE title_key = :titleKey AND artist_key = :artistKey " +
            "AND duration_ms BETWEEN :fromMs AND :toMs",
    )
    suspend fun findVersion(titleKey: String, artistKey: String, fromMs: Long, toMs: Long): List<LyricsCacheEntity>

    @Insert
    suspend fun insertAll(entities: List<LyricsCacheEntity>)

    /** One write of a version's answer: what was stored for that version goes, the others stay; returns what went. */
    @Transaction
    suspend fun replaceVersion(entity: LyricsCacheEntity, fromMs: Long, toMs: Long): List<LyricsCacheEntity> {
        val replaced = findVersion(entity.titleKey, entity.artistKey, fromMs, toMs)
        deleteVersion(entity.titleKey, entity.artistKey, fromMs, toMs)
        insertOrReplace(entity)
        return replaced
    }

    /** The version's answers become exactly [rows], whatever it holds now. */
    @Transaction
    suspend fun restoreVersion(
        titleKey: String,
        artistKey: String,
        fromMs: Long,
        toMs: Long,
        rows: List<LyricsCacheEntity>,
    ) {
        deleteVersion(titleKey, artistKey, fromMs, toMs)
        insertAll(rows)
    }

    /**
     * Full-text search over cached lyrics; `snippet()` returns the matching fragment. The FTS table must not
     * be aliased: MATCH only resolves against its real name.
     */
    @Query(
        """
        SELECT l.title_key AS titleKey, l.artist_key AS artistKey, l.duration_ms AS durationMs,
               snippet(lyrics_fts, '', '', '…', -1, $SNIPPET_TOKENS) AS snippet
        FROM lyrics_fts
        JOIN lyrics_cache l ON l.id = lyrics_fts.docid
        WHERE lyrics_fts MATCH :match AND l.is_instrumental = 0
        LIMIT :limit
        """,
    )
    suspend fun searchFts(match: String, limit: Int): List<LyricsSnippet>

    @RawQuery
    suspend fun findTracks(query: SupportSQLiteQuery): List<LyricsOwner>

    /**
     * The visible tracks titled and credited as [songs] say, case folded: one pass over `tracks` for
     * the lot. GLOB, since only a character class folds Cyrillic; the caller compares the keys again.
     */
    suspend fun tracksOf(songs: Collection<Pair<String, String>>): List<LyricsOwner> {
        if (songs.isEmpty()) return emptyList()
        val match = songs.joinToString(" OR ") { "(title GLOB ? AND artist GLOB ?)" }
        val args = songs.flatMap { (title, artist) -> listOf(title.toCaseFoldingGlob(), artist.toCaseFoldingGlob()) }
        return findTracks(
            SimpleSQLiteQuery(
                "SELECT id AS trackId, title, artist, artwork_uri AS artworkUri, duration AS durationMs " +
                    "FROM tracks WHERE is_hidden = 0 AND ($match) ORDER BY id",
                args.toTypedArray(),
            ),
        )
    }

    /**
     * Re-emits on every write to what [searchFts] reads, so an open search reruns; the value itself is meaningless.
     */
    @Query("SELECT (SELECT COUNT(*) FROM lyrics_cache) + (SELECT COUNT(*) FROM tracks)")
    fun observeSearchInputs(): Flow<Int>
}

/**
 * A cached text that matched, by its folded keys. The track it belongs to is found apart from SQL
 * (`SearchService`): the keys are folded by Kotlin, and SQLite's `LOWER` leaves Cyrillic alone.
 */
data class LyricsSnippet(val titleKey: String, val artistKey: String, val durationMs: Long, val snippet: String)

data class LyricsLength(val titleKey: String, val artistKey: String, val durationMs: Long)

data class LyricsOwner(
    val trackId: Long,
    val title: String,
    val artist: String,
    val artworkUri: String?,
    val durationMs: Long,
)

data class LyricsCacheAnswer(
    val titleKey: String,
    val artistKey: String,
    val durationMs: Long,
    val cachedAt: Long,
    val isNotFound: Boolean,
)

private const val SNIPPET_TOKENS = -12
