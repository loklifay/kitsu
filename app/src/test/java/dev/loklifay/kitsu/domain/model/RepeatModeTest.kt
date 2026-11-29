package dev.loklifay.kitsu.domain.model

import androidx.media3.common.Player
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The repeat cycle shared by the player screen, the widget and the keyboard shortcut. */
class RepeatModeTest {

    @Test
    fun `repeat cycles off, all, one and back`() {
        assertEquals(Player.REPEAT_MODE_ALL, RepeatMode.cycleMedia3RepeatMode(Player.REPEAT_MODE_OFF))
        assertEquals(Player.REPEAT_MODE_ONE, RepeatMode.cycleMedia3RepeatMode(Player.REPEAT_MODE_ALL))
        assertEquals(Player.REPEAT_MODE_OFF, RepeatMode.cycleMedia3RepeatMode(Player.REPEAT_MODE_ONE))
    }
}
