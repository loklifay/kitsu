package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.PlaybackHistoryEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The statistics screen leaves its period open at the end,
 * so music played while it stays open reaches the count. Home does the same.
 */
@RunWith(RobolectricTestRunner::class)
class StatisticsOpenRangeTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private lateinit var service: StatisticsService

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-stats-range", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath).build()
        service = StatisticsService(context, database.playbackHistoryDao(), database.trackDao())
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a listen made after the period was opened is counted`() = runTest {
        val trackId = insertTrack()

        service.getStatistics(StatsPeriod.TODAY).test {
            assertEquals(0, awaitItem().uniqueTracksPlayed)

            database.playbackHistoryDao().insert(
                PlaybackHistoryEntity(
                    trackId = trackId,
                    playedAt = System.currentTimeMillis() + LATER_MS,
                    durationPlayed = 180_000L,
                ),
            )

            // The three sources of the combined flow re-emit one at a time.
            var stats = awaitItem()
            while (stats.uniqueTracksPlayed == 0 || stats.topTracks.isEmpty()) stats = awaitItem()
            assertEquals(1, stats.topTracks.single().playCount)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the all time chart opened before any play shows the first one`() = runTest {
        val trackId = insertTrack()

        service.getTimeline(StatsPeriod.ALL_TIME).test {
            assertEquals(emptyList<ListeningBucket>(), awaitItem().buckets)

            database.playbackHistoryDao().insert(
                PlaybackHistoryEntity(trackId = trackId, durationPlayed = LISTENED_MS),
            )

            var timeline = awaitItem()
            while (timeline.buckets.isEmpty()) timeline = awaitItem()
            assertEquals(StatsBucketUnit.MONTH, timeline.unit)
            assertEquals(1, timeline.buckets.single().plays)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the all time chart follows statistics cleared while it is open`() = runTest {
        val trackId = insertTrack()
        database.playbackHistoryDao().insert(
            PlaybackHistoryEntity(trackId = trackId, playedAt = System.currentTimeMillis() - 40 * MONTH_MS),
        )

        service.getTimeline(StatsPeriod.ALL_TIME).test {
            assertEquals(StatsBucketUnit.YEAR, awaitItem().unit)

            database.playbackHistoryDao().deleteAll()
            var timeline = awaitItem()
            while (timeline.buckets.isNotEmpty()) timeline = awaitItem()

            database.playbackHistoryDao().insert(
                PlaybackHistoryEntity(trackId = trackId, durationPlayed = LISTENED_MS),
            )
            while (timeline.buckets.isEmpty()) timeline = awaitItem()
            assertEquals(StatsBucketUnit.MONTH, timeline.unit)
            assertEquals(1, timeline.buckets.single().plays)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `all time starts at the first counted play`() = runTest {
        assertEquals(LISTENED_MS / 2, allTimeAveragePerDay(inHistory = true, inStatistics = true, daysAgo = 1))
    }

    @Test
    fun `a counted play cleared from the history still starts all time`() = runTest {
        assertEquals(LISTENED_MS / 2, allTimeAveragePerDay(inHistory = false, inStatistics = true, daysAgo = 1))
    }

    @Test
    fun `a play kept out of statistics does not start all time`() = runTest {
        assertEquals(LISTENED_MS, allTimeAveragePerDay(inHistory = true, inStatistics = false, daysAgo = 10))
    }

    @Test
    fun `a play kept out of both does not start all time`() = runTest {
        assertEquals(LISTENED_MS, allTimeAveragePerDay(inHistory = false, inStatistics = false, daysAgo = 10))
    }

    /** A counted play today of [LISTENED_MS] beside an older play of none, flagged as given. */
    private suspend fun allTimeAveragePerDay(inHistory: Boolean, inStatistics: Boolean, daysAgo: Long): Long {
        val trackId = insertTrack()
        val now = System.currentTimeMillis()
        database.playbackHistoryDao().insert(
            PlaybackHistoryEntity(trackId = trackId, playedAt = now, durationPlayed = LISTENED_MS),
        )
        database.playbackHistoryDao().insert(
            PlaybackHistoryEntity(
                trackId = trackId,
                playedAt = now - daysAgo * DAY_MS,
                inHistory = inHistory,
                inStatistics = inStatistics,
            ),
        )
        return service.getSummary(StatsPeriod.ALL_TIME).first().current.averagePerDayMs
    }

    private suspend fun insertTrack(): Long = database.trackDao().insert(
        TrackEntity(
            title = "Numb",
            artist = "Linkin Park",
            duration = 185_000L,
            filePath = "/music/numb.mp3",
            fileName = "numb.mp3",
            fileSize = 1L,
        ),
    )

    private companion object {
        const val LATER_MS = 60_000L
        const val LISTENED_MS = 600_000L
        const val DAY_MS = 86_400_000L
        const val MONTH_MS = 31 * DAY_MS
    }
}
