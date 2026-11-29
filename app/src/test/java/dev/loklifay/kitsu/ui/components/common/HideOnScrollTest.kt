package dev.loklifay.kitsu.ui.components.common

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The library's floating search row: it leaves with a scroll down and comes back at the top of the
 * list however the list got there, a jump from the alphabet rail included.
 */
class HideOnScrollTest {

    private fun HideOnScroll.drag(deltaY: Float) {
        connection.onPreScroll(Offset(0f, deltaY), NestedScrollSource.UserInput)
    }

    @Test
    fun `a scroll down hides the header and a scroll up brings it back`() {
        val header = HideOnScroll()
        header.atTop = false

        header.drag(-20f)
        assertFalse(header.visible)

        header.drag(20f)
        assertTrue(header.visible)
    }

    @Test
    fun `reaching the top without a gesture shows the header`() {
        val header = HideOnScroll()
        header.atTop = false
        header.drag(-20f)

        header.atTop = true

        assertTrue(header.visible)
    }
}
