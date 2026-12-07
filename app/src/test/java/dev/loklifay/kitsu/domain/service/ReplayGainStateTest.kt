package dev.loklifay.kitsu.domain.service

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.AlbumEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.model.ReplayGainSource
import dev.loklifay.kitsu.domain.model.ReplayGainValues
import dev.loklifay.kitsu.domain.service.loudness.LoudnessMeter
import dev.loklifay.kitsu.domain.service.loudness.tone
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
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

/**
 * Tags win unless the measurement is trusted first; a file without them is levelled by its measurement,
 * and by its album's once the album is measured.
 */
@RunWith(RobolectricTestRunner::class)
class ReplayGainStateTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private val reader = mockk<ReplayGainTagReader> { every { read(any()) } returns ReplayGainValues.NONE }
    private lateinit var state: ReplayGainState

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-replay-gain-state", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        database.albumDao().insert(AlbumEntity(id = ALBUM_ID, name = "Meteora", artist = "Linkin Park"))
        listOf(FIRST, SECOND).forEach { database.trackDao().insert(track(it)) }
        state = ReplayGainState(database.trackReplayGainDao(), database.trackLoudnessDao(), reader)
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    private fun track(id: Long) = TrackEntity(
        id = id,
        title = "Track $id",
        artist = "Linkin Park",
        albumId = ALBUM_ID,
        duration = 185_000L,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1024L,
        dateModified = DATE_MODIFIED,
    )

    private suspend fun measure(trackId: Long, dbfs: Double, peak: Float) {
        val histogram = LoudnessMeter(RATE, channels = 2).apply { tone(dbfs, seconds = 5) }.histogram
        database.trackLoudnessDao()
            .save(trackId, DATE_MODIFIED, "/music/$trackId.mp3", histogram.integratedLufs(), peak, histogram.encode())
    }

    /** What Kitsu would have written for [trackId]: a tone measures only to within 0.1 LU of its level. */
    private fun measuredGain(trackId: Long): Float =
        (REFERENCE_LUFS - requireNotNull(database.trackLoudnessDao().track(trackId)?.integratedLufs)).toFloat()

    @Test
    fun `tags in the file win over a measurement`() = runTest {
        database.trackReplayGainDao().save(FIRST, DATE_MODIFIED, -7.5f, 0.98f, null, null)
        measure(FIRST, dbfs = -20.0, peak = 0.5f)

        val gain = state.describe(FIRST)

        assertEquals(ReplayGainSource.TAGS, gain?.source)
        assertEquals(-7.5f, gain?.values?.trackGainDb)
        assertNull(gain?.trackLufs)
    }

    @Test
    fun `an unread file is read once and then levelled by its measurement`() = runTest {
        measure(FIRST, dbfs = -20.0, peak = 0.5f)

        val gain = state.describe(FIRST)
        state.describe(FIRST)

        verify(exactly = 1) { reader.read(File("/music/$FIRST.mp3")) }
        assertEquals(ReplayGainSource.MEASURED, gain?.source)
        assertEquals(-20.0, gain?.trackLufs ?: 0.0, TOLERANCE)
        assertEquals(2f, gain?.values?.trackGainDb ?: 0f, TOLERANCE.toFloat())
        assertEquals(0.5f, gain?.values?.trackPeak)
    }

    @Test
    fun `the album gain waits for the rest of the album`() = runTest {
        measure(FIRST, dbfs = -20.0, peak = 0.5f)

        assertNull(state.describe(FIRST)?.values?.albumGainDb)

        measure(SECOND, dbfs = -20.0, peak = 0.7f)
        val gain = state.describe(FIRST)

        assertEquals(2f, gain?.values?.albumGainDb ?: 0f, TOLERANCE.toFloat())
        assertEquals(0.7f, gain?.values?.albumPeak)
    }

    @Test
    fun `with the measurement trusted first it wins over the tags`() = runTest {
        database.trackReplayGainDao().save(FIRST, DATE_MODIFIED, -7.5f, 0.98f, null, null)
        measure(FIRST, dbfs = -20.0, peak = 0.5f)

        val gain = state.describe(FIRST, LoudnessSource.MEASUREMENT)

        assertEquals(ReplayGainSource.MEASURED, gain?.source)
        assertEquals(2f, gain?.values?.trackGainDb ?: 0f, TOLERANCE.toFloat())
    }

    @Test
    fun `with the measurement trusted first a file not measured yet plays by its tags`() = runTest {
        database.trackReplayGainDao().save(FIRST, DATE_MODIFIED, -7.5f, 0.98f, null, null)

        val gain = state.describe(FIRST, LoudnessSource.MEASUREMENT)

        assertEquals(ReplayGainSource.TAGS, gain?.source)
        assertEquals(-7.5f, gain?.values?.trackGainDb)
    }

    @Test
    fun `with the measurement trusted first the album waits for its tagged tracks too`() = runTest {
        database.trackReplayGainDao().save(SECOND, DATE_MODIFIED, -7.5f, 0.98f, null, null)
        measure(FIRST, dbfs = -20.0, peak = 0.5f)

        assertEquals(2f, state.describe(FIRST, LoudnessSource.TAGS)?.values?.albumGainDb ?: 0f, TOLERANCE.toFloat())
        assertNull(state.describe(FIRST, LoudnessSource.MEASUREMENT)?.values?.albumGainDb)
    }

    /** Opus's R128 comments carry no peak; without one a gain could not lift the track at all. */
    @Test
    fun `tags without a peak take the measured one`() = runTest {
        database.trackReplayGainDao().save(FIRST, DATE_MODIFIED, 2f, null, null, null)
        measure(FIRST, dbfs = -20.0, peak = 0.5f)

        val gain = state.describe(FIRST)

        assertEquals(ReplayGainSource.TAGS, gain?.source)
        assertEquals(0.5f, gain?.values?.trackPeak)
    }

    @Test
    fun `tags that hold the measurement are told apart from another tool's`() = runTest {
        listOf(FIRST, SECOND).forEach { measure(it, dbfs = -20.0, peak = 0.5f) }
        database.trackReplayGainDao().save(FIRST, DATE_MODIFIED, measuredGain(FIRST), 0.5f, null, null)
        database.trackReplayGainDao().save(SECOND, DATE_MODIFIED, -7.5f, 0.98f, null, null)

        val own = state.describe(FIRST, LoudnessSource.TAGS)
        val foreign = state.describe(SECOND, LoudnessSource.TAGS)

        assertTrue(own?.measurementInTags == true)
        assertEquals(-20.0, own?.trackLufs ?: 0.0, TOLERANCE)
        assertFalse(foreign?.measurementInTags == true)
        assertNull(foreign?.trackLufs)
    }

    /** The album is whole now and its gain is missing from the file: writing again would still add it. */
    @Test
    fun `a measured track whose tags lack the album gain is not yet all in its tags`() = runTest {
        listOf(FIRST, SECOND).forEach { measure(it, dbfs = -20.0, peak = 0.5f) }
        database.trackReplayGainDao().save(FIRST, DATE_MODIFIED, measuredGain(FIRST), 0.5f, null, null)

        assertFalse(state.describe(FIRST, LoudnessSource.MEASUREMENT)?.measurementInTags == true)
    }

    @Test
    fun `switching the source tells the playing streams`() {
        state.useSource(LoudnessSource.MEASUREMENT)

        assertEquals(1, state.revision.value)
        assertEquals(LoudnessSource.MEASUREMENT, state.source)
    }

    @Test
    fun `a file with neither tags nor a measurement has nothing to show`() {
        assertNull(state.describe(FIRST))
    }

    private companion object {
        const val ALBUM_ID = 3L
        const val FIRST = 1L
        const val SECOND = 2L
        const val DATE_MODIFIED = 1_000L
        const val RATE = 48_000
        const val TOLERANCE = 0.1
        const val REFERENCE_LUFS = -18.0
    }
}
