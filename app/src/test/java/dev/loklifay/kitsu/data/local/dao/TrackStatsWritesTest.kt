package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackStatsEntity
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Playback's two writes create the row they need and touch only their own columns of one that exists. */
@RunWith(RobolectricTestRunner::class)
class TrackStatsWritesTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-stats", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        database.trackDao().insertAll((1L..2L).map(::track))
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a first play creates the row with one play and no resume point`() = runTest {
        database.trackStatsDao().incrementPlayCount(1, timestamp = 500L)

        assertEquals(
            TrackStatsEntity(trackId = 1, playCount = 1, lastPlayedAt = 500L, savedPosition = 0),
            database.trackStatsDao().getByTrackId(1),
        )
    }

    @Test
    fun `a play counts on top and keeps the resume point`() = runTest {
        database.trackStatsDao().upsertAll(
            listOf(TrackStatsEntity(trackId = 1, playCount = 4, lastPlayedAt = 100L, savedPosition = 42_000)),
        )

        database.trackStatsDao().incrementPlayCount(1, timestamp = 500L)
        database.trackStatsDao().incrementPlayCount(1, timestamp = 600L)

        assertEquals(
            TrackStatsEntity(trackId = 1, playCount = 6, lastPlayedAt = 600L, savedPosition = 42_000),
            database.trackStatsDao().getByTrackId(1),
        )
    }

    @Test
    fun `a resume point on an unplayed track creates the row with no plays`() = runTest {
        database.trackStatsDao().updateSavedPosition(2, 30_000)

        assertEquals(
            TrackStatsEntity(trackId = 2, playCount = 0, lastPlayedAt = null, savedPosition = 30_000),
            database.trackStatsDao().getByTrackId(2),
        )
    }

    @Test
    fun `a resume point leaves the counters alone`() = runTest {
        database.trackStatsDao().upsertAll(listOf(TrackStatsEntity(trackId = 2, playCount = 3, lastPlayedAt = 100L)))

        database.trackStatsDao().updateSavedPosition(2, 30_000)

        assertEquals(
            TrackStatsEntity(trackId = 2, playCount = 3, lastPlayedAt = 100L, savedPosition = 30_000),
            database.trackStatsDao().getByTrackId(2),
        )
    }

    @Test
    fun `two first plays count two`() = runTest {
        database.trackStatsDao().incrementPlayCount(1, timestamp = 500L)
        database.trackStatsDao().incrementPlayCount(1, timestamp = 600L)

        assertEquals(2, database.trackStatsDao().getByTrackId(1)?.playCount)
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
