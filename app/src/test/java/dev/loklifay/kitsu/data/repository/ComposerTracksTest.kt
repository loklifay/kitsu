package dev.loklifay.kitsu.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A composer's screen lists the tracks naming them among their composers, in any spelling one sort tag
 * ties together: the tags are split in Kotlin, so "Bach; Gounod" is on Bach's screen and "Bachman" is not.
 */
@RunWith(RobolectricTestRunner::class)
class ComposerTracksTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var repository: TrackRepositoryImpl
    private lateinit var composerIndexes: ComposerIndexes
    private val scope = CoroutineScope(SupervisorJob())

    @Volatile
    private var mostBound = 0

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-composers", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath)
            .setQueryCallback({ _, arguments -> mostBound = maxOf(mostBound, arguments.size) }, Runnable::run)
            .build()
        composerIndexes = ComposerIndexes(database.trackDao(), scope, Dispatchers.Default)
        repository = TrackRepositoryImpl(
            database.trackDao(),
            graphWriter = mockk(relaxed = true),
            trackStatsDao = database.trackStatsDao(),
            composerIndexes = composerIndexes,
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a track counts for every composer its tag names, and only for whole names`() = runTest {
        givenTrack(1, "Bach")
        givenTrack(2, "Bach; Gounod")
        givenTrack(3, "Bachman")
        givenTrack(4, "Gounod", hidden = true)

        assertEquals(listOf(1L, 2L), repository.getTracksByComposer("Bach").first().map { it.id })
        assertEquals(listOf(2L), repository.getTracksByComposer("Gounod").first().map { it.id })
    }

    @Test
    fun `a composer's screen gathers every spelling its sort tag ties together`() = runTest {
        givenTrack(1, "Bach", sort = "Bach, Johann Sebastian")
        givenTrack(2, "J. S. Bach", sort = "Bach, Johann Sebastian")
        givenTrack(3, "J. S. Bach; Gounod")

        assertEquals(listOf(1L, 2L, 3L), repository.getTracksByComposer("Bach").first().map { it.id })
    }

    /** The menu and search play a composer by ids; they must be the screen's tracks in its order. */
    @Test
    fun `a composer's ids are the tracks of their screen, without the rows`() = runTest {
        givenTrack(1, "J. S. Bach", sort = "Bach, Johann Sebastian")
        givenTrack(2, "Bach; Gounod")
        givenTrack(3, "Bach", sort = "Bach, Johann Sebastian")
        givenTrack(4, "Bachman")
        givenTrack(5, "Bach", hidden = true)
        val orders = TrackOrderRepositoryImpl(database.trackDao(), repository, composerIndexes)

        val ids = orders.observeComposer("Bach").first().ids.toList()

        assertEquals(repository.getTracksByComposer("Bach").first().map { it.id }, ids)
        assertEquals(setOf(1L, 2L, 3L), ids.toSet())
        assertEquals(0, orders.observeComposer("Nobody").first().size)
    }

    /** The screen is paged, so the works heading their movements come with the order, not from rows. */
    @Test
    fun `a composer's order names each work over its first movement`() = runTest {
        givenTrack(1, "Bach", work = "Mass in B minor")
        givenTrack(2, "Bach", work = "Mass in B minor")
        givenTrack(3, "Bach")
        givenTrack(4, "Bach", work = "Magnificat")
        val orders = TrackOrderRepositoryImpl(database.trackDao(), repository, composerIndexes)

        val order = orders.observeComposer("Bach").first()

        assertEquals(listOf(1L, 2L, 3L, 4L), order.ids.toList())
        assertEquals(mapOf(0 to "Mass in B minor", 3 to "Magnificat"), order.headings)
    }

    /** SQLite before 3.32 allows 999 variables per statement; the engine here allows more. */
    @Test
    fun `any number of distinct tags keeps one order and its work headings`() = runTest {
        val orders = TrackOrderRepositoryImpl(database.trackDao(), repository, composerIndexes)
        var inserted = 0
        for (count in listOf(899, 900, 901, 1905)) {
            database.trackDao().insertAll((inserted until count).map { position -> movement(position) })
            inserted = count
            val expected = (0 until count).map(::idAt)

            val order = orders.observeComposer("Bach").first { it.size == count }

            assertEquals(expected, order.ids.toList())
            assertEquals((0 until count step MOVEMENTS).associateWith { "Work ${it / MOVEMENTS}" }, order.headings)
            assertEquals(expected, repository.getTracksByComposer("Bach").first().map { it.id })
        }
        assertTrue("$mostBound variables bound", mostBound <= OLD_SQLITE_VARIABLES)
    }

    @Test
    fun `a quote or a NUL in a tag is matched as written`() = runTest {
        givenTrack(1, "Bach; O'Neill")
        givenTrack(2, "Bach; Gou\u0000nod's")

        assertEquals(listOf(1L, 2L), repository.getTracksByComposer("Bach").first().map { it.id })
    }

    /** Ids run against the playing order, so they cannot stand in for it. */
    private fun idAt(position: Int): Long = 10_000L - position

    private fun movement(position: Int) = TrackEntity(
        id = idAt(position),
        title = "Movement",
        artist = "Various",
        album = "Complete works",
        composer = "Bach; Arranger ${idAt(position)}",
        work = "Work ${position / MOVEMENTS}",
        trackNumber = position + 1,
        duration = 200_000,
        filePath = "/music/movement $position.flac",
        fileName = "movement $position.flac",
        fileSize = 1,
    )

    private suspend fun givenTrack(
        id: Long,
        composer: String,
        hidden: Boolean = false,
        sort: String? = null,
        work: String? = null,
    ) {
        database.trackDao().insert(
            TrackEntity(
                id = id,
                title = "Track $id",
                artist = "Various",
                composer = composer,
                composerSort = sort,
                work = work,
                isHidden = hidden,
                duration = 200_000,
                filePath = "/music/$id.flac",
                fileName = "$id.flac",
                fileSize = 1,
            ),
        )
    }

    private companion object {
        const val MOVEMENTS = 7
        const val OLD_SQLITE_VARIABLES = 999
    }
}
