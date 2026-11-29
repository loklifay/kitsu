package dev.loklifay.kitsu.ui.components.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * A glyph that replaced a Material icon is shrunk to that icon's size about the centre of its box,
 * and its line must still come out 2 units wide on screen, or it would read fainter than the rest.
 */
class LucideGlyphTest {

    private val outline = ImageVector.Builder(
        name = "play",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M5,3L19,12L5,21Z"),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
    ).build()

    @Test
    fun `the glyph is scaled about the centre of its box`() {
        val group = outline.rebuilt(filled = false, scale = 0.5f).root.single() as VectorGroup

        assertEquals(0.5f, group.scaleX)
        assertEquals(0.5f, group.scaleY)
        assertEquals(12f, group.pivotX)
        assertEquals(12f, group.pivotY)
    }

    @Test
    fun `the stroke keeps its width on screen`() {
        val path = onlyPath(outline.rebuilt(filled = false, scale = 0.5f))

        assertEquals(4f, path.strokeLineWidth)
    }

    @Test
    fun `an outline stays unfilled and a filled glyph gets a fill`() {
        assertNull(onlyPath(outline.rebuilt(filled = false, scale = 1f)).fill)
        assertEquals(SolidColor(Color.Black), onlyPath(outline.rebuilt(filled = true, scale = 1f)).fill)
    }

    @Test
    fun `filled, a closed shape drops its stroke and an open line keeps it`() {
        val skip = ImageVector.Builder(
            name = "skip",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).addPath(
            pathData = addPathNodes("M21,4v16"),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
        ).addPath(
            pathData = addPathNodes("M3,4L16,12L3,20Z"),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
        ).build()

        val (line, triangle) = (skip.rebuilt(filled = true, scale = 0.5f).root.single() as VectorGroup)
            .map { it as VectorPath }

        assertEquals(SolidColor(Color.Black), line.stroke)
        assertEquals(4f, line.strokeLineWidth)
        assertNull(triangle.stroke)
        assertNull(onlyPath(outline.rebuilt(filled = true, scale = 1f)).stroke)
    }

    private fun onlyPath(vector: ImageVector): VectorPath = (vector.root.single() as VectorGroup).single() as VectorPath
}
