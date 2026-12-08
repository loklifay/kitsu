package dev.loklifay.kitsu.util

import android.graphics.Bitmap
import android.graphics.Color
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * A wide cover loses its sides, not its middle, and the caller still owns the original. A decode is
 * bounded by the side its policy keeps and by a pixel budget, and every bitmap it makes is recycled.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BitmapsTest {

    @Test
    fun `a wide cover is cropped to its centre and left for the caller`() {
        val wide = Bitmap.createBitmap(30, 10, Bitmap.Config.ARGB_8888)
        wide.eraseColor(Color.BLUE)
        for (x in 10 until 20) for (y in 0 until 10) wide.setPixel(x, y, Color.RED)

        val square = wide.centreCroppedSquare(8)

        assertEquals(8, square.width)
        assertEquals(8, square.height)
        assertEquals(Color.RED, square.getPixel(0, 4))
        assertEquals(Color.RED, square.getPixel(7, 4))
        assertFalse(wide.isRecycled)
    }

    @Test
    fun `a fit decode is bounded by the longest side`() {
        assertEquals(32, sampleSizeFor(30_000, 1_000, 512, DecodePolicy.FIT))
        assertEquals(32, sampleSizeFor(1_000, 30_000, 512, DecodePolicy.FIT))
        assertEquals(4, sampleSizeFor(4_000, 4_000, 512, DecodePolicy.FIT))
    }

    @Test
    fun `a crop decode keeps the short side at the target`() {
        assertEquals(1, sampleSizeFor(3_000, 1_000, 512, DecodePolicy.CROP))
        assertEquals(1, sampleSizeFor(1_000, 3_000, 512, DecodePolicy.CROP))
        assertEquals(4, sampleSizeFor(4_000, 4_000, 512, DecodePolicy.CROP))
    }

    @Test
    fun `a crop of an extreme panorama gives up resolution to stay within the pixel budget`() {
        assertEquals(4, sampleSizeFor(30_000, 1_000, 512, DecodePolicy.CROP))
        assertEquals(4, sampleSizeFor(1_000, 30_000, 512, DecodePolicy.CROP))
    }

    @Test
    fun `a very wide picture decoded to fit comes out near the bound`() {
        val strip = Bitmap.createBitmap(8_000, 20, Bitmap.Config.ARGB_8888)
        val file = File.createTempFile("strip", ".png")
        file.outputStream().use { strip.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }

        val decoded = decodeSampledBitmap(file, 100, DecodePolicy.FIT)

        assertTrue(decoded != null && decoded.width in 100 until 200)
    }

    @Test
    fun `a failing encode still recycles the source and its scaled copy`() {
        val source = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
        var scaled: Bitmap? = null

        assertThrows(IOException::class.java) {
            source.useShaped(100, DecodePolicy.FIT) {
                scaled = it
                throw IOException("disk full")
            }
        }

        assertTrue(source.isRecycled)
        assertTrue(scaled?.isRecycled == true)
    }

    @Test
    fun `a picture that already fits is handed over intact and recycled once`() {
        val source = mockk<Bitmap>(relaxed = true) {
            every { width } returns 50
            every { height } returns 50
        }

        source.useShaped(100, DecodePolicy.FIT) { assertSame(source, it) }

        verify(exactly = 1) { source.recycle() }
    }

    private companion object {
        const val PNG_QUALITY = 100
    }
}
