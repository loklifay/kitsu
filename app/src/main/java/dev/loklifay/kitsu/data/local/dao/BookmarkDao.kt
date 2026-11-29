package dev.loklifay.kitsu.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import dev.loklifay.kitsu.data.local.entity.AudioBookmarkEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: AudioBookmarkEntity): Long

    @Query("SELECT EXISTS(SELECT 1 FROM tracks WHERE id = :trackId)")
    suspend fun trackExists(trackId: Long): Boolean

    /** Null when the track is no longer in the library (the foreign key would throw). */
    @Transaction
    suspend fun insertForTrack(bookmark: AudioBookmarkEntity): Long? =
        if (trackExists(bookmark.trackId)) insert(bookmark) else null

    @Update
    suspend fun update(bookmark: AudioBookmarkEntity)

    /** Immediate, for a bookmark a trim cut away; the user's own deletes go through [setDeleted]. */
    @Delete
    suspend fun delete(bookmark: AudioBookmarkEntity)

    @Query("UPDATE audio_bookmarks SET is_deleted = :deleted WHERE id = :bookmarkId")
    suspend fun setDeleted(bookmarkId: Long, deleted: Boolean)

    @Query("DELETE FROM audio_bookmarks WHERE id = :bookmarkId AND is_deleted = 1")
    suspend fun purge(bookmarkId: Long): Int

    @Query("SELECT id FROM audio_bookmarks WHERE is_deleted = 1")
    suspend fun getDeletedIds(): List<Long>

    @Query("SELECT * FROM audio_bookmarks WHERE id = :bookmarkId AND is_deleted = 0")
    suspend fun getById(bookmarkId: Long): AudioBookmarkEntity?

    @Query("SELECT * FROM audio_bookmarks WHERE track_id = :trackId AND is_deleted = 0 ORDER BY position_ms ASC")
    fun getBookmarksForTrack(trackId: Long): Flow<List<AudioBookmarkEntity>>

    /** Deleted ones included, so a trim shifts them too and an undo restores the shifted place. */
    @Query("SELECT * FROM audio_bookmarks WHERE track_id = :trackId")
    suspend fun getForTrack(trackId: Long): List<AudioBookmarkEntity>

    /** For a backup, and for the restore that must not duplicate what is already there. */
    @Query("SELECT * FROM audio_bookmarks WHERE is_deleted = 0 ORDER BY track_id, position_ms")
    suspend fun getAll(): List<AudioBookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(bookmarks: List<AudioBookmarkEntity>)
}
