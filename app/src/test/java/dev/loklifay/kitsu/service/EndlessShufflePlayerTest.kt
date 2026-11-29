package dev.loklifay.kitsu.service

import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Endless shuffle continues "next" past the queue end and "previous" past its head. The wrap must not
 * reshuffle from scratch, or "previous" right after it would not return to the track just played.
 */
class EndlessShufflePlayerTest {

    private val exoPlayer = mockk<ExoPlayer>(relaxed = true)
    private val timeline = mockk<Timeline>(relaxed = true)
    private val player = EndlessShufflePlayer(exoPlayer)

    @BeforeEach
    fun setUp() {
        player.endlessEnabled = true
        every { exoPlayer.shuffleModeEnabled } returns true
        every { exoPlayer.mediaItemCount } returns 5
        every { exoPlayer.currentMediaItemIndex } returns 3
        every { exoPlayer.currentTimeline } returns timeline
        every { exoPlayer.hasNextMediaItem() } returns true
        every { exoPlayer.hasPreviousMediaItem() } returns true
        every { exoPlayer.currentPosition } returns 1_000L
        every { exoPlayer.maxSeekToPreviousPosition } returns 3_000L
    }

    @Test
    fun `the track that ran out opens the new order and play moves on past it`() {
        every { exoPlayer.hasNextMediaItem() } returns false
        val order = slot<ShuffleOrder>()
        every { exoPlayer.setShuffleOrder(capture(order)) } returns Unit

        player.seekToNextMediaItem()

        assertEquals(3, order.captured.firstIndex)
        val following = order.captured.getNextIndex(3)
        assertNotEquals(3, following)
        verify(exactly = 1) { exoPlayer.seekToDefaultPosition(following) }
    }

    @Test
    fun `previous at the head of the order goes round to its tail`() {
        every { exoPlayer.hasPreviousMediaItem() } returns false
        every { timeline.getLastWindowIndex(true) } returns 4

        player.seekToPreviousMediaItem()

        verify(exactly = 1) { exoPlayer.seekToDefaultPosition(4) }
        verify(exactly = 0) { exoPlayer.seekToPreviousMediaItem() }
    }

    @Test
    fun `previous late in a track restarts it even at the head`() {
        every { exoPlayer.hasPreviousMediaItem() } returns false
        every { exoPlayer.currentPosition } returns 10_000L

        player.seekToPrevious()

        verify(exactly = 1) { exoPlayer.seekToPrevious() }
        verify(exactly = 0) { exoPlayer.seekToDefaultPosition(any<Int>()) }
    }

    /** A controller drops a seek it believes has nowhere to go, so the command has to be advertised. */
    @Test
    fun `previous is offered at the head only while endless shuffle is on`() {
        every { exoPlayer.hasPreviousMediaItem() } returns false
        every { exoPlayer.isCommandAvailable(any()) } returns false

        assertTrue(player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))

        player.endlessEnabled = false
        assertFalse(player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
    }

    /** The step is the rewind setting, so every controller (notification, car, gesture) seeks the same. */
    @Test
    fun `seeking back steps by the setting and stops at the start`() {
        player.seekBackIncrementMs = 30_000L

        player.seekBack()

        verify(exactly = 1) { exoPlayer.seekTo(0L) }
    }

    @Test
    fun `seeking forward stops at the end of the track`() {
        every { exoPlayer.duration } returns 20_000L
        player.seekForwardIncrementMs = 30_000L

        player.seekForward()

        verify(exactly = 1) { exoPlayer.seekTo(20_000L) }
    }

    /** The player's own volume belongs to its owner, which mixes the request with the duck and the fade. */
    @Test
    fun `a controller's volume is handed to the owner`() {
        var requested = -1f
        player.volumeRequests = { requested = it }

        player.volume = 0.4f

        assertEquals(0.4f, requested)
        assertEquals(0.4f, player.volume)
        verify(exactly = 0) { exoPlayer.volume = any() }
    }

    private val phoneKeys = object : RemoteVolume {
        val adjusted = mutableListOf<Pair<Int, Int>>()
        override val minVolume = 0
        override val maxVolume = 15
        override val volume = 7
        override val muted = false
        override fun adjust(direction: Int, flags: Int) {
            adjusted += direction to flags
        }
        override fun set(volume: Int, flags: Int) = Unit
        override fun setMuted(muted: Boolean, flags: Int) = Unit
    }

    /** The platform session takes the phone's keys only from remote playback it may adjust. */
    @Test
    fun `taking the volume keys presents remote playback with adjustable volume`() {
        val listener = mockk<Player.Listener>(relaxed = true)
        player.addListener(listener)
        every { exoPlayer.availableCommands } returns Player.Commands.EMPTY

        player.remoteVolume = phoneKeys

        assertEquals(DeviceInfo.PLAYBACK_TYPE_REMOTE, player.deviceInfo.playbackType)
        assertEquals(15, player.deviceInfo.maxVolume)
        assertEquals(7, player.deviceVolume)
        assertTrue(player.isCommandAvailable(Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS))
        verify { listener.onDeviceInfoChanged(match { it.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE }) }
        verify { listener.onEvents(player, any()) }
    }

    @Test
    fun `a volume key while remote goes to the phone keys, not to the player`() {
        every { exoPlayer.availableCommands } returns Player.Commands.EMPTY
        player.remoteVolume = phoneKeys

        player.increaseDeviceVolume(C.VOLUME_FLAG_SHOW_UI)
        player.decreaseDeviceVolume(0)

        assertEquals(listOf(1 to C.VOLUME_FLAG_SHOW_UI, -1 to 0), phoneKeys.adjusted)
        verify(exactly = 0) { exoPlayer.increaseDeviceVolume(any()) }
    }

    @Test
    fun `letting the keys go restores the player's own device`() {
        every { exoPlayer.availableCommands } returns Player.Commands.EMPTY
        every { exoPlayer.deviceInfo } returns DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_LOCAL).build()
        player.remoteVolume = phoneKeys

        player.remoteVolume = null
        player.increaseDeviceVolume(0)

        assertEquals(DeviceInfo.PLAYBACK_TYPE_LOCAL, player.deviceInfo.playbackType)
        verify(exactly = 1) { exoPlayer.increaseDeviceVolume(0) }
        assertFalse(player.isCommandAvailable(Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS))
    }
}
