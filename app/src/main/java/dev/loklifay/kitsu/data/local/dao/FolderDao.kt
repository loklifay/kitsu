package dev.loklifay.kitsu.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import dev.loklifay.kitsu.data.local.dao.FolderTreeSql.CHILD_OF_FOLDER
import dev.loklifay.kitsu.data.local.dao.FolderTreeSql.COVERS_OF_D
import dev.loklifay.kitsu.data.local.dao.FolderTreeSql.COVER_COLUMNS
import dev.loklifay.kitsu.data.local.dao.FolderTreeSql.COVER_ORDER
import dev.loklifay.kitsu.data.local.dao.FolderTreeSql.FIRST_COVER_OF_FOLDER
import dev.loklifay.kitsu.data.local.dao.FolderTreeSql.LISTED_FLAT
import dev.loklifay.kitsu.data.local.dao.FolderTreeSql.NODE_COLUMNS
import dev.loklifay.kitsu.data.local.dao.FolderTreeSql.ROOT_C
import dev.loklifay.kitsu.data.local.dao.FolderTreeSql.SUBTREE_OF_C
import dev.loklifay.kitsu.data.local.dao.FolderTreeSql.TRACKS_OF_D
import dev.loklifay.kitsu.data.local.dao.FolderTreeSql.VISIBLE_C
import dev.loklifay.kitsu.data.local.entity.FolderEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.withSortKeys
import dev.loklifay.kitsu.domain.model.FolderSortMode
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {

    /** IGNORE, not REPLACE: a new id would orphan `tracks.folder_id`. Returns -1 when the folder exists. */
    suspend fun insert(folder: FolderEntity): Long = insertRow(folder.withSortKeys())

    /** Writes the sort key as given; everything else goes through [insert]. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRow(folder: FolderEntity): Long

    @Query("SELECT * FROM folders WHERE id = :id")
    fun getById(id: Long): Flow<FolderEntity?>

    @Query("SELECT * FROM folders WHERE path = :path LIMIT 1")
    suspend fun getByPath(path: String): FolderEntity?

    @Query("SELECT * FROM folders WHERE id = :id")
    suspend fun getByIdOnce(id: Long): FolderEntity?

    @Query("SELECT * FROM folders WHERE is_hidden = 0 AND is_excluded = 0 ORDER BY name_key ASC")
    suspend fun getVisibleList(): List<FolderEntity>

    @Query("SELECT * FROM folders")
    suspend fun getAllOnce(): List<FolderEntity>

    @Query("SELECT id FROM folders")
    suspend fun getAllIds(): List<Long>

    @Query("UPDATE folders SET is_hidden = :hidden WHERE id = :id")
    suspend fun setHidden(id: Long, hidden: Boolean)

    /**
     * Re-roots [oldPath] and every folder under it at [newPath]. `substr` rather than LIKE or GLOB:
     * a path may hold `%`, `_`, `[` or `*`, and only an exact prefix comparison ignores them.
     */
    @Query(
        "UPDATE folders SET path = :newPath || substr(path, length(:oldPath) + 1), " +
            "parent_path = CASE WHEN path = :oldPath THEN parent_path " +
            "ELSE :newPath || substr(parent_path, length(:oldPath) + 1) END " +
            "WHERE path = :oldPath OR substr(path, 1, length(:oldPath) + 1) = :oldPath || '/'",
    )
    suspend fun movePathPrefix(oldPath: String, newPath: String)

    @Query("UPDATE folders SET name = :name, name_key = :nameKey WHERE id = :id")
    suspend fun rename(id: Long, name: String, nameKey: String)

    @Query("SELECT * FROM folders WHERE path = :path OR substr(path, 1, length(:path) + 1) = :path || '/'")
    suspend fun getUnder(path: String): List<FolderEntity>

    @Query("DELETE FROM folders WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("UPDATE folders SET is_excluded = :excluded WHERE id = :id")
    suspend fun setExcluded(id: Long, excluded: Boolean)

    /** Leaves an unchanged row alone, so a scan that changed nothing invalidates no folder list. */
    @Query("UPDATE folders SET track_count = :count WHERE id = :id AND track_count IS NOT :count")
    suspend fun updateTrackCount(id: Long, count: Int)

    @Query("SELECT * FROM folders WHERE $LISTED_FLAT AND name GLOB :pattern ORDER BY name_key ASC")
    fun search(pattern: String): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE $LISTED_FLAT ORDER BY name_key ASC")
    fun getVisibleSortedByName(): Flow<List<FolderEntity>>

    @RawQuery(observedEntities = [FolderEntity::class])
    fun observeFolders(query: SupportSQLiteQuery): Flow<List<FolderEntity>>

    fun getVisibleSorted(mode: FolderSortMode, descending: Boolean): Flow<List<FolderEntity>> =
        observeFolders(SimpleSQLiteQuery(LibrarySortSql.folders(mode, descending)))

    @Query("SELECT COUNT(*) FROM folders WHERE $LISTED_FLAT")
    fun getVisibleFolderCount(): Flow<Int>

    /** The cover of each flat-listed folder's first track that has one, in the folder screen's order. */
    @Query(
        "SELECT folderId, artworkUri FROM (SELECT id AS folderId, ($FIRST_COVER_OF_FOLDER) AS artworkUri " +
            "FROM folders WHERE $LISTED_FLAT) WHERE artworkUri IS NOT NULL",
    )
    fun observeFlatCovers(): Flow<List<FolderCoverRow>>

    @Query("SELECT * FROM folders WHERE is_hidden = 1 AND is_excluded = 0 ORDER BY name_key ASC")
    fun observeHidden(): Flow<List<FolderEntity>>

    /**
     * The top of the folder tree: visible folders whose parent is not a library folder. A folder under a
     * hidden one is no root.
     */
    @Query(
        "$NODE_COLUMNS JOIN folders d ON $SUBTREE_OF_C $TRACKS_OF_D " +
            "WHERE $VISIBLE_C AND $ROOT_C GROUP BY c.id ORDER BY c.name_key ASC",
    )
    fun observeRootNodes(): Flow<List<FolderNodeRow>>

    @Query(
        "$NODE_COLUMNS JOIN folders d ON $SUBTREE_OF_C $TRACKS_OF_D " +
            "WHERE $VISIBLE_C AND $CHILD_OF_FOLDER GROUP BY c.id ORDER BY c.name_key ASC",
    )
    fun observeChildNodes(folderId: Long): Flow<List<FolderNodeRow>>

    /** One folder with the totals of its branch; also finds an empty or a hidden one, opened by id. */
    @Query(
        "$NODE_COLUMNS LEFT JOIN folders d ON $SUBTREE_OF_C LEFT $TRACKS_OF_D " +
            "WHERE c.id = :folderId GROUP BY c.id",
    )
    fun observeNode(folderId: Long): Flow<FolderNodeRow?>

    /**
     * Each root's distinct covers, first folders first. The caller keeps four per folder: a limit per
     * group needs window functions, which the SQLite of API 26 does not have.
     */
    @Query("$COVER_COLUMNS JOIN folders d ON $SUBTREE_OF_C $COVERS_OF_D WHERE $VISIBLE_C AND $ROOT_C $COVER_ORDER")
    fun observeRootCovers(): Flow<List<FolderCoverRow>>

    @Query(
        "$COVER_COLUMNS JOIN folders d ON $SUBTREE_OF_C $COVERS_OF_D " +
            "WHERE $VISIBLE_C AND $CHILD_OF_FOLDER $COVER_ORDER",
    )
    fun observeChildCovers(folderId: Long): Flow<List<FolderCoverRow>>

    @Query("$COVER_COLUMNS JOIN folders d ON $SUBTREE_OF_C $COVERS_OF_D WHERE c.id = :folderId $COVER_ORDER")
    fun observeNodeCovers(folderId: Long): Flow<List<FolderCoverRow>>

    /**
     * Every track of the branch, grouped by folder. Paths compare bytewise here, which is not the
     * tree's order for Cyrillic or accented names, so the caller re-sorts the folders by sort key.
     */
    @Query(
        "SELECT t.* FROM folders c JOIN folders d ON $SUBTREE_OF_C $TRACKS_OF_D " +
            "WHERE c.id = :folderId ORDER BY d.path, t.file_name_key",
    )
    suspend fun getTracksUnder(folderId: Long): List<TrackEntity>

    @Query(
        "SELECT t.id AS id, t.file_path AS filePath FROM folders c JOIN folders d ON $SUBTREE_OF_C $TRACKS_OF_D " +
            "WHERE c.id = :folderId ORDER BY d.path, t.file_name_key",
    )
    suspend fun getTrackPathsUnder(folderId: Long): List<TrackPathRow>
}

data class TrackPathRow(val id: Long, val filePath: String)

/** A folder with the tracks of its whole branch: its own and every visible subfolder's. */
data class FolderNodeRow(
    @Embedded val folder: FolderEntity,
    @ColumnInfo(name = "subtree_track_count") val subtreeTrackCount: Int,
    @ColumnInfo(name = "subtree_duration") val subtreeDuration: Long,
)

data class FolderCoverRow(val folderId: Long, val artworkUri: String)

internal object FolderTreeSql {
    // Branch of `c` as a range on the unique index: `c.path || '/'` <= path < `c.path || '0'`, since '0' follows '/'.
    // LIKE and GLOB would read `%`, `_`, `[` or `*` in a folder name as wildcards.
    const val SUBTREE_OF_C = "d.is_excluded = 0 " +
        "AND (d.id = c.id OR (d.path >= c.path || '/' AND d.path < c.path || '0')) " +
        "AND NOT EXISTS (SELECT 1 FROM folders h WHERE h.is_hidden = 1 " +
        "AND h.path >= c.path || '/' AND h.path < c.path || '0' " +
        "AND (d.path = h.path OR (d.path >= h.path || '/' AND d.path < h.path || '0')))"
    const val TRACKS_OF_D = "JOIN tracks t ON t.folder_id = d.id AND t.is_hidden = 0"
    const val COVERS_OF_D = "$TRACKS_OF_D AND t.artwork_uri IS NOT NULL AND t.artwork_uri <> ''"
    const val NODE_COLUMNS = "SELECT c.*, COUNT(t.id) AS subtree_track_count, " +
        "COALESCE(SUM(t.duration), 0) AS subtree_duration FROM folders c"
    const val COVER_COLUMNS = "SELECT c.id AS folderId, t.artwork_uri AS artworkUri FROM folders c"
    const val COVER_ORDER = "GROUP BY c.id, t.artwork_uri ORDER BY c.id, MIN(d.path), MIN(t.file_name_key)"
    const val VISIBLE_C = "c.is_hidden = 0 AND c.is_excluded = 0"
    const val ROOT_C = "NOT EXISTS (SELECT 1 FROM folders p WHERE p.path = c.parent_path AND p.is_excluded = 0)"
    const val CHILD_OF_FOLDER = "c.parent_path = (SELECT path FROM folders WHERE id = :folderId)"

    // The flat folder lists hold the folders with visible tracks of their own, which leaves out the steps
    // of the tree and a folder whose every track is hidden: `track_count` skips hidden tracks.
    const val LISTED_FLAT = "is_hidden = 0 AND is_excluded = 0 AND track_count > 0"
    const val FIRST_COVER_OF_FOLDER = "SELECT t.artwork_uri FROM tracks t WHERE t.folder_id = folders.id " +
        "AND t.is_hidden = 0 AND t.artwork_uri IS NOT NULL AND t.artwork_uri <> '' ORDER BY t.file_name_key LIMIT 1"
}
