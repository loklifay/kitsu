package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.dao.QueueRow
import dev.loklifay.kitsu.data.local.dao.SourceWindow
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.toDomain
import dev.loklifay.kitsu.data.playlist.TrackMatcher
import dev.loklifay.kitsu.data.repository.QueueRepository
import dev.loklifay.kitsu.data.repository.QueueSourceRepository
import dev.loklifay.kitsu.domain.model.QueueSequence
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class QueueAnchorTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private val preferences = mockk<UserPreferencesRepository>(relaxed = true)

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-queue-anchor", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        database.trackDao().insertAll(listOf(entity(NIGHTCALL), entity(ODD_LOOK)))
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a long queue whose loaded tracks are all missing goes on with the nearest one there is`() = runTest {
        for (seed in listOf(null, SEED)) {
            val steps = QueueSequence(LongArray(6), seed)
            // Loaded: the walk's steps 1 and 2, on step 1. Available: steps 0, 4 and 5.
            val local = longArrayOf(NIGHTCALL, 0, 0, 0, ODD_LOOK, ODD_LOOK)
            val list = listOf(1, 2).map { QueuePlaceExport(0, steps.positionAt(it)) }
            val queue = QueueExport(
                name = "Car $seed",
                tracks = listOf(2, 2),
                positionMs = 5_000,
                places = list,
                sourceLists = listOf(sourceList(steps, local, remaining = 3, earlier = 1)),
            )

            val (rows, window, state) = restoreQueue(queue)

            assertEquals(listOf(ODD_LOOK to steps.positionAt(4)), rows.map { it.trackId to it.sourcePosition })
            assertEquals(SourceWindow(remaining = 1, earlier = 4), window.single())
            assertEquals(0 to 0L, state)
        }
    }

    @Test
    fun `a long queue with nothing left after its loaded tracks goes back to one before them`() = runTest {
        val steps = QueueSequence(LongArray(4), null)
        val queue = QueueExport(
            name = "Car",
            tracks = listOf(2),
            places = listOf(QueuePlaceExport(0, 2)),
            sourceLists = listOf(sourceList(steps, longArrayOf(NIGHTCALL, ODD_LOOK, 0, 0), remaining = 1, earlier = 2)),
        )

        val (rows, window) = restoreQueue(queue)

        assertEquals(listOf(ODD_LOOK to 1), rows.map { it.trackId to it.sourcePosition })
        assertEquals(SourceWindow(remaining = 2, earlier = 1), window.single())
    }

    @Test
    fun `an endless walk that lost its loaded tracks goes on past the end of its list`() = runTest {
        val steps = QueueSequence(LongArray(3), null)
        val queue = QueueExport(
            name = "Car",
            tracks = listOf(2),
            places = listOf(QueuePlaceExport(0, 2)),
            sourceLists = listOf(sourceList(steps, longArrayOf(0, ODD_LOOK, 0), remaining = -1, earlier = -1)),
        )

        val (rows, window) = restoreQueue(queue)

        assertEquals(listOf(ODD_LOOK to 1), rows.map { it.trackId to it.sourcePosition })
        assertEquals(SourceWindow(remaining = -1, earlier = -1), window.single())
    }

    @Test
    fun `one of several lists that lost its rows gets one in its place, and a list with none in the file does not`() =
        runTest {
            val steps = QueueSequence(LongArray(2), null)
            val available = sourceList(steps, longArrayOf(0, ODD_LOOK), remaining = 1, earlier = 0)
            val queue = QueueExport(
                name = "Car",
                tracks = listOf(0, 2, 0),
                positionMs = 5_000,
                places = listOf(null, QueuePlaceExport(0, 0), null),
                sourceLists = listOf(available, available.copy(seed = SEED)),
            )

            val (rows, windows, state) = restoreQueue(queue)

            assertEquals(listOf(NIGHTCALL, ODD_LOOK, NIGHTCALL), rows.map { it.trackId })
            assertEquals(listOf(null, 1, null), rows.map { it.sourcePosition })
            assertEquals(setOf(SourceWindow(0, 1), SourceWindow(1, 0)), windows.toSet())
            assertEquals(0 to 5_000L, state)
        }

    @Test
    fun `a queue that went on past its lost tracks is not restored twice`() = runTest {
        val steps = QueueSequence(LongArray(2), null)
        val queue = QueueExport(
            name = "Car",
            tracks = listOf(2),
            places = listOf(QueuePlaceExport(0, 0)),
            sourceLists = listOf(sourceList(steps, longArrayOf(0, ODD_LOOK), remaining = 1, earlier = 0)),
        )
        restoreQueue(queue)

        assertEquals(0, restore(queue).queues)
    }

    /** [byStep] holds the local track of each step, 0 for a missing one. */
    private fun sourceList(steps: QueueSequence, byStep: LongArray, remaining: Int, earlier: Int) = SourceListExport(
        tracks = List(steps.size) { position ->
            when (byStep[steps.stepOf(position)]) {
                NIGHTCALL -> 0
                ODD_LOOK -> 1
                else -> 2
            }
        },
        seed = steps.seed,
        remaining = remaining,
        earlier = earlier,
    )

    /** Tracks 0 and 1 are [NIGHTCALL] and [ODD_LOOK]; 2 is missing from this library. */
    private fun stateOf(queue: QueueExport) = LibraryStateExport(
        tracks = listOf(NIGHTCALL, ODD_LOOK, DELETED).map(::path).map {
            TrackStateExport(PlaylistTrackExport(it))
        },
        queues = listOf(queue),
    )

    private suspend fun restoreQueue(queue: QueueExport): Triple<List<QueueRow>, List<SourceWindow>, Pair<Int, Long>> {
        restore(queue)
        val id = database.queueDao().getAll().single { it.name == queue.name }.id
        val lists = QueueSourceRepository(database.queueSourceDao()).storedSourceListsOf(id)
        val state = requireNotNull(QueueRepository(database.queueDao(), preferences).stateOf(id))
        return Triple(database.queueDao().rowsOf(id), lists.map { it.window }, state.currentIndex to state.positionMs)
    }

    private suspend fun restore(queue: QueueExport): LibraryStateRestoreCounts {
        val matcher = TrackMatcher(database.trackDao().getTracksIn(listOf(NIGHTCALL, ODD_LOOK)).map { it.toDomain() })
        return libraryStateBackup(database, preferences).restore(stateOf(queue), matcher)
    }

    private fun entity(id: Long) = TrackEntity(
        id = id,
        title = "Track $id",
        artist = "Kavinsky",
        duration = 180_000,
        filePath = path(id),
        fileName = "$id.mp3",
        fileSize = 1024,
    )

    private fun path(id: Long) = "/music/$id.mp3"

    private companion object {
        const val NIGHTCALL = 1L
        const val ODD_LOOK = 2L
        const val DELETED = 99L
        const val SEED = 42L
    }
}
