package dev.loklifay.kitsu.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.RoomTransactionRunner
import dev.loklifay.kitsu.data.local.entity.PlaylistEntity
import dev.loklifay.kitsu.data.local.entity.PlaylistTrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Edits to a playlist's order go by entry and keep positions 0..n−1 with no two alike, hidden tracks
 * included, writing only the entries an edit actually moves; an undo puts entries back where they were.
 */
@RunWith(RobolectricTestRunner::class)
class PlaylistEntryEditsTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var repository: PlaylistRepositoryImpl

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-playlist-edits", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        repository = PlaylistRepositoryImpl(
            database.playlistDao(),
            RoomTransactionRunner(database),
            database.trackDao(),
        )
        database.trackDao().insertAll((1L..6L).map(::track))
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a move down and a move up land next to their anchors`() = runTest {
        val id = repository.createPlaylist("Road trip")
        val entries = repository.addTracksToPlaylist(id, listOf(1L, 2L, 3L, 4L))

        repository.moveEntry(id, entries[0], anchorEntryId = entries[2], after = true)
        assertEquals(listOf(2L, 3L, 1L, 4L), trackOrder(id))

        repository.moveEntry(id, entries[3], anchorEntryId = entries[1], after = false)
        assertEquals(listOf(4L, 2L, 3L, 1L), trackOrder(id))
        assertEquals(listOf(0, 1, 2, 3), positions(id))
    }

    /** A hidden entry is not drawn, so a move over it must not throw it to another end of the list. */
    @Test
    fun `a move over a hidden entry keeps it between its neighbours`() = runTest {
        val id = repository.createPlaylist("Road trip")
        val entries = repository.addTracksToPlaylist(id, listOf(1L, 2L, 3L, 4L))
        database.trackDao().setHidden(listOf(2L), true)

        repository.moveEntry(id, entries[3], anchorEntryId = entries[2], after = false)

        assertEquals(listOf(1L, 2L, 4L, 3L), trackOrder(id))
    }

    @Test
    fun `a duplicate keeps when each entry was added, a repeated track's entries included`() = runTest {
        val id = repository.createPlaylist("Road trip")
        database.playlistDao().addTracksToPlaylist(
            listOf(2L to 300L, 1L to 100L, 2L to 200L).mapIndexed { index, (trackId, addedAt) ->
                PlaylistTrackEntity(playlistId = id, trackId = trackId, position = index, addedAt = addedAt)
            },
        )

        val copy = repository.duplicatePlaylist(id, "Road trip 2")

        assertEquals(
            listOf(2L to 300L, 1L to 100L, 2L to 200L),
            database.playlistDao().getAllEntries(copy).map { it.trackId to it.addedAt },
        )
        assertEquals(listOf(0, 1, 2), positions(copy))
        assertEquals(3, database.playlistDao().getAllEntries(id).size)
    }

    @Test
    fun `positions an older build left equal are evened out by the first move`() = runTest {
        val id = database.playlistDao().insert(PlaylistEntity(name = "Old"))
        database.playlistDao().addTracksToPlaylist(
            listOf(1L, 2L, 3L).map { PlaylistTrackEntity(playlistId = id, trackId = it, position = 0) },
        )
        val entries = database.playlistDao().getEntryPositions(id).map { it.id }

        repository.moveEntry(id, entries[2], anchorEntryId = entries[0], after = false)

        assertEquals(listOf(3L, 1L, 2L), trackOrder(id))
        assertEquals(listOf(0, 1, 2), positions(id))
    }

    /** "Apply this order" names the visible entries; a hidden one keeps its place among them. */
    @Test
    fun `a new order fills the places of the entries it names`() = runTest {
        val id = repository.createPlaylist("Road trip")
        val entries = repository.addTracksToPlaylist(id, listOf(1L, 2L, 3L, 4L))
        database.trackDao().setHidden(listOf(2L), true)

        repository.reorderEntries(id, listOf(entries[3], entries[2], entries[0]))

        assertEquals(listOf(4L, 2L, 3L, 1L), trackOrder(id))
        assertEquals(listOf(0, 1, 2, 3), positions(id))
    }

    @Test
    fun `removed entries come back where they were, before what moved into their place`() = runTest {
        val id = repository.createPlaylist("Road trip")
        val entries = repository.addTracksToPlaylist(id, listOf(1L, 2L, 3L, 4L, 5L))

        val removed = repository.removeEntries(id, listOf(entries[1], entries[3]))
        repository.moveEntry(id, entries[4], anchorEntryId = entries[0], after = true)
        assertEquals(listOf(1L, 5L, 3L), trackOrder(id))

        repository.restoreEntries(id, removed)

        assertEquals(listOf(1L, 2L, 5L, 3L, 4L), trackOrder(id))
        assertEquals(listOf(0, 1, 2, 3, 4), positions(id))
        assertEquals(5, database.playlistDao().getByIdOnce(id)?.trackCount)
    }

    @Test
    fun `a cleared playlist is refilled in its order, without tracks that left the library`() = runTest {
        val id = repository.createPlaylist("Road trip")
        repository.addTracksToPlaylist(id, listOf(3L, 1L, 6L, 2L))

        val removed = repository.clearPlaylist(id)
        database.trackDao().deleteByIds(listOf(6L))
        repository.restoreEntries(id, removed)

        assertEquals(listOf(3L, 1L, 2L), trackOrder(id))
        assertEquals(3, database.playlistDao().getByIdOnce(id)?.trackCount)
    }

    private suspend fun trackOrder(playlistId: Long): List<Long> = database.playlistDao().getAllEntries(playlistId)
        .sortedWith(compareBy({ it.position }, { it.id }))
        .map { it.trackId }

    private suspend fun positions(playlistId: Long): List<Int> =
        database.playlistDao().getEntryPositions(playlistId).map { it.position }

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
