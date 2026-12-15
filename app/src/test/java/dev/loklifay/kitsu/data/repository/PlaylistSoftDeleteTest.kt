package dev.loklifay.kitsu.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.RoomTransactionRunner
import dev.loklifay.kitsu.data.local.SQL_BIND_CHUNK
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.search.substringGlob
import io.mockk.mockk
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

/** A deleted playlist stays until its undo is gone: readers skip it, its entries stay whole, the purge takes them. */
@RunWith(RobolectricTestRunner::class)
class PlaylistSoftDeleteTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var repository: PlaylistRepositoryImpl

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-playlist-delete", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        repository = PlaylistRepositoryImpl(
            database.playlistDao(),
            RoomTransactionRunner(database),
            database.trackDao(),
        )
        database.trackDao().insertAll((1L..3L).map(::track))
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a deleted playlist is gone from every reader but keeps its entries`() = runTest {
        val kept = repository.createPlaylist("Kept")
        val deleted = repository.createPlaylist("Road trip")
        repository.addTracksToPlaylist(kept, listOf(1L))
        repository.addTracksToPlaylist(deleted, listOf(1L, 2L))

        assertEquals("Road trip", repository.softDelete(deleted)?.name)

        assertEquals(listOf(kept), repository.getAllPlaylists().first().map { it.id })
        assertEquals(listOf(kept), repository.getUserPlaylists().first().map { it.id })
        assertNull(repository.getById(deleted).first())
        assertTrue(database.playlistDao().search(substringGlob("road")).first().isEmpty())
        assertEquals(setOf(kept), repository.observePlaylistArtwork().first().keys)
        assertEquals(setOf(kept), repository.observePlaylistIdsContaining(1L).first())
        assertTrue(database.trackDao().getTracksByPlaylistIdPage(deleted, Int.MAX_VALUE, 0).isEmpty())
        assertTrue(repository.getVisibleTrackIds(deleted).isEmpty())
        val orders = TrackOrderRepositoryImpl(database.trackDao(), mockk(), mockk())
        assertEquals(0, orders.observePlaylist(deleted).first().size)
        assertEquals(listOf(1L, 2L), database.playlistDao().getTrackIdsForPlaylist(deleted))
    }

    @Test
    fun `a restored playlist comes back as it was`() = runTest {
        val id = repository.createPlaylist("Road trip")
        repository.addTracksToPlaylist(id, listOf(2L, 1L))
        repository.softDelete(id)

        repository.restore(id)

        val playlist = repository.getById(id).first()
        assertEquals(2, playlist?.trackCount)
        assertEquals(listOf(2L, 1L), repository.getTracksForPlaylist(id).first().map { it.id })
    }

    /** Played or queued from its menu, a playlist goes by ids; they must be the rows its screen shows. */
    @Test
    fun `a playlist's ids are its visible rows in order`() = runTest {
        val id = repository.createPlaylist("Road trip")
        repository.addTracksToPlaylist(id, listOf(3L, 1L, 2L))
        database.trackDao().setHidden(listOf(1L), true)

        assertEquals(listOf(3L, 2L), repository.getVisibleTrackIds(id))
        assertEquals(repository.getTracksForPlaylist(id).first().map { it.id }, repository.getVisibleTrackIds(id))
    }

    @Test
    fun `a purge removes the playlist and its entries`() = runTest {
        val id = repository.createPlaylist("Road trip")
        repository.addTracksToPlaylist(id, listOf(1L, 2L))
        repository.softDelete(id)

        assertTrue(repository.purge(id))

        assertTrue(database.playlistDao().getTrackIdsForPlaylist(id).isEmpty())
        assertEquals(listOf(1L, 2L, 3L), database.trackDao().getTracksByIds(listOf(1L, 2L, 3L)).map { it.id })
    }

    /** The toast's expiry and its undo can race; whichever lands second must not undo the first. */
    @Test
    fun `a purge after an undo leaves the playlist alone`() = runTest {
        val id = repository.createPlaylist("Road trip")
        repository.softDelete(id)
        repository.restore(id)

        assertFalse(repository.purge(id))
        assertEquals("Road trip", repository.getById(id).first()?.name)
    }

    @Test
    fun `leftovers are purged, except the ones whose undo is still open`() = runTest {
        val leftover = repository.createPlaylist("Leftover")
        val pending = repository.createPlaylist("Pending")
        repository.softDelete(leftover)
        repository.softDelete(pending)

        assertEquals(listOf(leftover), repository.purgeDeleted(keep = setOf(pending)))

        repository.restore(pending)
        assertEquals(listOf(pending), repository.getAllPlaylists().first().map { it.id })
    }

    @Test
    fun `a playlist holds a selection only when it holds every track of it`() = runTest {
        val both = repository.createPlaylist("Both")
        val one = repository.createPlaylist("One")
        repository.addTracksToPlaylist(both, listOf(1L, 2L))
        repository.addTracksToPlaylist(one, listOf(1L))

        assertEquals(setOf(both), repository.playlistIdsContainingAll(listOf(1L, 2L)))
        assertEquals(setOf(both, one), repository.playlistIdsContainingAll(listOf(1L, 1L)))
        assertEquals(emptySet<Long>(), repository.playlistIdsContainingAll(emptyList()))
    }

    /** More ids than SQLite binds in one statement are asked in chunks, and the chunks intersect. */
    @Test
    fun `a selection larger than one statement is checked chunk by chunk`() = runTest {
        val ids = (100L until 100L + SQL_BIND_CHUNK + 10).toList()
        database.trackDao().insertAll(ids.map(::track))
        val all = repository.createPlaylist("All")
        val allButLast = repository.createPlaylist("All but the last")
        repository.addTracksToPlaylist(all, ids)
        repository.addTracksToPlaylist(allButLast, ids.dropLast(1))

        assertEquals(setOf(all), repository.playlistIdsContainingAll(ids))
    }

    @Test
    fun `the sort mode is stored without touching the playlist's place in the list`() = runTest {
        val id = repository.createPlaylist("Road trip")
        val updatedAt = repository.getById(id).first()?.updatedAt

        repository.setSortMode(id, "artist")

        val playlist = repository.getById(id).first()
        assertEquals("artist", playlist?.sortMode)
        assertEquals(updatedAt, playlist?.updatedAt)
    }

    @Test
    fun `a mosaic follows the first entries left, whatever positions they hold`() = runTest {
        database.trackDao().insertAll((4L..12L).map(::track) + track(13).copy(artworkUri = null))
        val id = repository.createWithEntries("Road trip", listOf(13L) + (1L..12L))
        val entries = database.playlistDao().getAllEntries(id)

        repository.removeEntries(id, entries.subList(1, 9).map { it.id })
        database.trackDao().setHidden(listOf(9L), true)

        val covers = (10L..12L).map { "file:///covers/$it.jpg" }
        assertEquals(mapOf(id to covers), repository.observePlaylistArtwork().first())
        assertEquals(covers.take(2), repository.artworkOf(id, limit = 2))
    }

    private fun track(id: Long) = TrackEntity(
        id = id,
        title = "Track $id",
        artist = "Kavinsky",
        duration = 180_000,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1024,
        artworkUri = "file:///covers/$id.jpg",
    )
}
