package dev.loklifay.kitsu.data.local.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.KitsuDatabase
import dev.loklifay.kitsu.data.local.entity.AlbumEntity
import dev.loklifay.kitsu.data.local.entity.TrackEntity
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

/** Tags are trusted first: a file known to carry them is never measured, one whose tags were never read might be. */
@RunWith(RobolectricTestRunner::class)
class TrackLoudnessQueryTest {

    private lateinit var databaseFile: File
    private lateinit var database: KitsuDatabase
    private val dao get() = database.trackLoudnessDao()

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        databaseFile = File.createTempFile("kitsu-loudness", ".db").also { it.delete() }
        database = Room.databaseBuilder(context, KitsuDatabase::class.java, databaseFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        database.albumDao().insert(AlbumEntity(id = ALBUM_ID, name = "Meteora", artist = "Linkin Park"))
        listOf(TAGGED, UNREAD, UNTAGGED, HIDDEN).forEach { database.trackDao().insert(track(it)) }
        database.trackReplayGainDao().save(TAGGED, 1_000L, -7.5f, 0.98f, null, null)
        database.trackReplayGainDao().save(UNTAGGED, 1_000L, null, null, null, null)
    }

    @After
    fun tearDown() {
        database.close()
        databaseFile.delete()
    }

    private fun track(id: Long, dateModified: Long = 1_000L) = TrackEntity(
        id = id,
        title = "Track $id",
        artist = "Linkin Park",
        album = "Meteora",
        albumId = ALBUM_ID,
        trackNumber = id.toInt(),
        duration = 185_000L,
        filePath = pathOf(id),
        fileName = "$id.mp3",
        fileSize = 1024L,
        dateModified = dateModified,
        isHidden = id == HIDDEN,
    )

    private fun pathOf(id: Long) = "/music/$id.mp3"

    @Test
    fun `tracks without tags and tracks never read wait, tagged and hidden ones do not`() = runTest {
        assertEquals(listOf(UNREAD, UNTAGGED), dao.pending(includeTagged = false).map { it.trackId })
    }

    @Test
    fun `a measured track stops waiting until its file changes`() = runTest {
        dao.save(UNTAGGED, 1_000L, pathOf(UNTAGGED), -14.0, 0.9f, byteArrayOf(1))

        assertEquals(listOf(UNREAD), dao.pending(includeTagged = false).map { it.trackId })

        database.trackDao().update(track(UNTAGGED, dateModified = 2_000L))

        assertEquals(listOf(UNREAD, UNTAGGED), dao.pending(includeTagged = false).map { it.trackId })
        assertNull(dao.track(UNTAGGED))
    }

    @Test
    fun `a measurement of an older version of the file is not written`() = runTest {
        database.trackDao().update(track(UNTAGGED, dateModified = 2_000L))

        dao.save(UNTAGGED, 1_000L, pathOf(UNTAGGED), -14.0, 0.9f, byteArrayOf(1))

        assertNull(dao.track(UNTAGGED))
    }

    @Test
    fun `a measurement of the file the track has since left is not written`() = runTest {
        database.trackDao().moveFile(UNTAGGED, File("/music/renamed.mp3"), folderId = null)

        dao.save(UNTAGGED, 1_000L, pathOf(UNTAGGED), -14.0, 0.9f, byteArrayOf(1))

        assertNull(dao.track(UNTAGGED))
        assertEquals(listOf(UNREAD, UNTAGGED), dao.pending(includeTagged = false).map { it.trackId })
    }

    @Test
    fun `the album lists every visible track with what is known about it`() = runTest {
        dao.save(UNTAGGED, 1_000L, pathOf(UNTAGGED), -14.0, 0.9f, byteArrayOf(1, 2))

        val rows = dao.albumTracks(ALBUM_ID)

        assertEquals(3, rows.size)
        assertEquals(1, rows.count { it.tagged })
        val measured = rows.single { it.measured }
        assertFalse(measured.tagged)
        assertEquals(0.9f, measured.peak)
        assertTrue(byteArrayOf(1, 2).contentEquals(measured.histogram))
    }

    @Test
    fun `coverage counts measured tracks and those not yet known to be tagged`() = runTest {
        dao.save(UNTAGGED, 1_000L, pathOf(UNTAGGED), -14.0, 0.9f, byteArrayOf(1))

        assertEquals(LoudnessCoverage(measured = 1, waiting = 1), dao.observeCoverage(includeTagged = false).first())
    }

    /** Decoded but silent or undecodable: done, but nothing to level by. */
    @Test
    fun `a track measured to nothing is done without counting as measured`() = runTest {
        dao.save(UNTAGGED, 1_000L, pathOf(UNTAGGED), null, null, null)

        assertEquals(listOf(UNREAD), dao.pending(includeTagged = false).map { it.trackId })
        assertEquals(LoudnessCoverage(measured = 0, waiting = 1), dao.observeCoverage(includeTagged = false).first())
    }

    @Test
    fun `with the measurement trusted first every visible track waits, tagged or not`() = runTest {
        assertEquals(listOf(TAGGED, UNREAD, UNTAGGED), dao.pending(includeTagged = true).map { it.trackId })
        assertEquals(LoudnessCoverage(measured = 0, waiting = 3), dao.observeCoverage(includeTagged = true).first())
    }

    @Test
    fun `write targets are the measured tracks with the gains their tags hold`() = runTest {
        dao.save(TAGGED, 1_000L, pathOf(TAGGED), -14.0, 0.9f, byteArrayOf(1))
        dao.save(UNTAGGED, 1_000L, pathOf(UNTAGGED), null, null, null)

        val target = dao.writeTargets(listOf(TAGGED, UNREAD, UNTAGGED)).single()

        assertEquals(TAGGED, target.trackId)
        assertEquals(-7.5f, target.tagTrackGainDb)
        assertTrue(target.tagged)
        assertEquals(listOf(TAGGED), dao.allWriteTargets().map { it.trackId })
    }

    /** Kitsu's own tag write moves the row and its measurement together; nothing is decoded again. */
    @Test
    fun `a restamped track keeps its measurement`() = runTest {
        dao.save(UNTAGGED, 1_000L, pathOf(UNTAGGED), -14.0, 0.9f, byteArrayOf(1))

        assertEquals(1, database.trackDao().restamp(UNTAGGED, from = 1_000L, to = 2_000L))
        dao.carryOver(UNTAGGED, from = 1_000L, to = 2_000L)

        assertEquals(-14.0, dao.track(UNTAGGED)?.integratedLufs)
        assertEquals(listOf(UNREAD), dao.pending(includeTagged = false).map { it.trackId })
    }

    @Test
    fun `a row that changed meanwhile is not restamped`() = runTest {
        database.trackDao().update(track(UNTAGGED, dateModified = 3_000L))

        assertEquals(0, database.trackDao().restamp(UNTAGGED, from = 1_000L, to = 2_000L))
        assertEquals(3_000L, database.trackDao().getTrackById(UNTAGGED)?.dateModified)
    }

    private companion object {
        const val ALBUM_ID = 7L
        const val TAGGED = 1L
        const val UNREAD = 2L
        const val UNTAGGED = 3L
        const val HIDDEN = 4L
    }
}
