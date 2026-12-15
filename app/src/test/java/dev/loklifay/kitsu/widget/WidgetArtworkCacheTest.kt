package dev.loklifay.kitsu.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.loklifay.kitsu.data.datastore.AppearancePreferences
import dev.loklifay.kitsu.data.datastore.ThemePreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.model.PlaybackState
import dev.loklifay.kitsu.domain.model.Track
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Widgets key their decoded cover on the URI the file holds, which must change only with the file itself. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetArtworkCacheTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val preferences = mockk<UserPreferencesRepository> {
        every { appearancePreferences } returns flowOf(AppearancePreferences())
        every { themePreferences } returns flowOf(ThemePreferences())
    }
    private val publisher = WidgetPublisher(context, preferences, mockk(relaxed = true))
    private val artFile = File(context.filesDir, WIDGET_ARTWORK_FILE)

    @Before
    fun setUp() = runTest {
        publisher.clear()
    }

    @Test
    fun `a written cover is named by the state once its file is in place`() = runTest {
        val cover = coverUri("first.png")

        publisher.cacheArtworkForWidget(cover)

        assertTrue(artFile.exists())
        assertEquals(cover, widgetState().artworkFileUri)
    }

    @Test
    fun `a cover that cannot be decoded leaves neither the old file nor its name`() = runTest {
        publisher.cacheArtworkForWidget(coverUri("first.png"))
        val broken = File(context.filesDir, "broken.png").apply { writeText("not an image") }

        publisher.cacheArtworkForWidget(Uri.fromFile(broken).toString())

        assertFalse(artFile.exists())
        assertEquals("", widgetState().artworkFileUri)
    }

    @Test
    fun `a new cover changes the name the widgets reload on`() = runTest {
        publisher.cacheArtworkForWidget(coverUri("first.png"))
        val second = coverUri("second.png")

        publisher.cacheArtworkForWidget(second)

        assertEquals(second, widgetState().artworkFileUri)
    }

    @Test
    fun `a widget added after a track changed with none placed gets that track's cover`() = runTest {
        publisher.cacheArtworkForWidget(coverUri("first.png"))
        val second = coverUri("second.png", Color.BLUE)
        publisher.publish(PlaybackState(currentTrack = trackWith(second)), "", "")

        publisher.prepareForNewWidgets()

        assertEquals(second, widgetState().artworkFileUri)
        assertTrue(isBlue(centreOf(artFile)))
    }

    @Test
    fun `a cover already in place is not decoded again after a restart`() = runTest {
        val cover = coverUri("first.png")
        publisher.cacheArtworkForWidget(cover)
        publisher.publish(PlaybackState(currentTrack = trackWith(cover)), "", "")
        coverUri("marker.png", Color.BLUE)
        File(context.filesDir, "marker.png").copyTo(artFile, overwrite = true)

        WidgetPublisher(context, preferences, mockk(relaxed = true)).prepareForNewWidgets()

        assertTrue(isBlue(centreOf(artFile)))
    }

    @Test
    fun `after a restart a track without a cover clears the one left on disk`() = runTest {
        publisher.cacheArtworkForWidget(coverUri("first.png"))

        WidgetPublisher(context, preferences, mockk(relaxed = true)).cacheArtworkForWidget(null)

        assertFalse(artFile.exists())
        assertEquals("", widgetState().artworkFileUri)
    }

    @Test
    fun `after a restart the same cover is taken from disk`() = runTest {
        val cover = coverUri("first.png")
        publisher.cacheArtworkForWidget(cover)
        coverUri("first.png", Color.BLUE)

        WidgetPublisher(context, preferences, mockk(relaxed = true)).cacheArtworkForWidget(cover)

        assertFalse(isBlue(centreOf(artFile)))
        assertEquals(cover, widgetState().artworkFileUri)
    }

    private suspend fun widgetState() = prefsToState(context.widgetDataStore.data.first())

    private fun trackWith(artworkUri: String) = Track(
        title = "Track",
        artist = "Artist",
        duration = 0L,
        filePath = "/music/track.mp3",
        fileName = "track.mp3",
        fileSize = 0L,
        artworkUri = artworkUri,
    )

    private fun centreOf(file: File): Int {
        val bitmap = BitmapFactory.decodeFile(file.path)
        return bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
    }

    private fun isBlue(color: Int) = Color.blue(color) > COLOR_FLOOR && Color.red(color) < COLOR_CEILING

    private fun coverUri(name: String, color: Int = Color.RED): String {
        val file = File(context.filesDir, name)
        val bitmap = Bitmap.createBitmap(COVER_SIZE, COVER_SIZE, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
        return Uri.fromFile(file).toString()
    }

    private companion object {
        const val COVER_SIZE = 32
        const val PNG_QUALITY = 100
        const val COLOR_FLOOR = 200
        const val COLOR_CEILING = 50
    }
}
