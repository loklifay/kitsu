package dev.loklifay.kitsu.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.domain.model.isPlayableStreamUrl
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

/** Against a real database: stream uniqueness is a unique index and an `INSERT OR IGNORE` that answers -1. */
@RunWith(RobolectricTestRunner::class)
class RadioRepositoryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var repository: RadioRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-radio", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        repository = RadioRepository(database.radioStationDao())
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a station is stored and read back`() = runTest {
        val id = repository.addStation("Radio Record", "https://example.com/stream")

        val stations = repository.observeStations().first()
        assertEquals(1, stations.size)
        assertEquals(id, stations.first().id)
        assertEquals("Radio Record", stations.first().name)
    }

    /** The url is the identity: adding the same stream again renames it. */
    @Test
    fun `adding the same address twice keeps one station`() = runTest {
        val first = repository.addStation("Old name", "https://example.com/stream")
        val second = repository.addStation("New name", "https://example.com/stream")

        assertEquals(first, second)
        val stations = repository.observeStations().first()
        assertEquals(1, stations.size)
        assertEquals("New name", stations.first().name)
    }

    @Test
    fun `a station with no name is called after its host`() = runTest {
        repository.addStation("  ", "https://radio.example.com/live?x=1")

        assertEquals("radio.example.com", repository.observeStations().first().first().name)
    }

    @Test
    fun `an edit that clears the name falls back to the host too`() = runTest {
        val id = requireNotNull(repository.addStation("Station", "https://example.com/stream"))

        repository.updateStation(id, " ", "https://other.example.org/live")

        assertEquals("other.example.org", repository.getStation(id)?.name)
    }

    @Test
    fun `a new order is what the list reads back`() = runTest {
        val first = requireNotNull(repository.addStation("One", "https://example.com/1"))
        val second = requireNotNull(repository.addStation("Two", "https://example.com/2"))
        val third = requireNotNull(repository.addStation("Three", "https://example.com/3"))

        repository.reorder(listOf(third, first, second))

        assertEquals(listOf(third, first, second), repository.observeStations().first().map { it.id })
    }

    @Test
    fun `an address the player cannot open is not stored`() = runTest {
        assertNull(repository.addStation("Local file", "file:///storage/emulated/0/Music/a.mp3"))
        assertNull(repository.addStation("Nothing", "example.com/stream"))

        assertTrue(repository.observeStations().first().isEmpty())
    }

    @Test
    fun `an edit that would break the address is refused`() = runTest {
        val id = requireNotNull(repository.addStation("Station", "https://example.com/stream"))

        assertFalse(repository.updateStation(id, "Station", "content://media/audio/1"))
        assertEquals("https://example.com/stream", repository.getStation(id)?.url)
    }

    @Test
    fun `an edit onto another station's address is refused and changes nothing`() = runTest {
        val first = requireNotNull(repository.addStation("First", "https://example.com/one"))
        val second = requireNotNull(repository.addStation("Second", "https://example.com/two"))

        assertFalse(repository.updateStation(second, "Second", "https://example.com/one"))

        assertEquals("https://example.com/one", repository.getStation(first)?.url)
        assertEquals("https://example.com/two", repository.getStation(second)?.url)
    }

    @Test
    fun `an edit onto the address of a station waiting for its undo takes the address over`() = runTest {
        val deleted = requireNotNull(repository.addStation("Deleted", "https://example.com/one"))
        val edited = requireNotNull(repository.addStation("Edited", "https://example.com/two"))
        repository.softDelete(deleted)

        assertTrue(repository.updateStation(edited, "Edited", "https://example.com/one"))

        assertEquals("https://example.com/one", repository.observeStations().first().single().url)
        assertFalse(repository.purge(deleted))
    }

    @Test
    fun `a deleted station is gone`() = runTest {
        val id = requireNotNull(repository.addStation("Station", "https://example.com/stream"))

        repository.softDelete(id)

        assertTrue(repository.observeStations().first().isEmpty())
    }

    @Test
    fun `an undone delete brings the station back`() = runTest {
        val id = requireNotNull(repository.addStation("Station", "https://example.com/stream"))
        repository.softDelete(id)

        repository.restore(id)

        assertEquals(listOf(id), repository.observeStations().first().map { it.id })
        assertFalse(repository.purge(id))
    }

    /** The deleted row still owns the unique url; adding the stream again must not leave it invisible. */
    @Test
    fun `adding a stream that is waiting to be purged revives it`() = runTest {
        val id = requireNotNull(repository.addStation("Old name", "https://example.com/stream"))
        repository.softDelete(id)

        assertEquals(id, repository.addStation("New name", "https://example.com/stream"))

        assertEquals("New name", repository.observeStations().first().single().name)
        assertFalse(repository.purge(id))
    }

    @Test
    fun `a purged station is gone for good`() = runTest {
        val id = requireNotNull(repository.addStation("Station", "https://example.com/stream"))
        repository.softDelete(id)

        assertTrue(repository.purge(id))

        assertNull(database.radioStationDao().idOf("https://example.com/stream"))
    }

    /**
     * Only http and https. A stream URL is typed by hand into a list the user may share, and a
     * local scheme here would turn that field into a way to read the device's own storage.
     */
    @Test
    fun `only web addresses count as a playable stream`() {
        assertTrue(isPlayableStreamUrl("http://example.com/stream"))
        assertTrue(isPlayableStreamUrl("HTTPS://example.com/stream.m3u8"))
        assertTrue(isPlayableStreamUrl("  https://example.com/  "))
        assertFalse(isPlayableStreamUrl("file:///etc/passwd"))
        assertFalse(isPlayableStreamUrl("content://media/audio/1"))
        assertFalse(isPlayableStreamUrl("javascript:alert(1)"))
        assertFalse(isPlayableStreamUrl("https://"))
        assertFalse(isPlayableStreamUrl(""))
    }
}
