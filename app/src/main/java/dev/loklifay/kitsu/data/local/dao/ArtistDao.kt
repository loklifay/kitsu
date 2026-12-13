package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import dev.loklifay.kitsu.data.local.entity.ArtistEntity
import dev.loklifay.kitsu.data.local.entity.TrackArtistEntity
import dev.loklifay.kitsu.data.local.entity.withSortKeys
import dev.loklifay.kitsu.domain.model.ArtistSortMode
import kotlinx.coroutines.flow.Flow

@Dao
interface ArtistDao {

    /**
     * IGNORE, not REPLACE: `name` is unique and REPLACE would delete the existing artist.
     * Returns -1 when the artist is already there; re-select to get its id.
     */
    suspend fun insert(artist: ArtistEntity): Long = insertRow(artist.withSortKeys())

    /** Writes the sort key as given; everything else goes through [insert]. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRow(artist: ArtistEntity): Long

    @Query("SELECT * FROM artists WHERE id = :id")
    fun getById(id: Long): Flow<ArtistEntity?>

    @Query("SELECT * FROM artists WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): ArtistEntity?

    /** GLOB, not LIKE: only GLOB can be made case-insensitive for Cyrillic. */
    @Query("SELECT * FROM artists WHERE name GLOB :pattern")
    fun search(pattern: String): Flow<List<ArtistEntity>>

    /** Leaves an unchanged row alone, so a scan that changed nothing invalidates no artist list. */
    @Query(
        "UPDATE artists SET track_count = :trackCount, album_count = :albumCount " +
            "WHERE id = :artistId AND (track_count IS NOT :trackCount OR album_count IS NOT :albumCount)",
    )
    suspend fun updateCounts(artistId: Long, trackCount: Int, albumCount: Int)

    /** Artists no track credits any more, left behind by a prune, a retag, or a split credit. */
    @Query("DELETE FROM artists WHERE NOT EXISTS (SELECT 1 FROM track_artists ta WHERE ta.artist_id = artists.id)")
    suspend fun deleteOrphans(): Int

    /** [deleteOrphans] among [artistIds] only. A running scan may hold an artist it has not linked yet. */
    @Query(
        "DELETE FROM artists WHERE id IN (:artistIds) " +
            "AND NOT EXISTS (SELECT 1 FROM track_artists ta WHERE ta.artist_id = artists.id)",
    )
    suspend fun deleteOrphansAmong(artistIds: List<Long>): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLinks(links: List<TrackArtistEntity>)

    @Query("DELETE FROM track_artists WHERE track_id IN (:trackIds)")
    suspend fun deleteLinks(trackIds: List<Long>)

    @Query("SELECT DISTINCT artist_id FROM track_artists WHERE track_id IN (:trackIds)")
    suspend fun getArtistIdsOfTracks(trackIds: List<Long>): List<Long>

    @Query(
        "SELECT a.* FROM artists a JOIN track_artists ta ON ta.artist_id = a.id " +
            "WHERE ta.track_id = :trackId ORDER BY ta.position",
    )
    suspend fun getArtistsOfTrack(trackId: Long): List<ArtistEntity>

    @Query("SELECT * FROM artists ORDER BY track_count DESC, name_key ASC LIMIT :limit")
    fun getTopByTrackCount(limit: Int): Flow<List<ArtistEntity>>

    @Query("SELECT * FROM artists ORDER BY name_key ASC")
    fun getAllSortedByName(): Flow<List<ArtistEntity>>

    @RawQuery(observedEntities = [ArtistEntity::class])
    fun observeArtists(query: SupportSQLiteQuery): Flow<List<ArtistEntity>>

    fun getAllSorted(mode: ArtistSortMode, descending: Boolean): Flow<List<ArtistEntity>> =
        observeArtists(SimpleSQLiteQuery(LibrarySortSql.artists(mode, descending)))

    @Query("SELECT * FROM artists WHERE artwork_uri IS NULL OR artwork_uri = '' ORDER BY track_count DESC")
    suspend fun getArtistsWithoutArtwork(): List<ArtistEntity>

    @Query("UPDATE artists SET artwork_uri = :artworkUri WHERE id = :artistId")
    suspend fun updateArtwork(artistId: Long, artworkUri: String)

    @Query("UPDATE artists SET artwork_uri = NULL")
    suspend fun clearAllArtwork()

    @Query("SELECT COUNT(*) FROM artists")
    fun getArtistCount(): Flow<Int>

    @Query("SELECT * FROM artists ORDER BY name_key ASC LIMIT :limit OFFSET :offset")
    suspend fun getArtistsPage(limit: Int, offset: Int): List<ArtistEntity>

    @Query("SELECT id FROM artists")
    suspend fun getAllIds(): List<Long>

    @Query("SELECT * FROM artists WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<ArtistEntity>

    @Query(
        "UPDATE artists SET name_sort = :nameSort, name_key = :nameKey WHERE id = :id AND name_sort IS NOT :nameSort",
    )
    suspend fun updateSortName(id: Long, nameSort: String?, nameKey: String)
}
