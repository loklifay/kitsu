package dev.loklifay.kitsu.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.entity.PlaybackHistoryEntity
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

/** Home's "Continue": the newest listens may all be finished while an older one still waits. */
@RunWith(RobolectricTestRunner::class)
class ResumableTracksTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase

    @Before
    fun setUp() {
        databaseFile = File.createTempFile("kitsu-resume", ".db").also { it.delete() }
        database = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            KitsuDatabase::class.java,
            databaseFile.absolutePath,
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    @Test
    fun `a track left unfinished behind ten finished ones is still offered`() = runTest {
        val unfinished = played(index = 0, savedPosition = 60_000L)
        (1..10).forEach { played(index = it, savedPosition = 0L) }

        val resumable = database.trackStatsDao()
            .getResumable(excludeId = 0L, maxProgress = MAX_PROGRESS, limit = 5)
            .first()

        assertEquals(listOf(unfinished), resumable.map { it.track.id })
    }

    @Test
    fun `the playing track and one heard almost to its end are not offered`() = runTest {
        val playing = played(index = 0, savedPosition = 60_000L)
        played(index = 1, savedPosition = 195_000L)
        val waiting = played(index = 2, savedPosition = 30_000L)

        val resumable = database.trackStatsDao()
            .getResumable(excludeId = playing, maxProgress = MAX_PROGRESS, limit = 5)
            .first()

        assertEquals(listOf(waiting), resumable.map { it.track.id })
    }

    /** A track played at [index] minutes before the newest, with [savedPosition] left behind. */
    private suspend fun played(index: Int, savedPosition: Long): Long {
        val row = TrackEntity(
            title = "Track $index",
            artist = "Kavinsky",
            duration = DURATION_MS,
            filePath = "/music/$index.mp3",
            fileName = "$index.mp3",
            fileSize = 1L,
        )
        val id = database.trackDao().insert(row)
        database.trackStatsDao().upsertAll(listOf(TrackStatsEntity(id, playCount = 1, savedPosition = savedPosition)))
        database.playbackHistoryDao().insertAll(
            listOf(PlaybackHistoryEntity(trackId = id, playedAt = NOW - index * MINUTE_MS, durationPlayed = 1L)),
        )
        return id
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
        const val MINUTE_MS = 60_000L
        const val DURATION_MS = 200_000L
        const val MAX_PROGRESS = 0.9f
    }
}
