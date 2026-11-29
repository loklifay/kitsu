package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.data.local.entity.TrackStatsEntity
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Stays a query over `track_stats` alone (joined into lists, its writes would re-run them); only unfinished tracks. */
@RunWith(RobolectricTestRunner::class)
class ResumePointsQueryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-resume", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        database.trackDao().insertAll((1L..3L).map(::track))
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `only tracks with a stored position are reported`() = runTest {
        database.trackStatsDao().upsertAll(
            listOf(
                TrackStatsEntity(trackId = 1, playCount = 4, savedPosition = 42_000),
                TrackStatsEntity(trackId = 2, playCount = 9, savedPosition = 0),
            ),
        )

        val points = database.trackStatsDao().observeResumePoints().first()

        assertEquals(listOf(1L), points.map { it.trackId })
        assertEquals(listOf(42_000L), points.map { it.savedPositionMs })
    }

    @Test
    fun `a track nothing was ever recorded for is absent`() = runTest {
        assertEquals(emptyList<ResumePoint>(), database.trackStatsDao().observeResumePoints().first())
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
