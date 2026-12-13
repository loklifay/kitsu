package dev.loklifay.kitsu.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.AudioBookmarkEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A deleted bookmark waits for its undo in the table: the player's sheet and a backup must not see
 * it, a trim must still move it, and only the purge removes it.
 */
@RunWith(RobolectricTestRunner::class)
class BookmarkRepositoryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var repository: BookmarkRepository
    private val dao get() = database.bookmarkDao()

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-bookmarks", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        repository = BookmarkRepository(dao)
        database.trackDao().insert(
            TrackEntity(
                id = 1,
                title = "Nightcall",
                artist = "Kavinsky",
                duration = 258_000,
                filePath = "/music/nightcall.mp3",
                fileName = "nightcall.mp3",
                fileSize = 1024,
            ),
        )
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a deleted bookmark is hidden from the sheet and the backup, but a trim still sees it`() = runTest {
        val kept = dao.insert(AudioBookmarkEntity(trackId = 1, positionMs = 1_000, label = "Intro"))
        val deleted = dao.insert(AudioBookmarkEntity(trackId = 1, positionMs = 60_000, label = "Drop"))

        assertEquals("Drop", repository.softDelete(deleted)?.label)

        assertEquals(listOf(kept), dao.getBookmarksForTrack(1).first().map { it.id })
        assertEquals(listOf(kept), dao.getAll().map { it.id })
        assertEquals(setOf(kept, deleted), dao.getForTrack(1).map { it.id }.toSet())
    }

    @Test
    fun `undo brings the bookmark back and a later purge leaves it`() = runTest {
        val id = dao.insert(AudioBookmarkEntity(trackId = 1, positionMs = 1_000))
        repository.softDelete(id)

        repository.restore(id)

        assertFalse(repository.purge(id))
        assertEquals(listOf(id), dao.getBookmarksForTrack(1).first().map { it.id })
    }

    @Test
    fun `an edit saves everything while the bookmark is where the editor found it`() = runTest {
        val opened = stored(AudioBookmarkEntity(trackId = 1, positionMs = 60_000, endPositionMs = 75_000))
        val edited = opened.copy(label = "Drop", color = 7, positionMs = 65_000, endPositionMs = null)

        assertTrue(dao.saveEdit(opened, edited))

        assertEquals(edited, dao.getById(opened.id))
    }

    @Test
    fun `an edit of a bookmark a trim has moved since keeps the new time`() = runTest {
        val opened = stored(AudioBookmarkEntity(trackId = 1, positionMs = 60_000, endPositionMs = 75_000))
        val moved = opened.copy(positionMs = 50_000, endPositionMs = 65_000)
        dao.update(moved)

        assertTrue(dao.saveEdit(opened, opened.copy(label = "Drop")))
        assertEquals(moved.copy(label = "Drop"), dao.getById(opened.id))

        assertFalse(dao.saveEdit(opened, opened.copy(label = "Intro", color = 7, positionMs = 61_000)))
        assertEquals(moved.copy(label = "Intro", color = 7), dao.getById(opened.id))
    }

    @Test
    fun `an edit does not bring back a deleted bookmark`() = runTest {
        val hidden = stored(AudioBookmarkEntity(trackId = 1, positionMs = 1_000))
        repository.softDelete(hidden.id)
        val gone = stored(AudioBookmarkEntity(trackId = 1, positionMs = 2_000))
        dao.delete(gone)

        assertTrue(dao.saveEdit(hidden, hidden.copy(label = "Intro", positionMs = 5_000)))
        assertTrue(dao.saveEdit(gone, gone.copy(label = "Drop", positionMs = 6_000)))

        assertEquals(emptyList<AudioBookmarkEntity>(), dao.getAll())
        assertEquals(listOf(hidden.copy(isDeleted = true)), dao.getForTrack(1))
    }

    private suspend fun stored(bookmark: AudioBookmarkEntity) = bookmark.copy(id = dao.insert(bookmark))

    @Test
    fun `a bookmark for a track outside the library is not stored instead of breaking the foreign key`() = runTest {
        assertEquals(null, dao.insertForTrack(AudioBookmarkEntity(trackId = -1, positionMs = 1_000)))

        val id = dao.insertForTrack(AudioBookmarkEntity(trackId = 1, positionMs = 1_000))

        assertEquals(listOf(id), dao.getAll().map { it.id })
    }

    @Test
    fun `a purge removes the row`() = runTest {
        val id = dao.insert(AudioBookmarkEntity(trackId = 1, positionMs = 1_000))
        repository.softDelete(id)

        assertTrue(repository.purge(id))

        assertTrue(dao.getForTrack(1).isEmpty())
    }
}
