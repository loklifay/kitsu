package dev.loklifay.kitsu.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.first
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
    private val publisher = WidgetPublisher(context, mockk(relaxed = true), mockk(relaxed = true))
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

    private suspend fun widgetState() = prefsToState(context.widgetDataStore.data.first())

    private fun coverUri(name: String): String {
        val file = File(context.filesDir, name)
        val bitmap = Bitmap.createBitmap(COVER_SIZE, COVER_SIZE, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
        return Uri.fromFile(file).toString()
    }

    private companion object {
        const val COVER_SIZE = 32
        const val PNG_QUALITY = 100
    }
}
