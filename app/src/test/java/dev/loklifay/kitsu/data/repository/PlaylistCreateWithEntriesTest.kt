package dev.loklifay.kitsu.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.RoomTransactionRunner
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Every way a playlist is made with tracks in it (the app, an import, the Wi-Fi client) goes through one call. */
@RunWith(RobolectricTestRunner::class)
class PlaylistCreateWithEntriesTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var repository: PlaylistRepositoryImpl

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-create", ".db").also { it.delete() }
        database = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            KitsuDatabase::class.java,
            databaseFile.absolutePath,
        ).build()
        repository = PlaylistRepositoryImpl(
            database.playlistDao(),
            RoomTransactionRunner(database),
            database.trackDao(),
        )
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `the playlist arrives with its tracks in order, its icon and its count`() = runTest {
        val ids = (1..3).map { index ->
            database.trackDao().insert(
                TrackEntity(
                    title = "Track $index",
                    artist = "Kavinsky",
                    duration = 1_000L,
                    filePath = "/music/$index.mp3",
                    fileName = "$index.mp3",
                    fileSize = 1L,
                ),
            )
        }

        val id = repository.createWithEntries("Night drive", ids.reversed(), icon = "car")

        val playlist = database.playlistDao().getByIdOnce(id)
        assertEquals("car", playlist?.icon)
        assertEquals(3, playlist?.trackCount)
        assertEquals(ids.reversed(), database.playlistDao().getTrackIdsForPlaylist(id))
    }

    @Test
    fun `ids that are no library rows are left out and repeats are kept`() = runTest {
        val track = database.trackDao().insert(
            TrackEntity(
                title = "Nightcall",
                artist = "Kavinsky",
                duration = 1_000L,
                filePath = "/music/nightcall.mp3",
                fileName = "nightcall.mp3",
                fileSize = 1L,
            ),
        )

        val id = repository.createWithEntries("Night drive", listOf(track, -1L, track, 0L))

        assertEquals(2, database.playlistDao().getByIdOnce(id)?.trackCount)
        assertEquals(listOf(track, track), database.playlistDao().getTrackIdsForPlaylist(id))
        assertEquals(2, repository.createFromTracks("Night drive", listOf(track, -1L, track, 0L)))
    }

    @Test
    fun `a list with no library track left makes no playlist`() = runTest {
        assertEquals(0, repository.createFromTracks("Night drive", listOf(-1L, 9_999L)))

        assertEquals(emptyList<Long>(), database.playlistDao().getAllPlaylistsList().map { it.id })
    }
}
