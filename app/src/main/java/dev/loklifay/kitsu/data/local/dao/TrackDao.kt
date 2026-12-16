package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteQuery
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.dao.TrackSearchClauses.GLOB_MATCH
import dev.loklifay.kitsu.data.local.dao.TrackSearchClauses.NARROWED
import dev.loklifay.kitsu.data.local.dao.TrackSearchClauses.SEARCH_FILTERS
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistTrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackStatsEntity
import dev.loklifay.kitsu.data.local.entity.TrackWithStats
import dev.loklifay.kitsu.data.local.entity.withSortKeys
import dev.loklifay.kitsu.data.search.toSortKey
import dev.loklifay.kitsu.domain.model.DurationBucket
import dev.loklifay.kitsu.domain.model.SelectionSummary
import dev.loklifay.kitsu.domain.model.SystemPlaylistCounts
import dev.loklifay.kitsu.util.DecodeSpan
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Dao
interface TrackDao {

    /**
     * IGNORE, not REPLACE: the implied delete would cascade to the track's playlist entries, history and
     * bookmarks. Returns -1 when the path is already in the library.
     */
    suspend fun insert(track: TrackEntity): Long = insertRow(track.withSortKeys())

    /** One transaction for the whole list; a scan otherwise commits, and rebuilds FTS, per track. */
    suspend fun insertAll(tracks: List<TrackEntity>): List<Long> = insertRows(tracks.map { it.withSortKeys() })

    suspend fun update(track: TrackEntity) = updateRow(track.withSortKeys())

    /** A moved or renamed file; the rest of the row is left to whoever wrote it last. Returns the rows written. */
    suspend fun moveFile(trackId: Long, file: File, folderId: Long?): Int =
        updateFileLocation(trackId, file.absolutePath, file.name, file.name.toSortKey(), folderId)

    @Query(
        "UPDATE tracks SET file_path = :filePath, file_name = :fileName, file_name_key = :fileNameKey, " +
            "folder_id = :folderId WHERE id = :trackId",
    )
    suspend fun updateFileLocation(
        trackId: Long,
        filePath: String,
        fileName: String,
        fileNameKey: String,
        folderId: Long?,
    ): Int

    suspend fun updateAll(tracks: List<TrackEntity>) = updateRows(tracks.map { it.withSortKeys() })

    /** Writes the sort keys as given; everything else goes through [insert]. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRow(track: TrackEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRows(tracks: List<TrackEntity>): List<Long>

    @Update
    suspend fun updateRow(track: TrackEntity)

    @Update
    suspend fun updateRows(tracks: List<TrackEntity>)

    @Query("DELETE FROM tracks WHERE id = :trackId")
    suspend fun deleteById(trackId: Long)

    @Query("DELETE FROM tracks WHERE id IN (:trackIds)")
    suspend fun deleteByIds(trackIds: List<Long>): Int

    @Query("SELECT * FROM tracks WHERE id = :id")
    fun getById(id: Long): Flow<TrackEntity?>

    /** The whole file's row; a cue image has one per track of its sheet, which [getAllByFilePath] reads. */
    @Query("SELECT * FROM tracks WHERE file_path = :filePath AND cue_track = 0 LIMIT 1")
    suspend fun getByFilePath(filePath: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE file_path = :filePath AND cue_track = :cueTrack LIMIT 1")
    suspend fun getByFileAndCueTrack(filePath: String, cueTrack: Int): TrackEntity?

    @Query("SELECT * FROM tracks WHERE file_path = :filePath ORDER BY cue_track")
    suspend fun getAllByFilePath(filePath: String): List<TrackEntity>

    /** The tracks a cue sheet cuts, by the sheet's path: the `.cue` file, or the image for an embedded one. */
    @Query("SELECT * FROM tracks WHERE cue_sheet = :sheetPath AND cue_track > 0 ORDER BY cue_track")
    suspend fun getByCueSheet(sheetPath: String): List<TrackEntity>

    /** The `.cue` files the library's tracks come from; embedded sheets are left out. */
    @Query("SELECT DISTINCT cue_sheet FROM tracks WHERE cue_track > 0 AND cue_sheet != file_path")
    suspend fun getCueSheetFiles(): List<String>

    /** How the library holds the files of these folders, to compare with the sheets lying beside them. */
    @Query(
        "SELECT t.file_path AS filePath, t.cue_track AS cueTrack, t.cue_sheet AS cueSheet, " +
            "t.date_modified AS dateModified, t.duration FROM tracks t " +
            "JOIN folders f ON f.id = t.folder_id WHERE f.path IN (:folderPaths)",
    )
    suspend fun getCueStatesIn(folderPaths: List<String>): List<CueRowState>

    @Query("SELECT id FROM tracks WHERE is_hidden = 0 ORDER BY title_key ASC")
    fun getAllTrackIds(): Flow<List<Long>>

    @Query("SELECT id FROM tracks WHERE is_hidden = 0 AND library_hidden = 0 ORDER BY title_key ASC")
    fun getLibraryTrackIds(): Flow<List<Long>>

    @Query("SELECT * FROM tracks WHERE album_id = :albumId AND is_hidden = 0 ORDER BY disc_number, track_number")
    fun getTracksByAlbumId(albumId: Long): Flow<List<TrackEntity>>

    @Query(
        "SELECT t.* FROM tracks t JOIN track_artists ta ON ta.track_id = t.id " +
            "WHERE ta.artist_id = :artistId AND t.is_hidden = 0 ORDER BY t.title_key ASC",
    )
    fun observeTracksByArtistId(artistId: Long): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE folder_id = :folderId AND is_hidden = 0 ORDER BY file_name_key ASC")
    fun getTracksByFolderId(folderId: Long): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE genre = :genre AND is_hidden = 0 ORDER BY title_key ASC")
    fun getTracksByGenre(genre: String): Flow<List<TrackEntity>>

    /** A negative [limit] is SQLite's "no limit". */
    @Query(
        "SELECT * FROM tracks WHERE is_favorite = 1 AND is_hidden = 0 ORDER BY title_key ASC LIMIT :limit",
    )
    fun getFavorites(limit: Int = -1): Flow<List<TrackEntity>>

    /** The four system playlists' sizes in one statement; a null [recentlyAddedSince] counts none. */
    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM tracks WHERE is_favorite = 1 AND is_hidden = 0) AS favorites,
            (SELECT COUNT(DISTINCT h.track_id) FROM playback_history h
                JOIN tracks t ON t.id = h.track_id WHERE t.is_hidden = 0 AND h.in_history = 1) AS recentlyPlayed,
            (SELECT COUNT(*) FROM track_stats s
                JOIN tracks t ON t.id = s.track_id WHERE s.play_count > 0 AND t.is_hidden = 0) AS mostPlayed,
            (SELECT COUNT(*) FROM tracks
                WHERE :recentlyAddedSince IS NOT NULL AND date_added >= :recentlyAddedSince AND is_hidden = 0
            ) AS recentlyAdded
    """,
    )
    fun observeSystemPlaylistCounts(recentlyAddedSince: Long?): Flow<SystemPlaylistCounts>

    @Query(
        """
        SELECT t.*, s.play_count, s.last_played_at, s.saved_position FROM tracks t
        INNER JOIN playback_history h ON t.id = h.track_id
        LEFT JOIN track_stats s ON s.track_id = t.id
        WHERE t.is_hidden = 0 AND h.in_history = 1
        GROUP BY t.id
        ORDER BY MAX(h.played_at) DESC
        LIMIT :limit
    """,
    )
    fun getRecentlyPlayed(limit: Int = 50): Flow<List<TrackWithStats>>

    @Query(
        """
        SELECT t.*, s.play_count, s.last_played_at, s.saved_position FROM tracks t
        JOIN track_stats s ON s.track_id = t.id
        WHERE s.play_count > 0 AND t.is_hidden = 0
        ORDER BY s.play_count DESC
        LIMIT :limit
    """,
    )
    fun getMostPlayed(limit: Int = 50): Flow<List<TrackWithStats>>

    @Query("SELECT * FROM tracks WHERE date_added >= :since AND is_hidden = 0 ORDER BY date_added DESC LIMIT :limit")
    fun getRecentlyAdded(since: Long, limit: Int = -1): Flow<List<TrackEntity>>

    /**
     * Full-text lookup. The FTS table must not be aliased (MATCH only resolves against its real
     * name), and `docid` is the row id it shares with `tracks`.
     */
    @Query(
        "SELECT t.* FROM tracks_fts JOIN tracks t ON t.id = tracks_fts.docid " +
            "LEFT JOIN track_stats s ON s.track_id = t.id " +
            "WHERE tracks_fts MATCH :match AND t.is_hidden = 0 $SEARCH_FILTERS " +
            "ORDER BY COALESCE(s.play_count, 0) DESC LIMIT :limit",
    )
    suspend fun searchFts(
        match: String,
        limit: Int,
        genres: List<String> = emptyList(),
        anyGenre: Boolean = genres.isEmpty(),
        yearFrom: Int? = null,
        yearTo: Int? = null,
        minDurationMs: Long? = null,
        maxDurationMs: Long? = null,
    ): List<TrackEntity>

    /** [searchFts] without the ranking and the limit: what "it will find N" counts. */
    @Query(
        "SELECT t.id FROM tracks_fts JOIN tracks t ON t.id = tracks_fts.docid " +
            "WHERE tracks_fts MATCH :match AND t.is_hidden = 0 $SEARCH_FILTERS",
    )
    suspend fun searchFtsIds(
        match: String,
        genres: List<String> = emptyList(),
        anyGenre: Boolean = genres.isEmpty(),
        yearFrom: Int? = null,
        yearTo: Int? = null,
        minDurationMs: Long? = null,
        maxDurationMs: Long? = null,
    ): List<Long>

    /**
     * Fallback for what the token index misses (a fragment inside a word, CJK, Ё against Е).
     * A folded GLOB is SQLite's only case-insensitive substring match for Cyrillic. [scope] is the `artist:` column.
     */
    @Query(
        "SELECT t.* FROM tracks t LEFT JOIN track_stats s ON s.track_id = t.id " +
            "WHERE t.is_hidden = 0 AND $GLOB_MATCH $SEARCH_FILTERS " +
            "ORDER BY COALESCE(s.play_count, 0) DESC LIMIT :limit",
    )
    suspend fun searchGlob(
        pattern: String,
        limit: Int,
        scope: String? = null,
        genres: List<String> = emptyList(),
        anyGenre: Boolean = genres.isEmpty(),
        yearFrom: Int? = null,
        yearTo: Int? = null,
        minDurationMs: Long? = null,
        maxDurationMs: Long? = null,
    ): List<TrackEntity>

    /** [searchGlob] without the ranking and the limit. */
    @Query("SELECT t.id FROM tracks t WHERE t.is_hidden = 0 AND $GLOB_MATCH $SEARCH_FILTERS")
    suspend fun searchGlobIds(
        pattern: String,
        scope: String? = null,
        genres: List<String> = emptyList(),
        anyGenre: Boolean = genres.isEmpty(),
        yearFrom: Int? = null,
        yearTo: Int? = null,
        minDurationMs: Long? = null,
        maxDurationMs: Long? = null,
    ): List<Long>

    @Query(
        "SELECT MIN(year) AS minYear, MAX(year) AS maxYear FROM tracks " +
            "WHERE is_hidden = 0 AND year IS NOT NULL AND year > 0",
    )
    fun observeYearBounds(): Flow<YearBounds>

    /** Re-emits on every write to `tracks`, so an open search can rerun itself. */
    @Query("SELECT COUNT(*) FROM tracks")
    fun observeTracksChanged(): Flow<Int>

    @Query("UPDATE tracks SET is_favorite = :isFavorite WHERE id = :trackId")
    suspend fun setFavorite(trackId: Long, isFavorite: Boolean)

    /** Null once the track is gone. */
    @Query("SELECT is_favorite FROM tracks WHERE id = :trackId")
    fun observeFavorite(trackId: Long): Flow<Boolean?>

    @Query("SELECT id FROM tracks WHERE id IN (:trackIds) AND is_favorite != :isFavorite")
    suspend fun idsNotFavorite(trackIds: List<Long>, isFavorite: Boolean): List<Long>

    @Query("UPDATE tracks SET is_favorite = :isFavorite WHERE id IN (:trackIds)")
    suspend fun setFavoriteIn(trackIds: List<Long>, isFavorite: Boolean)

    /** Returns the tracks this changed, so an undo puts back only them; one invalidation for the lot. */
    @Transaction
    suspend fun setFavorites(trackIds: Collection<Long>, isFavorite: Boolean): List<Long> =
        trackIds.toList().chunked(SQL_BIND_CHUNK).flatMap { chunk ->
            idsNotFavorite(chunk, isFavorite).also { if (it.isNotEmpty()) setFavoriteIn(it, isFavorite) }
        }

    @Query(
        "SELECT COUNT(*) AS count, COALESCE(SUM(is_favorite), 0) AS favorites, " +
            "COALESCE(SUM(cue_track > 0 AND cue_sheet IS NOT NULL), 0) AS cueTracks " +
            "FROM tracks WHERE id IN (:trackIds)",
    )
    suspend fun summarize(trackIds: List<Long>): SelectionSummary

    /** Through [dev.loklifay.kitsu.data.LibraryGraphWriter.setHidden]: every count skips hidden tracks. */
    @Query("UPDATE tracks SET is_hidden = :hidden WHERE id IN (:trackIds)")
    suspend fun setHidden(trackIds: List<Long>, hidden: Boolean)

    @Query("UPDATE tracks SET library_hidden = :hidden WHERE id IN (:trackIds)")
    suspend fun setHiddenFromLibrary(trackIds: List<Long>, hidden: Boolean)

    @Query("SELECT id FROM tracks WHERE is_hidden = 1")
    suspend fun getHiddenTrackIds(): List<Long>

    @Query("SELECT DISTINCT folder_id FROM tracks WHERE folder_id IS NOT NULL")
    suspend fun getFolderIdsWithTracks(): List<Long>

    /** The track side of [FolderDao.movePathPrefix]: every file under [oldPath] now lives under [newPath]. */
    @Query(
        "UPDATE tracks SET file_path = :newPath || substr(file_path, length(:oldPath) + 1), " +
            "cue_sheet = CASE WHEN substr(cue_sheet, 1, length(:oldPath) + 1) = :oldPath || '/' " +
            "THEN :newPath || substr(cue_sheet, length(:oldPath) + 1) ELSE cue_sheet END " +
            "WHERE substr(file_path, 1, length(:oldPath) + 1) = :oldPath || '/'",
    )
    suspend fun movePathPrefix(oldPath: String, newPath: String)

    @Query("SELECT * FROM tracks WHERE substr(file_path, 1, length(:path) + 1) = :path || '/'")
    suspend fun getUnder(path: String): List<TrackEntity>

    @Query("SELECT DISTINCT file_path FROM tracks WHERE substr(file_path, 1, length(:path) + 1) = :path || '/'")
    suspend fun getPathsUnder(path: String): List<String>

    @Query("SELECT COUNT(*) FROM tracks WHERE folder_id = :folderId AND is_hidden = 0")
    suspend fun countInFolder(folderId: Long): Int

    @Query("UPDATE tracks SET album_id = :albumId WHERE id = :trackId")
    suspend fun updateAlbumId(trackId: Long, albumId: Long?)

    /**
     * Follows a file Kitsu rewrote without changing any stored field, so its extended tags are not read
     * again. Zero rows when the row changed meanwhile.
     */
    @Query(
        """
        UPDATE tracks SET date_modified = :to,
            extended_tags_modified = CASE WHEN extended_tags_modified = :from THEN :to ELSE extended_tags_modified END
        WHERE id = :trackId AND date_modified = :from
    """,
    )
    suspend fun restamp(trackId: Long, from: Long, to: Long): Int

    /** Tracks whose album is spelled exactly like their folder: what MediaStore writes for a file with no album tag. */
    @Query(
        "SELECT t.id AS id, t.file_path AS filePath, t.artist AS artist, t.album_id AS albumId " +
            "FROM tracks t JOIN folders f ON f.id = t.folder_id WHERE t.album = f.name",
    )
    suspend fun getTracksWithFolderNamedAlbum(): List<FolderNamedAlbumTrack>

    @Query("UPDATE tracks SET album = NULL, album_key = NULL, album_id = NULL WHERE id IN (:trackIds)")
    suspend fun clearAlbum(trackIds: List<Long>)

    @Query("UPDATE tracks SET artwork_uri = :artworkUri WHERE file_path = :filePath")
    suspend fun updateArtworkUriByPath(filePath: String, artworkUri: String)

    @Query("UPDATE tracks SET artwork_uri = NULL")
    suspend fun clearAllArtwork()

    @Query("UPDATE tracks SET artwork_uri = NULL WHERE id = :trackId")
    suspend fun clearArtwork(trackId: Long)

    // The tag editor's suggestions. [glob] folds case per character (see TextFolding): LIKE would fold
    // ASCII only, so a Cyrillic prefix would never match its capitalised form.
    @Query(
        "SELECT artist FROM tracks WHERE artist GLOB :glob GROUP BY artist ORDER BY COUNT(*) DESC LIMIT :limit",
    )
    suspend fun suggestArtists(glob: String, limit: Int): List<String>

    @Query(
        "SELECT album FROM tracks WHERE album GLOB :glob GROUP BY album ORDER BY COUNT(*) DESC LIMIT :limit",
    )
    suspend fun suggestAlbums(glob: String, limit: Int): List<String>

    @Query(
        "SELECT album_artist FROM tracks WHERE album_artist GLOB :glob " +
            "GROUP BY album_artist ORDER BY COUNT(*) DESC LIMIT :limit",
    )
    suspend fun suggestAlbumArtists(glob: String, limit: Int): List<String>

    @Query(
        "SELECT genre FROM tracks WHERE genre GLOB :glob GROUP BY genre ORDER BY COUNT(*) DESC LIMIT :limit",
    )
    suspend fun suggestGenres(glob: String, limit: Int): List<String>

    @Query(
        "SELECT composer FROM tracks WHERE composer GLOB :glob GROUP BY composer ORDER BY COUNT(*) DESC LIMIT :limit",
    )
    suspend fun suggestComposers(glob: String, limit: Int): List<String>

    @Query(
        "SELECT lyricist FROM tracks WHERE lyricist GLOB :glob GROUP BY lyricist ORDER BY COUNT(*) DESC LIMIT :limit",
    )
    suspend fun suggestLyricists(glob: String, limit: Int): List<String>

    @Query(
        "SELECT conductor FROM tracks WHERE conductor GLOB :glob " +
            "GROUP BY conductor ORDER BY COUNT(*) DESC LIMIT :limit",
    )
    suspend fun suggestConductors(glob: String, limit: Int): List<String>

    @Query(
        "SELECT orchestra FROM tracks WHERE orchestra GLOB :glob " +
            "GROUP BY orchestra ORDER BY COUNT(*) DESC LIMIT :limit",
    )
    suspend fun suggestOrchestras(glob: String, limit: Int): List<String>

    @Query("SELECT work FROM tracks WHERE work GLOB :glob GROUP BY work ORDER BY COUNT(*) DESC LIMIT :limit")
    suspend fun suggestWorks(glob: String, limit: Int): List<String>

    /** Every cover file a row points at: what the artwork store must keep. */
    @Query(
        "SELECT artwork_uri FROM tracks WHERE artwork_uri IS NOT NULL " +
            "UNION SELECT artwork_uri FROM albums WHERE artwork_uri IS NOT NULL " +
            "UNION SELECT artwork_uri FROM artists WHERE artwork_uri IS NOT NULL " +
            "UNION SELECT cover_uri FROM playlists WHERE cover_uri IS NOT NULL",
    )
    suspend fun getReferencedArtworkUris(): List<String>

    @Query(
        "UPDATE tracks SET artwork_uri = :newPrefix || substr(artwork_uri, length(:oldPrefix) + 1) " +
            "WHERE substr(artwork_uri, 1, length(:oldPrefix)) = :oldPrefix",
    )
    suspend fun rebaseArtworkUris(oldPrefix: String, newPrefix: String)

    @Query("UPDATE tracks SET artwork_uri = NULL WHERE artwork_uri = :artworkUri")
    suspend fun clearArtworkUri(artworkUri: String)

    @Query(
        "UPDATE tracks SET artwork_uri = :artworkUri " +
            "WHERE album_id = :albumId AND (artwork_uri IS NULL OR artwork_uri = '')",
    )
    suspend fun fillMissingArtworkForAlbum(albumId: Long, artworkUri: String)

    @Query("SELECT COUNT(*) FROM tracks WHERE is_hidden = 0")
    fun getTrackCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM tracks WHERE is_hidden = 0 AND library_hidden = 0")
    fun getLibraryTrackCount(): Flow<Int>

    @Query("SELECT file_path FROM tracks")
    suspend fun getAllFilePaths(): List<String>

    @Query("SELECT id, file_path AS filePath FROM tracks")
    suspend fun getAllTrackPaths(): List<TrackPath>

    /** Files the library holds as one track each, cue images excluded. */
    @Query("SELECT file_path FROM tracks WHERE cue_track = 0")
    suspend fun getWholeFilePaths(): List<String>

    /** [getWholeFilePaths] with each file's length, which decides whether a sheet would cut it. */
    @Query("SELECT id, file_path AS filePath, duration AS durationMs FROM tracks WHERE cue_track = 0")
    suspend fun getWholeFileLengths(): List<WholeFile>

    @Query("SELECT id FROM tracks WHERE cue_track > 0")
    suspend fun getCueTrackIds(): List<Long>

    @Query(
        "SELECT id, file_path AS filePath, cue_start_us AS cueStartUs, cue_end_us AS cueEndUs, " +
            "cue_track AS cueTrack FROM tracks",
    )
    suspend fun getAllTrackSpans(): List<TrackSpan>

    /**
     * What a scan compares a file against; whole [TrackEntity] rows would cost tens of megabytes, so artwork
     * is reported as one bit.
     */
    @Query(
        "SELECT file_path AS filePath, date_modified AS dateModified, " +
            "(artwork_uri IS NULL OR artwork_uri = '') AS artworkMissing, album_id AS albumId, " +
            "id, cue_track AS cueTrack FROM tracks",
    )
    suspend fun getScanFingerprints(): List<ScanFingerprint>

    /**
     * Rows past [afterPath] whose extended tags were never read or are stale, by path so the tracks of one
     * cue image arrive together. The cursor moves a pass past a file it could not open.
     */
    @Query(
        "SELECT id, file_path AS filePath, date_modified AS dateModified, cue_track AS cueTrack, " +
            "cue_sheet AS cueSheet FROM tracks WHERE extended_tags_modified IS NOT date_modified " +
            "AND file_path > :afterPath ORDER BY file_path, cue_track LIMIT :limit",
    )
    suspend fun getExtendedTagsPending(afterPath: String, limit: Int): List<ExtendedTagsCandidate>

    @Query("SELECT COUNT(*) FROM tracks WHERE extended_tags_modified IS NOT date_modified")
    suspend fun countExtendedTagsPending(): Int

    @Query("UPDATE tracks SET extended_tags_modified = NULL WHERE extended_tags_modified IS NOT NULL")
    suspend fun forgetExtendedTags()

    @Query("SELECT COUNT(*) FROM tracks WHERE extended_tags_modified IS NOT date_modified")
    fun observeExtendedTagsPending(): Flow<Int>

    /** The sort tags of every track in [albumIds], for the albums' own sort names. */
    @Query(
        "SELECT album_id AS albumId, artist, album_artist AS albumArtist, artist_sort AS artistSort, " +
            "album_artist_sort AS albumArtistSort, album_sort AS albumSort FROM tracks WHERE album_id IN (:albumIds)",
    )
    suspend fun getSortTagsOfAlbums(albumIds: List<Long>): List<SortTagRow>

    /** The sort tags of every track that names one of [names] as its artist or album artist. */
    @Query(
        "SELECT album_id AS albumId, artist, album_artist AS albumArtist, artist_sort AS artistSort, " +
            "album_artist_sort AS albumArtistSort, album_sort AS albumSort FROM tracks " +
            "WHERE artist IN (:names) OR album_artist IN (:names)",
    )
    suspend fun getSortTagsOfArtists(names: List<String>): List<SortTagRow>

    @RawQuery(observedEntities = [TrackEntity::class, PlaylistTrackEntity::class, PlaylistEntity::class])
    fun observeEntryOrder(query: SupportSQLiteQuery): Flow<List<EntryOrderRow>>

    @RawQuery(observedEntities = [TrackEntity::class])
    fun observeOrder(query: SupportSQLiteQuery): Flow<List<OrderRow>>

    /** The same for the order that reads the play counts, and so re-runs with them. */
    @RawQuery(observedEntities = [TrackEntity::class, TrackStatsEntity::class])
    fun observeOrderWithStats(query: SupportSQLiteQuery): Flow<List<OrderRow>>

    @RawQuery(observedEntities = [TrackEntity::class])
    fun observeGroupedOrder(query: SupportSQLiteQuery): Flow<List<GroupedOrderRow>>

    // The detail screens' orders: each the same filter and order as the list query it pages, with the
    // length the screen's header totals. A non-null :glob narrows them as the playlist picker's search.

    @Query(
        "SELECT id, duration FROM tracks WHERE genre = :genre AND is_hidden = 0 $NARROWED " +
            "ORDER BY title_key ASC, id ASC",
    )
    fun observeGenreOrder(genre: String, glob: String? = null): Flow<List<TimedOrderRow>>

    @Query(
        "SELECT id, duration FROM tracks WHERE folder_id = :folderId AND is_hidden = 0 $NARROWED " +
            "ORDER BY file_name_key ASC, id ASC",
    )
    fun observeFolderOrder(folderId: Long, glob: String? = null): Flow<List<TimedOrderRow>>

    @Query(
        "SELECT id, duration FROM tracks WHERE album_id = :albumId AND is_hidden = 0 $NARROWED " +
            "ORDER BY disc_number, track_number, title_key, id",
    )
    fun observeAlbumOrder(albumId: Long, glob: String? = null): Flow<List<TimedOrderRow>>

    @Query(
        "SELECT id, duration FROM tracks WHERE id IN " +
            "(SELECT track_id FROM track_artists WHERE artist_id = :artistId) AND is_hidden = 0 $NARROWED " +
            "ORDER BY title_key ASC, id ASC",
    )
    fun observeArtistOrder(artistId: Long, glob: String? = null): Flow<List<TimedOrderRow>>

    @Query(
        "SELECT id, duration FROM tracks WHERE is_favorite = 1 AND is_hidden = 0 $NARROWED " +
            "ORDER BY title_key ASC, id ASC",
    )
    fun observeFavoritesOrder(glob: String? = null): Flow<List<TimedOrderRow>>

    @Query(
        "SELECT id, duration FROM tracks WHERE date_added >= :since AND is_hidden = 0 $NARROWED " +
            "ORDER BY date_added DESC, id DESC",
    )
    fun observeRecentlyAddedOrder(since: Long, glob: String? = null): Flow<List<TimedOrderRow>>

    /** A playlist's stored rows in its order; for a smart one, the last result of its rules. */
    @Query(
        "SELECT t.id AS id, t.duration AS duration FROM playlist_tracks pt JOIN tracks t ON t.id = pt.track_id " +
            "JOIN playlists p ON p.id = pt.playlist_id AND p.is_deleted = 0 " +
            "WHERE pt.playlist_id = :playlistId AND t.is_hidden = 0 ORDER BY pt.position, pt.id",
    )
    fun observePlaylistOrder(playlistId: Long): Flow<List<TimedOrderRow>>

    /** Every distinct composer tag of the visible library with its sort tag and how many tracks carry them. */
    @Query(
        "SELECT composer, composer_sort AS composerSort, COUNT(*) AS trackCount FROM tracks " +
            "WHERE composer IS NOT NULL AND is_hidden = 0 GROUP BY composer, composer_sort",
    )
    fun observeComposerRows(): Flow<List<ComposerRow>>

    @Query(
        "SELECT composer, composer_sort AS composerSort, COUNT(*) AS trackCount FROM tracks " +
            "WHERE composer IS NOT NULL AND is_hidden = 0 GROUP BY composer, composer_sort",
    )
    suspend fun getComposerRows(): List<ComposerRow>

    /** The sort names composers already carry, most used first, for a new one to be tied to. */
    @Query(
        "SELECT composer_sort FROM tracks WHERE composer_sort GLOB :glob " +
            "GROUP BY composer_sort ORDER BY COUNT(*) DESC LIMIT :limit",
    )
    suspend fun suggestComposerSorts(glob: String, limit: Int): List<String>

    /** The visible tracks carrying one of [tags] as their composer tag, album by album. */
    fun observeTracksWithComposerTags(tags: List<String>): Flow<List<TrackEntity>> =
        observeTrackRows(LibrarySortSql.composerTracks("*", tags))

    /** [observeTracksWithComposerTags] without the rows: what the order and its work headings need. */
    fun observeComposerOrder(tags: List<String>): Flow<List<ComposerOrderRow>> = observeComposerOrderRows(
        LibrarySortSql.composerTracks("id, duration, work, album_id AS albumId, disc_number AS discNumber", tags),
    )

    @RawQuery(observedEntities = [TrackEntity::class])
    fun observeTrackRows(query: SupportSQLiteQuery): Flow<List<TrackEntity>>

    @RawQuery(observedEntities = [TrackEntity::class])
    fun observeComposerOrderRows(query: SupportSQLiteQuery): Flow<List<ComposerOrderRow>>

    // Genres are few: ordered in Kotlin, no sort-key column.
    fun getGenresWithCount(): Flow<List<GenreInfo>> =
        getGenreRows().map { genres -> genres.sortedBy { it.genre.toSortKey() } }

    @Query(
        """
        SELECT genre, COUNT(*) as trackCount
        FROM tracks
        WHERE genre IS NOT NULL AND is_hidden = 0
        GROUP BY genre
    """,
    )
    fun getGenreRows(): Flow<List<GenreInfo>>

    /**
     * Candidates for the "same tags" duplicate view; the pairing happens in Kotlin, since SQLite folds
     * only ASCII case and a duration self-join measured 6.6 s on 20k rows. `file_path` order is free.
     */
    @Query("SELECT * FROM tracks WHERE is_hidden = 0 ORDER BY file_path")
    fun getDuplicateCandidates(): Flow<List<TrackEntity>>

    @Query("DELETE FROM tracks WHERE file_path IN (:filePaths)")
    suspend fun deleteByFilePaths(filePaths: List<String>): Int

    /**
     * Rows the scan filters no longer admit, e.g. after the minimum duration was raised. By row, not by
     * path: one short track of a cue image must not take the image's other tracks with it.
     */
    @Query(
        "SELECT id FROM tracks " +
            "WHERE duration < :minDurationMs OR (:maxDurationMs > 0 AND duration > :maxDurationMs)",
    )
    suspend fun getIdsOutsideDurationRange(minDurationMs: Long, maxDurationMs: Long): List<Long>

    /** Rechecks the length, which may have changed since [getIdsOutsideDurationRange]. */
    @Query(
        "DELETE FROM tracks WHERE id IN (:trackIds) " +
            "AND (duration < :minDurationMs OR (:maxDurationMs > 0 AND duration > :maxDurationMs))",
    )
    suspend fun deleteOutsideDurationRange(trackIds: List<Long>, minDurationMs: Long, maxDurationMs: Long): Int

    /** Includes hidden rows: a scan filter drops them too (see [getIdsOutsideDurationRange]). */
    @Query(DURATION_BUCKETS)
    fun getDurationBuckets(bucketMs: Long): Flow<List<DurationBucket>>

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    suspend fun getTrackById(id: Long): TrackEntity?

    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    suspend fun getTracksByIds(ids: List<Long>): List<TrackEntity>

    /** Follows a few [ids], hidden rows included, in no particular order. */
    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    fun observeTracksByIds(ids: List<Long>): Flow<List<TrackEntity>>

    /** Any number of [ids], read in [SQL_BIND_CHUNK] batches: each found row once, in no particular order. */
    suspend fun getTracksIn(ids: Collection<Long>): List<TrackEntity> =
        ids.distinct().chunked(SQL_BIND_CHUNK).flatMap { getTracksByIds(it) }

    suspend fun getTrackMap(ids: Collection<Long>): Map<Long, TrackEntity> = getTracksIn(ids).associateBy { it.id }

    @Query("SELECT id, album_id AS albumId, folder_id AS folderId FROM tracks WHERE id IN (:ids)")
    suspend fun getPlacements(ids: List<Long>): List<TrackPlacement>

    @Query("SELECT id, file_path AS filePath, cue_sheet AS cueSheet FROM tracks WHERE id IN (:ids)")
    suspend fun getFileSources(ids: List<Long>): List<TrackFileSource>

    /** Hidden rows included: a backup must carry them, and the Wi-Fi client lists them. */
    @Query("SELECT * FROM tracks ORDER BY title_key ASC")
    suspend fun getAllTracksList(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE is_hidden = 0 ORDER BY title_key ASC")
    suspend fun getVisibleTracksList(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE is_hidden = 0 AND library_hidden = 0 ORDER BY title_key ASC")
    suspend fun getLibraryTracksList(): List<TrackEntity>

    /**
     * A page of the Wi-Fi client's list after ([afterKey], [afterId]), hidden rows only on request. A cursor,
     * not an offset, so the last page costs what the first does: `>=` seeks the title-key index.
     */
    @Query(
        "SELECT * FROM tracks WHERE (:includeHidden OR is_hidden = 0) " +
            "AND duration >= :minDurationMs AND (:maxDurationMs <= 0 OR duration <= :maxDurationMs) " +
            "AND title_key >= :afterKey AND NOT (title_key = :afterKey AND id <= :afterId) " +
            "ORDER BY title_key ASC, id ASC LIMIT :limit",
    )
    suspend fun getTracksInDurationRangePage(
        includeHidden: Boolean,
        minDurationMs: Long,
        maxDurationMs: Long,
        afterKey: String,
        afterId: Long,
        limit: Int,
    ): List<TrackEntity>

    @Query(
        "SELECT COUNT(*) FROM tracks WHERE (:includeHidden OR is_hidden = 0) " +
            "AND duration >= :minDurationMs AND (:maxDurationMs <= 0 OR duration <= :maxDurationMs)",
    )
    suspend fun countTracksInDurationRange(includeHidden: Boolean, minDurationMs: Long, maxDurationMs: Long): Int

    @Query(
        "SELECT * FROM tracks WHERE is_hidden = 0 AND library_hidden = 0 " +
            "ORDER BY title_key ASC LIMIT :limit OFFSET :offset",
    )
    suspend fun getVisibleTracksPage(limit: Int, offset: Int): List<TrackEntity>

    @Query(
        "SELECT * FROM tracks WHERE is_favorite = 1 AND is_hidden = 0 " +
            "ORDER BY title_key ASC LIMIT :limit OFFSET :offset",
    )
    suspend fun getFavoriteTracksPage(limit: Int, offset: Int): List<TrackEntity>

    @Query(
        "SELECT * FROM tracks WHERE album_id = :albumId AND is_hidden = 0 " +
            "ORDER BY disc_number, track_number LIMIT :limit OFFSET :offset",
    )
    suspend fun getTracksByAlbumIdPage(albumId: Long, limit: Int, offset: Int): List<TrackEntity>

    @Query(
        """
        SELECT t.* FROM tracks t
        JOIN track_artists ta ON ta.track_id = t.id
        WHERE ta.artist_id = :artistId AND t.is_hidden = 0
        ORDER BY t.title_key ASC
        LIMIT :limit OFFSET :offset
    """,
    )
    suspend fun getTracksByArtistIdPage(artistId: Long, limit: Int, offset: Int): List<TrackEntity>

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playlist_tracks pt ON t.id = pt.track_id
        INNER JOIN playlists p ON p.id = pt.playlist_id AND p.is_deleted = 0
        WHERE pt.playlist_id = :playlistId AND t.is_hidden = 0
        ORDER BY pt.position ASC
        LIMIT :limit OFFSET :offset
    """,
    )
    suspend fun getTracksByPlaylistIdPage(playlistId: Long, limit: Int, offset: Int): List<TrackEntity>

    @Query(
        """
        SELECT t.* FROM tracks t
        LEFT JOIN track_stats s ON s.track_id = t.id
        WHERE t.genre = :genre AND t.is_hidden = 0 AND t.library_hidden = 0
        ORDER BY COALESCE(s.play_count, 0) DESC
        LIMIT :limit
    """,
    )
    suspend fun getTracksByGenre(genre: String, limit: Int): List<TrackEntity>

    @Query(
        """
        SELECT t.* FROM tracks t
        LEFT JOIN track_stats s ON s.track_id = t.id
        WHERE t.id IN (
            SELECT ta.track_id FROM track_artists ta JOIN artists a ON a.id = ta.artist_id WHERE a.name IN (:artistNames)
        ) AND t.is_hidden = 0 AND t.library_hidden = 0
        ORDER BY COALESCE(s.play_count, 0) DESC
        LIMIT :limit
    """,
    )
    suspend fun getTracksCreditingAny(artistNames: List<String>, limit: Int): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE is_hidden = 0 AND library_hidden = 0 ORDER BY RANDOM() LIMIT :limit")
    suspend fun getRandomTracks(limit: Int): List<TrackEntity>

    @Query(
        "SELECT album_id AS albumId, COUNT(*) AS count, SUM(duration) AS totalDuration " +
            "FROM tracks WHERE album_id IS NOT NULL AND is_hidden = 0 GROUP BY album_id",
    )
    suspend fun getAlbumCountStats(): List<AlbumCountStat>

    /** A track counts for every artist its credit names. */
    @Query(
        "SELECT ta.artist_id AS artistId, COUNT(*) AS trackCount, COUNT(DISTINCT t.album) AS albumCount " +
            "FROM track_artists ta JOIN tracks t ON t.id = ta.track_id WHERE t.is_hidden = 0 GROUP BY ta.artist_id",
    )
    suspend fun getArtistCountStats(): List<ArtistCountStat>

    @Query(
        "SELECT folder_id AS folderId, COUNT(*) AS count " +
            "FROM tracks WHERE folder_id IS NOT NULL AND is_hidden = 0 GROUP BY folder_id",
    )
    suspend fun getFolderCountStats(): List<FolderCountStat>
}

data class GenreInfo(val genre: String, val trackCount: Int)

data class AlbumCountStat(val albumId: Long, val count: Int, val totalDuration: Long)

data class ArtistCountStat(val artistId: Long, val trackCount: Int, val albumCount: Int)

data class FolderCountStat(val folderId: Long, val count: Int)

data class FolderNamedAlbumTrack(val id: Long, val filePath: String, val artist: String, val albumId: Long?)

data class ScanFingerprint(
    val filePath: String,
    val dateModified: Long,
    val artworkMissing: Boolean,
    val albumId: Long?,
    val id: Long = 0,
    /** 0 for a whole file; the sheet's track number for a track cut out of a cue image. */
    val cueTrack: Int = 0,
) {
    val key: TrackKey get() = TrackKey(filePath, cueTrack)

    /** Whether [row] is still the file and version this was taken of. */
    fun isOf(row: TrackEntity): Boolean =
        row.filePath == filePath && row.cueTrack == cueTrack && row.dateModified == dateModified
}

data class TrackPath(val id: Long, val filePath: String)

data class WholeFile(val id: Long, val filePath: String, val durationMs: Long)

data class TrackPlacement(val id: Long, val albumId: Long?, val folderId: Long?)

/** The files behind a track: its audio and, for a cue track, the sheet (the audio itself for an embedded one). */
data class TrackFileSource(val id: Long, val filePath: String, val cueSheet: String?)

/** The stretch of its file a track plays: all of it, or a cue track's part. */
data class TrackSpan(
    val id: Long,
    val filePath: String,
    val cueStartUs: Long,
    val cueEndUs: Long?,
    val cueTrack: Int,
) {
    val span: DecodeSpan get() = if (cueTrack > 0) DecodeSpan(cueStartUs, cueEndUs) else DecodeSpan.WHOLE
}

/** One row as the cue check sees it: whose sheet cut it, if any, and when either file last changed. */
data class CueRowState(
    val filePath: String,
    val cueTrack: Int,
    val cueSheet: String?,
    val dateModified: Long,
    val duration: Long,
)

/** What makes a library row unique: the file, and which track of its cue sheet the row is (0 for none). */
data class TrackKey(val filePath: String, val cueTrack: Int)

private const val DURATION_BUCKETS =
    "SELECT duration / :bucketMs AS bucket, COUNT(*) AS count, SUM(duration % :bucketMs = 0) AS atStart " +
        "FROM tracks GROUP BY bucket"

/** Both null when no visible track carries a year. */
data class YearBounds(val minYear: Int?, val maxYear: Int?)

internal object TrackSearchClauses {
    /** The playlist picker's search over a list's order: title, artist or album; a null :glob keeps all. */
    const val NARROWED = "AND (:glob IS NULL OR title GLOB :glob OR artist GLOB :glob OR album GLOB :glob)"

    /**
     * The advanced search filters, shared by the rows and the count so they cannot disagree. An empty genre
     * list binds as `IN ()`, which matches nothing; `anyGenre` lets it through.
     */
    const val SEARCH_FILTERS = "AND (:anyGenre OR t.genre IN (:genres)) " +
        "AND (:yearFrom IS NULL OR t.year BETWEEN :yearFrom AND :yearTo) " +
        "AND (:minDurationMs IS NULL OR t.duration BETWEEN :minDurationMs AND :maxDurationMs)"

    /** `scope` is the column an `artist:` style prefix named; null searches them all. */
    const val GLOB_MATCH = "((:scope IS NULL AND (t.title GLOB :pattern OR t.artist GLOB :pattern " +
        "OR t.album GLOB :pattern OR t.album_artist GLOB :pattern OR t.genre GLOB :pattern " +
        "OR t.composer GLOB :pattern OR t.lyricist GLOB :pattern OR t.conductor GLOB :pattern " +
        "OR t.orchestra GLOB :pattern OR t.work GLOB :pattern OR t.file_name GLOB :pattern)) " +
        "OR (:scope = 'title' AND t.title GLOB :pattern) " +
        "OR (:scope = 'artist' AND t.artist GLOB :pattern) " +
        "OR (:scope = 'album' AND t.album GLOB :pattern) " +
        "OR (:scope = 'album_artist' AND t.album_artist GLOB :pattern) " +
        "OR (:scope = 'genre' AND t.genre GLOB :pattern) " +
        "OR (:scope = 'composer' AND t.composer GLOB :pattern) " +
        "OR (:scope = 'lyricist' AND t.lyricist GLOB :pattern) " +
        "OR (:scope = 'conductor' AND t.conductor GLOB :pattern) " +
        "OR (:scope = 'orchestra' AND t.orchestra GLOB :pattern) " +
        "OR (:scope = 'work' AND t.work GLOB :pattern))"
}

/** A row the extended-tag read has yet to reach; see [TrackDao.getExtendedTagsPending]. */
data class ExtendedTagsCandidate(
    val id: Long,
    val filePath: String,
    val dateModified: Long,
    val cueTrack: Int,
    val cueSheet: String?,
)

/** The names a track carries and the sort tags for them, which albums and artists take their sort names from. */
data class SortTagRow(
    val albumId: Long?,
    val artist: String,
    val albumArtist: String?,
    val artistSort: String?,
    val albumArtistSort: String?,
    val albumSort: String?,
)

/** One composer tag as written, with its sort tag; see [TrackDao.observeComposerRows]. */
data class ComposerRow(val composer: String, val composerSort: String?, val trackCount: Int)

/** A row of a composer's order, with what heads a run of one work's movements. */
data class ComposerOrderRow(
    val id: Long,
    val duration: Long,
    val work: String?,
    val albumId: Long?,
    val discNumber: Int?,
)

data class EntryOrderRow(val entryId: Long, val id: Long, val duration: Long)

/** A row of a list's order: its id and the first character of the key the rail files it under. */
data class OrderRow(val id: Long, val railKey: String?)

data class TimedOrderRow(val id: Long, val duration: Long)

/** A row of the grouped library: its id and what its run is told apart and named by. */
data class GroupedOrderRow(
    val id: Long,
    val artist: String,
    val artistKey: String,
    val album: String?,
    val albumId: Long?,
    val year: Int?,
    val genre: String?,
    val composer: String?,
    val composerSort: String?,
)
