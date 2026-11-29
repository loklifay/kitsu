package dev.loklifay.kitsu.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Content on the accent is chosen by contrast (white on the dark theme's yellow would be 1.19:1), and
 * the high-contrast setting moves the accent until the pair reaches 4.5:1.
 */
class AccentContrastTest {

    @Test
    fun `a light accent takes black and a deep one white`() {
        assertEquals(Color.Black, contentColorOn(AccentColor.YELLOW.dark))
        assertEquals(Color.Black, contentColorOn(AccentColor.CYAN.dark))
        assertEquals(Color.White, contentColorOn(AccentColor.BLUE.light))
        assertEquals(Color.Black, contentColorOn(AccentColor.NEUTRAL.dark))
        assertEquals(Color.White, contentColorOn(AccentColor.NEUTRAL.light))
    }

    @Test
    fun `every preset reads at least 3 to 1 with its content colour`() {
        for (accent in AccentColor.entries) {
            for (color in listOf(accent.light, accent.dark)) {
                val ratio = contrastRatio(color, contentColorOn(color))
                assertTrue(ratio >= 3f, "$accent $color: $ratio")
            }
        }
    }

    @Test
    fun `high contrast moves every accent, custom hues included, to 4,5 to 1`() {
        val customs = (0..350 step 10).flatMap { hue -> AccentColor.fromHue(hue.toFloat(), contrast = 100).toList() }
        for (color in AccentColor.entries.flatMap { listOf(it.light, it.dark) } + customs) {
            val content = contentColorOn(color)
            val ratio = contrastRatio(color.withContrastAgainst(content), content)
            assertTrue(ratio >= HIGH_CONTRAST_RATIO, "$color: $ratio")
        }
    }

    @Test
    fun `an accent that already reads well is left as it is`() {
        val blue = AccentColor.BLUE.light

        assertEquals(blue, blue.withContrastAgainst(Color.White))
    }
}
