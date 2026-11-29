package dev.loklifay.kitsu.widget

import dev.loklifay.kitsu.domain.model.RepeatMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Widgets carry the repeat mode as the enum's name in flat Glance preferences, so renaming a constant
 * on either side would leave the button lit in every mode.
 */
class WidgetModeStateTest {

    @Test
    fun `every repeat mode round-trips through the widget state`() {
        for (mode in RepeatMode.entries) {
            val state = WidgetPlaybackState(repeatMode = mode.name)

            assertEquals(mode == RepeatMode.OFF, state.repeatIsOff, "repeatIsOff for $mode")
            assertEquals(mode == RepeatMode.ONE, state.repeatIsOne, "repeatIsOne for $mode")
        }
    }

    @Test
    fun `a widget that was never written reads as repeat off`() {
        val state = WidgetPlaybackState()

        assertTrue(state.repeatIsOff)
        assertFalse(state.repeatIsOne)
    }
}
