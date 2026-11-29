package dev.loklifay.kitsu.util

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** A wide cover loses its sides, not its middle, and the caller still owns the original. */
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
}
