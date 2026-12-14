package dev.loklifay.kitsu.service

import android.service.quicksettings.Tile
import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlaybackTileTest {

    @Test
    fun `with nothing loaded the next tile still takes taps`() {
        assertEquals(Tile.STATE_INACTIVE, nextTileState(null))
        assertEquals(Tile.STATE_INACTIVE, nextTileState(player(itemCount = 0, canSkip = false)))
    }

    @Test
    fun `the last track leaves the next tile unavailable`() {
        assertEquals(Tile.STATE_UNAVAILABLE, nextTileState(player(itemCount = 3, canSkip = false)))
        assertEquals(Tile.STATE_INACTIVE, nextTileState(player(itemCount = 3, canSkip = true)))
    }

    private fun player(itemCount: Int, canSkip: Boolean) = mockk<Player> {
        every { mediaItemCount } returns itemCount
        every { isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT) } returns canSkip
    }
}
