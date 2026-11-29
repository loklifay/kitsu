package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.AlbumEntity
import dev.loklifay.kitsu.data.local.entity.FolderEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.AlbumSortMode
import dev.loklifay.kitsu.domain.model.FolderSortMode
import dev.loklifay.kitsu.domain.model.TrackSortMode
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The direction turns only the mode's own key: ties keep A to Z, a track without a year stays last. */
@RunWith(RobolectricTestRunner::class)
class LibrarySortSqlTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-library-sort", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `titles read Z to A when descending`() = runTest {
        database.trackDao().insertAll(listOf(track(1, "бета"), track(2, "Альфа"), track(3, "гамма")))

        assertEquals(listOf("Альфа", "бета", "гамма"), titles(TrackSortMode.TITLE, descending = false))
        assertEquals(listOf("гамма", "бета", "Альфа"), titles(TrackSortMode.TITLE, descending = true))
    }

    @Test
    fun `a missing year sorts last in both directions, ties by title`() = runTest {
        database.trackDao().insertAll(
            listOf(
                track(1, "b", year = 1999),
                track(2, "none"),
                track(3, "a", year = 1999),
                track(4, "new", year = 2020),
            ),
        )

        assertEquals(listOf("new", "a", "b", "none"), titles(TrackSortMode.YEAR, descending = true))
        assertEquals(listOf("a", "b", "new", "none"), titles(TrackSortMode.YEAR, descending = false))
    }

    @Test
    fun `play counts sort either way, unplayed tracks counting zero`() = runTest {
        database.trackDao().insertAll(listOf(track(1, "twice"), track(2, "never"), track(3, "once")))
        repeat(2) { database.trackStatsDao().incrementPlayCount(1) }
        database.trackStatsDao().incrementPlayCount(3)

        assertEquals(listOf("twice", "once", "never"), titles(TrackSortMode.PLAY_COUNT, descending = true))
        assertEquals(listOf("never", "once", "twice"), titles(TrackSortMode.PLAY_COUNT, descending = false))
    }

    @Test
    fun `equal keys keep one order, so a page cut from the snapshot finds the same rows`() = runTest {
        database.trackDao().insertAll(listOf(track(3, "same"), track(1, "same"), track(2, "same")))

        assertEquals(listOf(1L, 2L, 3L), ids(TrackSortMode.TITLE, descending = false))
        assertEquals(listOf(3L, 2L, 1L), ids(TrackSortMode.TITLE, descending = true))
    }

    @Test
    fun `the search row folds case, Ё and accents, and keeps the sort order`() = runTest {
        database.trackDao().insertAll(
            listOf(track(1, "Ёлка"), track(2, "Élan"), track(3, "Зима"), track(4, "ЕЛКА в лесу")),
        )

        assertEquals(listOf(1L, 4L), ids(TrackSortMode.TITLE, descending = false, filter = "елк"))
        assertEquals(listOf(2L), ids(TrackSortMode.TITLE, descending = false, filter = "elan"))
    }

    @Test
    fun `the rail reads the key the sort orders by`() = runTest {
        database.trackDao().insertAll(listOf(track(1, "Zebra", artist = "Élan"), track(2, "Apple", artist = "Ёж")))

        val byArtist = database.trackDao()
            .observeOrder(LibrarySortSql.trackOrder(TrackSortMode.ARTIST, descending = false, filter = ""))
            .first()
        val byDate = database.trackDao()
            .observeOrder(LibrarySortSql.trackOrder(TrackSortMode.DATE_ADDED, descending = false, filter = ""))
            .first()

        assertEquals(listOf("e", "е"), byArtist.map { it.railKey })
        assertEquals(listOf(null, null), byDate.map { it.railKey })
    }

    @Test
    fun `albums and folders take the direction too`() = runTest {
        listOf("Б" to 3, "А" to 5).forEach { (name, count) ->
            database.albumDao().insert(AlbumEntity(name = name, trackCount = count))
        }
        listOf("/m/x" to 1, "/m/y" to 4).forEach { (path, count) ->
            val name = path.substringAfterLast('/')
            database.folderDao().insert(FolderEntity(path = path, name = name, trackCount = count))
        }

        assertEquals(
            listOf("Б", "А"),
            database.albumDao().getAllSorted(AlbumSortMode.NAME, descending = true).first().map { it.name },
        )
        assertEquals(
            listOf("Б", "А"),
            database.albumDao().getAllSorted(AlbumSortMode.TRACK_COUNT, descending = false).first().map { it.name },
        )
        val folders = database.folderDao().getVisibleSorted(FolderSortMode.TRACK_COUNT, descending = false)
        assertEquals(listOf("x", "y"), folders.first().map { it.name })
    }

    private suspend fun ids(mode: TrackSortMode, descending: Boolean, filter: String = ""): List<Long> {
        val query = LibrarySortSql.trackOrder(mode, descending, filter)
        val rows = if (mode == TrackSortMode.PLAY_COUNT) {
            database.trackDao().observeOrderWithStats(query)
        } else {
            database.trackDao().observeOrder(query)
        }
        return rows.first().map { it.id }
    }

    private suspend fun titles(mode: TrackSortMode, descending: Boolean): List<String> {
        val titles = database.trackDao().getTracksByIds(listOf(1L, 2L, 3L, 4L)).associate { it.id to it.title }
        return ids(mode, descending).map { titles.getValue(it) }
    }

    private fun track(id: Long, title: String, year: Int? = null, artist: String = "Artist") = TrackEntity(
        id = id,
        title = title,
        artist = artist,
        year = year,
        duration = 1000,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1024,
    )
}
