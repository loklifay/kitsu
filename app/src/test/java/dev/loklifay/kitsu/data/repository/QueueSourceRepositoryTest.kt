package dev.loklifay.kitsu.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.dao.QueueRow
import dev.loklifay.kitsu.data.local.dao.SourceWindow
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The long lists a queue holds whole: 100 000 ids come back as written, each list keeps its own seed
 * and window, and a new played list takes the place of all the others.
 */
@RunWith(RobolectricTestRunner::class)
class QueueSourceRepositoryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var queues: QueueRepository
    private lateinit var sources: QueueSourceRepository

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-queue-sources", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        database.trackDao().insertAll((1L..3L).map(::track))
        queues = QueueRepository(database.queueDao(), mockk<UserPreferencesRepository>(relaxed = true))
        sources = QueueSourceRepository(database.queueSourceDao())
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a source list comes back whole, with its seed, and each row keeps its place in it`() = runTest {
        val id = queues.create()
        val ids = LongArray(100_000) { it * 3L + 7 }

        sources.replaceSourceLists(id, generation = 42L, trackIds = ids, source = "")
        sources.setSourceListSeed(id, generation = 42L, seed = 9L)
        queues.saveRows(id, listOf(QueueRow(2L, sourcePosition = 17, sourceGeneration = 42L), QueueRow(3L)))

        val list = requireNotNull(sources.sourceListOf(id, 42L))
        assertEquals(42L, list.generation)
        assertTrue(ids.contentEquals(list.trackIds))
        assertEquals(9L, list.seed)
        assertEquals(listOf(17, null), queues.entriesOf(id).map { it.sourcePosition })
        assertEquals(listOf(42L, null), queues.entriesOf(id).map { it.sourceGeneration })
    }

    @Test
    fun `each list in a queue keeps its own seed, window and the collection it came from`() = runTest {
        val id = queues.create()
        sources.replaceSourceLists(id, generation = 1L, trackIds = longArrayOf(1, 2), source = "GENRE|0|Rock")
        sources.addSourceList(id, generation = 2L, trackIds = longArrayOf(3), source = "ARTIST|7|")

        sources.setSourceListWindow(id, generation = 1L, SourceWindow(remaining = 5, earlier = 3))
        sources.setSourceListSeed(id, generation = 2L, seed = 4L)

        assertEquals(
            mapOf(
                1L to SourceListWindow(SourceWindow(remaining = 5, earlier = 3), "GENRE|0|Rock"),
                2L to SourceListWindow(SourceWindow(remaining = 0, earlier = 0), "ARTIST|7|"),
            ),
            sources.observeSourceListWindows(id).first(),
        )
        assertNull(sources.sourceListOf(id, 1L)?.seed)
        assertEquals(4L, sources.sourceListOf(id, 2L)?.seed)
    }

    @Test
    fun `playing a new list drops the lists the queue held, and a queued one can be dropped alone`() = runTest {
        val id = queues.create()
        sources.replaceSourceLists(id, generation = 1L, trackIds = longArrayOf(1), source = "")
        sources.addSourceList(id, generation = 2L, trackIds = longArrayOf(2), source = "")
        sources.addSourceList(id, generation = 3L, trackIds = longArrayOf(3), source = "")

        sources.deleteSourceLists(id, listOf(2L))
        assertEquals(setOf(1L, 3L), sources.sourceGenerationsOf(id).toSet())

        sources.replaceSourceLists(id, generation = 4L, trackIds = longArrayOf(4), source = "")
        assertEquals(listOf(4L), sources.sourceGenerationsOf(id))
    }

    private fun track(id: Long) = TrackEntity(
        id = id,
        title = "Track $id",
        artist = "Kavinsky",
        duration = 180_000,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1024,
    )
}
