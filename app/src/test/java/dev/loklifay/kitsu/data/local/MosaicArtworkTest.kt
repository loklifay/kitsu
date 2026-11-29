package dev.loklifay.kitsu.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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

/** A generated mosaic draws four covers; the playlist behind it may hold the whole library. */
@RunWith(RobolectricTestRunner::class)
class MosaicArtworkTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-mosaic", ".db").also { it.delete() }
        database = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            KitsuDatabase::class.java,
            databaseFile.absolutePath,
        ).build()
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `the first four distinct covers come back in playlist order`() = runTest {
        val playlistId = database.playlistDao().insert(PlaylistEntity(name = "Drive"))
        val covers = listOf("e", "a", "a", null, "b", "c", "d")
        val entries = covers.mapIndexed { position, cover ->
            PlaylistTrackEntity(playlistId = playlistId, trackId = track(position, cover), position = position)
        }
        database.playlistDao().addTracksToPlaylist(entries)

        assertEquals(listOf("e", "a", "b", "c"), database.playlistDao().getMosaicArtwork(playlistId, limit = 4))
    }

    private suspend fun track(index: Int, cover: String?): Long = database.trackDao().insert(
        TrackEntity(
            title = "Track $index",
            artist = "Kavinsky",
            duration = 1L,
            filePath = "/music/$index.mp3",
            fileName = "$index.mp3",
            fileSize = 1L,
            artworkUri = cover,
        ),
    )
}
