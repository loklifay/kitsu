package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.DurationScale
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DurationBucketsQueryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-durations", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        database.trackDao().insertAll(DURATIONS.mapIndexed { index, duration -> track(index + 1L, duration) })
        database.trackDao().setHidden(listOf(HIDDEN), true)
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a track exactly at a limit stays, a millisecond past it leaves`() = runTest {
        assertEquals(1, bands().outside(DurationScale.positionOfMin(0), DurationScale.positionOfMax(1)))
        assertEquals(4, bands().outside(DurationScale.positionOfMin(60), DurationScale.NO_MAX))
    }

    @Test
    fun `every range agrees with the filter, hidden tracks included`() = runTest {
        val bands = bands()
        assertEquals(DURATIONS.size, bands.total)

        for (minSeconds in listOf(0, 30, 60)) {
            for (maxMinutes in listOf(0, 1, 5)) {
                val dropped = database.trackDao().getIdsOutsideDurationRange(
                    minDurationMs = minSeconds * MS_PER_SECOND,
                    maxDurationMs = maxMinutes * MS_PER_MINUTE,
                )

                assertEquals(
                    "min $minSeconds s, max $maxMinutes min",
                    dropped.size,
                    bands.outside(DurationScale.positionOfMin(minSeconds), DurationScale.positionOfMax(maxMinutes)),
                )
            }
        }
    }

    private suspend fun bands() = DurationScale.histogram(
        database.trackDao().getDurationBuckets(BUCKET_SEC * MS_PER_SECOND).first(),
        BUCKET_SEC,
    )

    private fun track(id: Long, duration: Long) = TrackEntity(
        id = id,
        title = "Track $id",
        artist = "kavinsky",
        duration = duration,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1024,
        dateAdded = id,
    )

    private companion object {
        const val BUCKET_SEC = 5
        const val MS_PER_SECOND = 1000L
        const val MS_PER_MINUTE = 60_000L

        /** On both sides of a minute and of the half-minute minimum; the first one is hidden. */
        val DURATIONS = listOf(20_000L, 29_999L, 30_000L, 59_999L, 60_000L, 60_001L)
        const val HIDDEN = 1L
    }
}
