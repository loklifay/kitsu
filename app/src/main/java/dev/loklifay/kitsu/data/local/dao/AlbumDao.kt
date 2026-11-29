package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import dev.loklifay.kitsu.data.local.entity.AlbumEntity
import dev.loklifay.kitsu.data.local.entity.withSortKeys
import dev.loklifay.kitsu.domain.model.AlbumSortMode
import kotlinx.coroutines.flow.Flow

@Dao
interface AlbumDao {

    /** IGNORE, not REPLACE: the implied delete fires `ON DELETE SET NULL` on the tracks. Returns -1 if present. */
    suspend fun insert(album: AlbumEntity): Long = insertRow(album.withSortKeys())

    /** Writes the sort keys as given; everything else goes through [insert]. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRow(album: AlbumEntity): Long

    @Query("SELECT * FROM albums WHERE id = :id")
    fun getById(id: Long): Flow<AlbumEntity?>

    /** The album a track belongs to when every folder is its own album. `IS`, not `=`: `artist` is nullable. */
    @Query(
        "SELECT * FROM albums WHERE name = :name AND artist IS :artist AND folder_path = :folderPath LIMIT 1",
    )
    suspend fun getByIdentity(name: String, artist: String?, folderPath: String): AlbumEntity?

    /**
     * The album a track belongs to when folders are ignored. Ordered by id so a library scanned with
     * per-folder albums collapses onto the oldest row.
     */
    @Query("SELECT * FROM albums WHERE name = :name AND artist IS :artist ORDER BY id LIMIT 1")
    suspend fun getByNameAndArtist(name: String, artist: String?): AlbumEntity?

    /** Per-folder album identities follow a renamed folder; see [FolderDao.movePathPrefix]. */
    @Query(
        "UPDATE albums SET folder_path = :newPath || substr(folder_path, length(:oldPath) + 1) " +
            "WHERE folder_path = :oldPath OR substr(folder_path, 1, length(:oldPath) + 1) = :oldPath || '/'",
    )
    suspend fun movePathPrefix(oldPath: String, newPath: String)

    @Query("DELETE FROM albums WHERE NOT EXISTS (SELECT 1 FROM tracks WHERE tracks.album_id = albums.id)")
    suspend fun deleteOrphans(): Int

    /** GLOB, not LIKE: only GLOB can be made case-insensitive for Cyrillic. */
    @Query("SELECT * FROM albums WHERE name GLOB :pattern OR artist GLOB :pattern")
    fun search(pattern: String): Flow<List<AlbumEntity>>

    /** Leaves an unchanged row alone, so a scan that changed nothing invalidates no album list. */
    @Query(
        "UPDATE albums SET track_count = :count, total_duration = :totalDuration " +
            "WHERE id = :albumId AND (track_count IS NOT :count OR total_duration IS NOT :totalDuration)",
    )
    suspend fun updateTrackCount(albumId: Long, count: Int, totalDuration: Long)

    /** Fills a missing year with the lowest year among the album's tracks. */
    @Query(
        "UPDATE albums SET year = (SELECT MIN(year) FROM tracks WHERE tracks.album_id = albums.id) " +
            "WHERE year IS NULL AND id IN (:albumIds) " +
            "AND EXISTS (SELECT 1 FROM tracks WHERE tracks.album_id = albums.id AND tracks.year IS NOT NULL)",
    )
    suspend fun fillMissingYears(albumIds: List<Long>)

    @Query(
        "UPDATE albums SET artwork_uri = :artworkUri WHERE id = :albumId AND (artwork_uri IS NULL OR artwork_uri = '')",
    )
    suspend fun updateArtworkIfMissing(albumId: Long, artworkUri: String)

    @Query("SELECT * FROM albums WHERE track_count > 1 ORDER BY name_key ASC")
    fun getAllSortedByName(): Flow<List<AlbumEntity>>

    @RawQuery(observedEntities = [AlbumEntity::class])
    fun observeAlbums(query: SupportSQLiteQuery): Flow<List<AlbumEntity>>

    fun getAllSorted(mode: AlbumSortMode, descending: Boolean): Flow<List<AlbumEntity>> =
        observeAlbums(SimpleSQLiteQuery(LibrarySortSql.albums(mode, descending)))

    /** Every album the artist is credited on, on one track of it or all: a feature counts too. */
    @Query(
        """
        SELECT * FROM albums WHERE id IN (
            SELECT t.album_id FROM tracks t JOIN track_artists ta ON ta.track_id = t.id
            WHERE ta.artist_id = :artistId AND t.is_hidden = 0
        )
        ORDER BY year DESC, name_key ASC
    """,
    )
    fun getByArtistId(artistId: Long): Flow<List<AlbumEntity>>

    @Query("SELECT COUNT(*) FROM albums WHERE track_count > 1")
    fun getAlbumCount(): Flow<Int>

    @Query("SELECT * FROM albums ORDER BY name_key ASC LIMIT :limit OFFSET :offset")
    suspend fun getAlbumsPage(limit: Int, offset: Int): List<AlbumEntity>

    @Query("SELECT id FROM albums")
    suspend fun getAllIds(): List<Long>

    @Query("SELECT * FROM albums WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<AlbumEntity>

    /** Only a row whose sort names actually change is written, so a pass that changes nothing notifies no list. */
    @Query(
        "UPDATE albums SET name_sort = :nameSort, name_key = :nameKey, artist_sort = :artistSort, " +
            "artist_key = :artistKey WHERE id = :id AND (name_sort IS NOT :nameSort OR artist_sort IS NOT :artistSort)",
    )
    suspend fun updateSortNames(id: Long, nameSort: String?, nameKey: String, artistSort: String?, artistKey: String?)

    @Query("SELECT * FROM albums WHERE artwork_uri IS NULL OR artwork_uri = '' ORDER BY track_count DESC")
    suspend fun getAlbumsWithoutArtwork(): List<AlbumEntity>

    @Query("UPDATE albums SET artwork_uri = :artworkUri WHERE id = :albumId")
    suspend fun updateArtwork(albumId: Long, artworkUri: String)

    @Query("UPDATE albums SET artwork_uri = NULL")
    suspend fun clearAllArtwork()

    @Query(
        "UPDATE albums SET artwork_uri = :newPrefix || substr(artwork_uri, length(:oldPrefix) + 1) " +
            "WHERE substr(artwork_uri, 1, length(:oldPrefix)) = :oldPrefix",
    )
    suspend fun rebaseArtworkUris(oldPrefix: String, newPrefix: String)

    @Query("UPDATE albums SET artwork_uri = NULL WHERE artwork_uri = :artworkUri")
    suspend fun clearArtworkUri(artworkUri: String)
}
