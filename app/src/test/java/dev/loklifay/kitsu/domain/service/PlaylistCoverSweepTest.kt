package dev.loklifay.kitsu.domain.service

import android.content.Context
import dev.loklifay.kitsu.data.local.dao.PlaylistDao
import dev.loklifay.kitsu.util.toArtworkUri
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A duplicated playlist points at its original's cover file, so a reset must not delete by the
 * playlist id in the file name: only a file no row references any more may go.
 */
@RunWith(RobolectricTestRunner::class)
class PlaylistCoverSweepTest {

    private val playlistDao = mockk<PlaylistDao>(relaxed = true)
    private lateinit var filesDir: File
    private lateinit var coverDir: File
    private lateinit var service: PlaylistCoverService

    @Before
    fun setUp() {
        filesDir = File.createTempFile("kitsu-covers", "").also {
            it.delete()
            it.mkdirs()
        }
        coverDir = File(filesDir, "playlist_covers").also { it.mkdirs() }
        val context = mockk<Context>(relaxed = true)
        every { context.filesDir } returns filesDir
        service = PlaylistCoverService(context, playlistDao)
    }

    @After
    fun tearDown() {
        filesDir.deleteRecursively()
    }

    @Test
    fun `resetting the original keeps the cover its duplicate still shows`() = runTest {
        val shared = coverFile("playlist_1_custom_1.jpg")
        coEvery { playlistDao.getAllCoverUris() } returns listOf(shared.toArtworkUri())

        service.resetCover(playlistId = 1)

        assertTrue(shared.exists())
    }

    @Test
    fun `a cover nobody points at goes with the reset`() = runTest {
        val orphan = coverFile("playlist_1_custom_1.jpg")
        coEvery { playlistDao.getAllCoverUris() } returns emptyList()

        service.resetCover(playlistId = 1)

        assertFalse(orphan.exists())
    }

    @Test
    fun `a file saved moments ago survives the sweep before its row is written`() = runTest {
        val fresh = coverFile("playlist_2_custom_2.jpg", ageMinutes = 0)
        coEvery { playlistDao.getAllCoverUris() } returns emptyList()

        service.deleteUnreferenced()

        assertTrue(fresh.exists())
    }

    @Test
    fun `a cover that is there and cannot be read is an error, not a missing cover`() = runTest {
        val cover = coverFile("playlist_1_custom_1.jpg")
        mockkStatic(FILE_READING)
        try {
            every { any<File>().readBytes() } throws IOException("EIO")

            assertThrows(IOException::class.java) { runBlocking { service.coverBytes(cover.toArtworkUri()) } }
        } finally {
            unmockkStatic(FILE_READING)
        }
        assertNull(service.coverBytes(File(coverDir, "gone.jpg").toArtworkUri()))
        assertNull(service.coverBytes(null))
    }

    private fun coverFile(name: String, ageMinutes: Long = 10): File = File(coverDir, name).apply {
        writeText("jpeg")
        setLastModified(System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(ageMinutes))
    }

    private companion object {
        const val FILE_READING = "kotlin.io.FilesKt__FileReadWriteKt"
    }
}
