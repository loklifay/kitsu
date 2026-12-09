package dev.loklifay.kitsu.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.SelectionSummary
import io.mockk.mockk
import java.io.File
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
 * A selection can be the whole library, so the bar counts and favours it in SQL by id, a chunk per statement.
 */
@RunWith(RobolectricTestRunner::class)
class SelectionQueriesTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var repository: TrackRepositoryImpl

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-selection", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        repository = TrackRepositoryImpl(
            database.trackDao(),
            graphWriter = mockk(relaxed = true),
            trackStatsDao = database.trackStatsDao(),
            composerIndexes = mockk(),
        )
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `the summary counts favourites and cue tracks, and skips ids no longer in the library`() = runTest {
        database.trackDao().insertAll(
            listOf(
                track(1, favorite = true),
                track(2),
                track(3, cueTrack = 1, cueSheet = "/music/image.cue"),
                // A cue_track number without a sheet is a plain file, as the domain model reads it.
                track(4, cueTrack = 2),
            ),
        )

        val summary = repository.summarize(listOf(1L, 2L, 3L, 4L, MISSING))

        assertEquals(SelectionSummary(count = 4, favorites = 1, cueTracks = 1), summary)
        assertFalse(summary.allFavorite)
        assertFalse(summary.filesOnly)
        assertTrue(repository.summarize(listOf(1L)).allFavorite)
        assertTrue(repository.summarize(listOf(1L, 2L, 4L)).filesOnly)
        assertFalse(repository.summarize(emptyList()).allFavorite)
    }

    @Test
    fun `a selection larger than one statement is counted and favoured whole`() = runTest {
        val ids = (1L..SQL_BIND_CHUNK * 2L + 5)
        database.trackDao().insertAll(ids.map { track(it, favorite = it % 2 == 0L) })

        assertEquals(SQL_BIND_CHUNK + 2, repository.summarize(ids.toList()).favorites)

        val changed = repository.setFavorites(ids.toList(), isFavorite = true)

        assertEquals(ids.filter { it % 2 != 0L }, changed.sorted())
        assertTrue(repository.summarize(ids.toList()).allFavorite)
    }

    /** An undo hands back only what the tap changed, so the favourites from before stay favourites. */
    @Test
    fun `setting favourites reports only the tracks it changed`() = runTest {
        database.trackDao().insertAll(listOf(track(1, favorite = true), track(2)))

        val changed = repository.setFavorites(listOf(1L, 2L, MISSING), isFavorite = true)
        repository.setFavorites(changed, isFavorite = false)

        assertEquals(listOf(2L), changed)
        assertEquals(SelectionSummary(count = 2, favorites = 1), repository.summarize(listOf(1L, 2L)))
    }

    private fun track(id: Long, favorite: Boolean = false, cueTrack: Int = 0, cueSheet: String? = null) = TrackEntity(
        id = id,
        title = "Track $id",
        artist = "Kavinsky",
        duration = 180_000,
        filePath = "/music/$id.flac",
        fileName = "$id.flac",
        fileSize = 1024,
        isFavorite = favorite,
        cueTrack = cueTrack,
        cueSheet = cueSheet,
    )

    private companion object {
        const val MISSING = 999_999L
    }
}
