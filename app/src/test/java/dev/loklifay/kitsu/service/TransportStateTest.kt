package dev.loklifay.kitsu.service

import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The notification, the widgets and the tile draw what a press of their toggle will do. While a
 * stream still buffers nothing plays, yet the press pauses, so they must show pause.
 */
class TransportStateTest {

    private fun player(playWhenReady: Boolean, state: Int) = mockk<Player>(relaxed = true) {
        every { this@mockk.playWhenReady } returns playWhenReady
        every { playbackState } returns state
        every { playbackSuppressionReason } returns Player.PLAYBACK_SUPPRESSION_REASON_NONE
        every { isPlaying } returns false
        every { isCommandAvailable(any()) } returns true
    }

    @Test
    fun `a player buffering towards play shows pause, though nothing plays yet`() {
        assertTrue(player(playWhenReady = true, state = Player.STATE_BUFFERING).showsPause())
    }

    @Test
    fun `a paused player shows play`() {
        assertFalse(player(playWhenReady = false, state = Player.STATE_READY).showsPause())
    }

    @Test
    fun `an ended queue shows play`() {
        assertFalse(player(playWhenReady = true, state = Player.STATE_ENDED).showsPause())
    }
}
