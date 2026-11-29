package dev.loklifay.kitsu.ui.screens.player.components

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The vivid haze's copy of the cover is blurred on the CPU. Its edges reflect like the shader's
 * mirrored tiling, so a flat cover stays flat all the way to the border and nothing leaks in.
 */
class HazeTextureBlurTest {

    @Test
    fun `a flat colour stays flat, borders included`() {
        val flat = IntArray(SIZE * SIZE) { COLOR }

        assertTrue(boxBlur(flat, SIZE, SIZE, radius = 2).all { it == COLOR })
    }

    @Test
    fun `a bright dot spreads evenly to both sides`() {
        val dot = IntArray(SIZE * SIZE) { BLACK }
        val centre = SIZE / 2
        dot[centre * SIZE + centre] = WHITE

        val blurred = boxBlur(dot, SIZE, SIZE, radius = 1)

        val left = blurred[centre * SIZE + centre - 1]
        val right = blurred[centre * SIZE + centre + 1]
        val above = blurred[(centre - 1) * SIZE + centre]
        assertEquals(left, right)
        assertEquals(left, above)
        assertTrue(blue(left) > 0)
        assertEquals(0, blue(blurred[0]))
    }

    private fun blue(color: Int) = color and 0xFF

    private companion object {
        const val SIZE = 9
        const val COLOR = 0xFF3366CC.toInt()
        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
    }
}
