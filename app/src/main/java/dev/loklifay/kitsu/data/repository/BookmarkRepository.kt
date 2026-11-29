package dev.loklifay.kitsu.data.repository

import dev.loklifay.kitsu.data.local.dao.BookmarkDao
import dev.loklifay.kitsu.data.local.entity.AudioBookmarkEntity
import javax.inject.Inject
import javax.inject.Singleton

/** The deletion half of the audio bookmarks; the player's sheet reads and writes the rest through [BookmarkDao]. */
@Singleton
class BookmarkRepository @Inject constructor(private val bookmarkDao: BookmarkDao) {

    /** Hides the bookmark for [restore]; null when there is no such bookmark. */
    suspend fun softDelete(bookmarkId: Long): AudioBookmarkEntity? {
        val bookmark = bookmarkDao.getById(bookmarkId) ?: return null
        bookmarkDao.setDeleted(bookmarkId, true)
        return bookmark
    }

    suspend fun restore(bookmarkId: Long) = bookmarkDao.setDeleted(bookmarkId, false)

    /** False when the bookmark was restored or is gone already. */
    suspend fun purge(bookmarkId: Long): Boolean = bookmarkDao.purge(bookmarkId) > 0

    suspend fun purgeDeleted(keep: Set<Long> = emptySet()): List<Long> =
        bookmarkDao.getDeletedIds().filter { it !in keep && purge(it) }
}
