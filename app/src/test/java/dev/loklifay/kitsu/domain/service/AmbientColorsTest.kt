package dev.loklifay.kitsu.domain.service

import androidx.compose.ui.graphics.Color
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The ambient shader blends a fixed number of colours, so the choice always returns exactly that
 * many, and should spend them on colours the eye can tell apart, most common first.
 */
class AmbientColorsTest {

    @Test
    fun `the most common colours come first`() {
        val colors = ambientColors(
            listOf(
                AmbientSwatch(RED, population = 10),
                AmbientSwatch(GREEN, population = 300),
                AmbientSwatch(BLUE, population = 50),
            ),
        )

        assertEquals(listOf(Color(GREEN), Color(BLUE), Color(RED)), colors.take(3))
    }

    @Test
    fun `a near duplicate does not take a slot`() {
        val colors = ambientColors(
            listOf(
                AmbientSwatch(RED, population = 300),
                AmbientSwatch(NEAR_RED, population = 200),
                AmbientSwatch(BLUE, population = 100),
            ),
        )

        assertEquals(listOf(Color(RED), Color(BLUE)), colors.distinct())
    }

    @Test
    fun `too few colours are repeated up to the count the shader takes`() {
        val colors = ambientColors(listOf(AmbientSwatch(RED, 1), AmbientSwatch(BLUE, 2)))

        assertEquals(ArtworkColors.AMBIENT_COLOR_COUNT, colors.size)
        assertEquals(listOf(Color(BLUE), Color(RED), Color(BLUE), Color(RED), Color(BLUE)), colors)
    }

    @Test
    fun `more colours than slots keeps only the most common`() {
        val swatches = List(8) { index ->
            AmbientSwatch(0xFF000000.toInt() or (index * 36 shl 16) or (255 - index * 36 shl 8), population = index)
        }

        val colors = ambientColors(swatches)

        assertEquals(swatches.sortedByDescending { it.population }.take(5).map { Color(it.rgb) }, colors)
    }

    @Test
    fun `an artwork without swatches falls back to the default haze`() {
        assertEquals(ArtworkColors.DEFAULT.ambient, ambientColors(emptyList()))
    }

    private companion object {
        const val RED = 0xFFC03020.toInt()
        const val NEAR_RED = 0xFFC83828.toInt()
        const val GREEN = 0xFF30A050.toInt()
        const val BLUE = 0xFF2040B0.toInt()
    }
}
