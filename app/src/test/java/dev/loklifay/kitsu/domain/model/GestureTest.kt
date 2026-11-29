package dev.loklifay.kitsu.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A stored gesture setting only ever reads back as something that gesture can do. */
class GestureTest {

    @Test
    fun `a stored key reads back as its action`() {
        Gesture.entries.forEach { gesture ->
            gesture.choices.forEach { action -> assertEquals(action, gesture.actionFor(action.key)) }
        }
    }

    @Test
    fun `nothing stored means the gesture's default`() {
        assertEquals(GestureAction.NEXT, Gesture.SWIPE_LEFT.actionFor(null))
        assertEquals(GestureAction.SEEK_BACK, Gesture.DOUBLE_TAP_LEFT.actionFor(null))
    }

    /** Play/pause would need the accelerometer held through every pause. */
    @Test
    fun `an action the gesture does not offer falls back`() {
        assertEquals(GestureAction.NONE, Gesture.SHAKE.actionFor(GestureAction.PLAY_PAUSE.key))
        assertEquals(GestureAction.NEXT, Gesture.SHAKE.actionFor("teleport", fallback = GestureAction.NEXT))
    }

    @Test
    fun `every default is one of the gesture's own choices`() {
        Gesture.entries.forEach { assertTrue(it.default in it.choices, it.name) }
    }
}
