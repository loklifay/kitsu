package dev.loklifay.kitsu.service.session

import android.app.Service
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.local.dao.TrackDao
import dev.loklifay.kitsu.data.local.entity.TrackEntity
import dev.loklifay.kitsu.util.Constants
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Android Auto plays a browse row through `onPlayFromMediaId`, and Media3 turns that into an item
 * carrying the media id alone. Queued as it came, the item would try to open a file called "42".
 */
@RunWith(RobolectricTestRunner::class)
class QueueItemsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val service = mockk<Service> {
        every { getString(any()) } answers { context.getString(firstArg()) }
    }
    private val trackDao = mockk<TrackDao> {
        coEvery { getTrackMap(any()) } coAnswers { callOriginal() }
        coEvery { getTracksIn(any()) } coAnswers { callOriginal() }
    }
    private val items = QueueItems(service, trackDao)

    private fun track(id: Long) = TrackEntity(
        id = id,
        title = "Track $id",
        artist = "Artist",
        albumId = 5,
        duration = 180_000L,
        filePath = "/music/$id.mp3",
        fileName = "$id.mp3",
        fileSize = 1_000L,
    )

    @Test
    fun `a bare library id is read back into a playable queue item`() = runTest {
        coEvery { trackDao.getTracksByIds(listOf(42L)) } returns listOf(track(42))

        val resolved = items.resolve(listOf(MediaItem.Builder().setMediaId("42").build())).single()

        assertEquals(Uri.fromFile(java.io.File("/music/42.mp3")), resolved.localConfiguration?.uri)
        assertEquals(5L, resolved.mediaMetadata.extras?.getLong(Constants.EXTRA_ALBUM_ID))
    }

    @Test
    fun `an item that already carries its uri is left alone`() = runTest {
        val complete = MediaItem.fromUri("file:///music/7.mp3")

        val resolved = items.resolve(listOf(complete))

        assertSame(complete, resolved.single())
        coVerify(exactly = 0) { trackDao.getTracksByIds(any()) }
    }

    @Test
    fun `an id with no row plays nothing`() = runTest {
        coEvery { trackDao.getTracksByIds(any()) } returns emptyList()

        assertTrue(items.resolve(listOf(MediaItem.Builder().setMediaId("albums/5").build())).isEmpty())
        assertTrue(items.resolve(listOf(MediaItem.Builder().setMediaId("99").build())).isEmpty())
    }
}
