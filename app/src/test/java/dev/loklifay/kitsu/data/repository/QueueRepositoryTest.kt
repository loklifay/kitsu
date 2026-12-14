package dev.loklifay.kitsu.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Row ids are what the player is handed, so order is the contract; a stale active id must not leave it idle. */
@RunWith(RobolectricTestRunner::class)
class QueueRepositoryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var repository: QueueRepository
    private var storedActiveId = 0L

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-queues", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        database.trackDao().insertAll((1L..3L).map(::track))

        val value = slot<Long>()
        val preferences = mockk<UserPreferencesRepository>(relaxed = true) {
            coEvery { readPreference(PreferenceKeys.ACTIVE_QUEUE_ID, 0L) } answers { storedActiveId }
            coEvery { updatePreference(PreferenceKeys.ACTIVE_QUEUE_ID, capture(value)) } answers {
                storedActiveId = value.captured
            }
        }
        repository = QueueRepository(database.queueDao(), preferences)
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `the first queue is created on demand and becomes the active one`() = runTest {
        val id = repository.activeQueueId()

        assertEquals(listOf(id), repository.observeQueues().first().map { it.id })
        assertEquals(id, repository.activeQueueId())
    }

    @Test
    fun `tracks come back in the order they were saved`() = runTest {
        val id = repository.activeQueueId()

        repository.saveTracks(id, listOf(3L, 1L, 2L))

        assertEquals(listOf(3L, 1L, 2L), repository.tracksOf(id).map { it.id })
    }

    @Test
    fun `deleting a track takes it out of every queue it was in`() = runTest {
        val id = repository.activeQueueId()
        repository.saveTracks(id, listOf(1L, 2L, 3L))

        database.trackDao().deleteById(2L)

        assertEquals(listOf(1L, 3L), repository.tracksOf(id).map { it.id })
    }

    @Test
    fun `an active id pointing at a deleted queue falls back to a real one`() = runTest {
        val first = repository.activeQueueId()
        val second = repository.create("Car")
        repository.setActiveQueueId(second)
        repository.softDelete(second)

        assertEquals(first, repository.activeQueueId())
    }

    @Test
    fun `the last queue is not deletable`() = runTest {
        val only = repository.activeQueueId()

        assertNull(repository.softDelete(only))
        assertEquals(listOf(only), repository.observeQueues().first().map { it.id })
    }

    @Test
    fun `a deleted queue leaves the switcher and comes back whole on undo`() = runTest {
        val first = repository.activeQueueId()
        val second = repository.create("Car")
        repository.saveTracks(second, listOf(3L, 1L))
        repository.saveState(second, index = 1, positionMs = 42)

        assertEquals("Car", repository.softDelete(second)?.name)
        assertEquals(listOf(first), repository.observeQueues().first().map { it.id })
        assertTrue(repository.tracksOf(second).isEmpty())

        repository.restore(second)
        assertEquals(listOf(first, second), repository.observeQueues().first().map { it.id })
        assertEquals(listOf(3L, 1L), repository.tracksOf(second).map { it.id })
        assertEquals(42L, repository.stateOf(second)?.positionMs)
    }

    @Test
    fun `a deleted queue does not count as another one to keep`() = runTest {
        val first = repository.activeQueueId()
        val second = repository.create("Car")
        repository.softDelete(second)

        assertNull(repository.softDelete(first))
    }

    @Test
    fun `a purge takes the queue's tracks and state with it`() = runTest {
        repository.activeQueueId()
        val second = repository.create("Car")
        repository.saveTracks(second, listOf(1L, 2L))
        repository.saveState(second, index = 0, positionMs = 5)
        repository.softDelete(second)
        assertTrue(repository.exists(second))

        assertTrue(repository.purge(second))

        assertFalse(repository.exists(second))
        assertTrue(database.queueDao().trackIdsOf(second).isEmpty())
        assertNull(database.queueDao().stateOf(second))
    }

    @Test
    fun `a queue restored before the purge is not purged`() = runTest {
        repository.activeQueueId()
        val second = repository.create("Car")
        repository.softDelete(second)
        repository.restore(second)

        assertFalse(repository.purge(second))
        assertTrue(repository.observeQueues().first().any { it.id == second })
    }

    @Test
    fun `an edit changes the name and the icon together`() = runTest {
        val id = repository.create("Car")

        repository.edit(id, "Gym", "dumbbell")

        val summary = repository.observeQueues().first().single { it.id == id }
        assertEquals("Gym", summary.name)
        assertEquals("dumbbell", summary.icon)
    }

    @Test
    fun `where a queue stands is remembered per queue`() = runTest {
        val first = repository.activeQueueId()
        val second = repository.create("Car")
        repository.saveTracks(first, listOf(1L, 2L, 3L))
        repository.saveTracks(second, listOf(1L))

        repository.saveState(first, index = 2, positionMs = 5_000)
        repository.saveState(second, index = 0, positionMs = 42)

        assertEquals(2, repository.stateOf(first)?.currentIndex)
        assertEquals(5_000L, repository.stateOf(first)?.positionMs)
        assertEquals(42L, repository.stateOf(second)?.positionMs)
    }

    @Test
    fun `deleting tracks before the current one leaves the queue on that entry at its moment`() = runTest {
        val id = repository.activeQueueId()
        repository.saveTracks(id, listOf(1L, 2L, 1L, 3L))
        repository.saveState(id, index = 3, positionMs = 42_000)

        database.trackDao().deleteById(1L)

        assertEquals(listOf(2L, 3L), repository.tracksOf(id).map { it.id })
        assertEquals(1, repository.stateOf(id)?.currentIndex)
        assertEquals(42_000L, repository.stateOf(id)?.positionMs)
    }

    @Test
    fun `deleting the current track leaves the queue at the start of the next one`() = runTest {
        val id = repository.activeQueueId()
        repository.saveTracks(id, listOf(1L, 2L, 3L))
        repository.saveState(id, index = 1, positionMs = 42_000)

        database.trackDao().deleteById(2L)

        assertEquals(1, repository.stateOf(id)?.currentIndex)
        assertEquals(0L, repository.stateOf(id)?.positionMs)
    }

    @Test
    fun `a place saved after a deletion is read back as it was saved`() = runTest {
        val id = repository.activeQueueId()
        repository.saveTracks(id, listOf(1L, 2L, 3L))
        database.trackDao().deleteById(1L)

        repository.saveTracks(id, listOf(2L, 3L))
        repository.saveState(id, index = 1, positionMs = 5_000)

        assertEquals(1, repository.stateOf(id)?.currentIndex)
        assertEquals(5_000L, repository.stateOf(id)?.positionMs)
    }

    @Test
    fun `adding rows after a deletion keeps the place`() = runTest {
        val id = repository.activeQueueId()
        repository.saveTracks(id, listOf(1L, 2L, 3L))
        repository.saveState(id, index = 2, positionMs = 5_000)
        database.trackDao().deleteById(1L)

        repository.saveTracks(id, listOf(2L, 3L, 2L))

        assertEquals(1, repository.stateOf(id)?.currentIndex)
        assertEquals(5_000L, repository.stateOf(id)?.positionMs)
    }

    @Test
    fun `saving the order it already has writes nothing`() = runTest {
        val id = repository.activeQueueId()
        repository.saveTracks(id, listOf(1L, 2L))
        val rowsBefore = database.queueDao().trackIdsOf(id)

        repository.saveTracks(id, listOf(1L, 2L))

        assertEquals(rowsBefore, database.queueDao().trackIdsOf(id))
        assertTrue(repository.tracksOf(id).map { it.id } == listOf(1L, 2L))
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
