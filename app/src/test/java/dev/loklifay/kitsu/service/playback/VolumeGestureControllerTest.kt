package dev.loklifay.kitsu.service.playback

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioManager
import android.os.PowerManager
import androidx.media3.common.DeviceInfo
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.data.datastore.BluetoothPreferences
import dev.loklifay.kitsu.data.datastore.HeadsetButtonProfile
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.service.ActiveAudioOutput
import dev.loklifay.kitsu.domain.service.BluetoothOutput
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.InputEventLog
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.session.SessionCommandCoordinator
import dev.loklifay.kitsu.util.WallClock
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * A volume step names no source, so the controller must tell the headset's steps from the phone's own
 * keys, which arrive through the session, and ignore screen-on steps for a screen-off-only headset.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class VolumeGestureControllerTest {

    private val context = RuntimeEnvironment.getApplication()
    private val audioManager = spyk(context.getSystemService(AudioManager::class.java))
    private val powerManager = context.getSystemService(PowerManager::class.java)
    private val receivers = mutableListOf<BroadcastReceiver>()
    private val service = mockk<Service>(relaxed = true) {
        every { getSystemService(AudioManager::class.java) } returns audioManager
        every { getSystemService(PowerManager::class.java) } returns powerManager
        every { registerReceiver(capture(receivers), any(), any(), any(), any()) } returns null
        every { registerReceiver(capture(receivers), any(), any(), any()) } returns null
    }
    private val headset = BluetoothOutput(address = "AA:BB", name = "G435")
    private val activeOutput = mockk<ActiveAudioOutput> { every { bluetooth() } returns headset }
    private var now = 10_000L
    private val inputLog = InputEventLog(WallClock { now })
    private val sessionCommands = mockk<SessionCommandCoordinator>(relaxed = true)
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val exoPlayer = mockk<ExoPlayer>(relaxed = true) {
        every { availableCommands } returns Player.Commands.EMPTY
        every { deviceInfo } returns DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_LOCAL).build()
    }
    private val endlessPlayer = EndlessShufflePlayer(exoPlayer)
    private val bluetoothPreferences = MutableStateFlow(BluetoothPreferences())
    private val outputs = slot<AudioDeviceCallback>()

    private fun attach(profile: HeadsetButtonProfile): VolumeGestureController {
        bluetoothPreferences.value = BluetoothPreferences(headsetProfiles = mapOf(headset.address to profile))
        every { audioManager.registerAudioDeviceCallback(capture(outputs), any()) } returns Unit
        val preferences = mockk<UserPreferencesRepository> {
            every { bluetoothPreferences } returns this@VolumeGestureControllerTest.bluetoothPreferences
        }
        return VolumeGestureController(
            service = service,
            preferencesRepository = preferences,
            activeAudioOutput = activeOutput,
            inputEventLog = inputLog,
            sessionCommands = sessionCommands,
            clock = WallClock { now },
            scope = scope,
        ).also {
            it.attach(
                PlaybackHost(
                    exoPlayer = exoPlayer,
                    endlessPlayer = endlessPlayer,
                    sessionPlayer = endlessPlayer,
                    session = mockk<MediaLibrarySession>(relaxed = true),
                ),
            )
        }
    }

    private fun step(from: Int, to: Int) {
        now += STEP_GAP_MS
        receivers.first().onReceive(
            context,
            Intent("android.media.VOLUME_CHANGED_ACTION")
                .putExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", AudioManager.STREAM_MUSIC)
                .putExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", to)
                .putExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", from),
        )
    }

    private fun screenOff() = shadowOf(powerManager).turnScreenOn(false)

    private fun gestures(): HeadsetButtonProfile = HeadsetButtonProfile(name = headset.name, volumeGestures = true)

    @Test
    fun `two steps from the headset make a gesture`() {
        attach(gestures())

        step(8, 9)
        step(9, 10)
        scope.advanceUntilIdle()

        verify(exactly = 1) { sessionCommands.perform("next") }
    }

    @Test
    fun `a screen-off-only headset ignores steps made with the screen on`() {
        shadowOf(powerManager).turnScreenOn(true)
        attach(gestures().copy(volumeScreenOffOnly = true))

        step(8, 9)
        step(9, 10)
        scope.advanceUntilIdle()

        verify(exactly = 0) { sessionCommands.perform(any<String>()) }
    }

    @Test
    fun `a screen-off-only headset still works with the screen off`() {
        shadowOf(powerManager).turnScreenOn(false)
        attach(gestures().copy(volumeScreenOffOnly = true))

        step(8, 9)
        step(9, 10)
        scope.advanceUntilIdle()

        verify(exactly = 1) { sessionCommands.perform("next") }
    }

    @Test
    fun `headset keys only takes the phone keys through the session with the screen off`() {
        screenOff()
        attach(gestures().copy(volumeHeadsetOnly = true))

        assertEquals(DeviceInfo.PLAYBACK_TYPE_REMOTE, endlessPlayer.deviceInfo.playbackType)
    }

    @Test
    fun `with the screen on the session stays local, so the output switcher lists real outputs`() {
        attach(gestures().copy(volumeHeadsetOnly = true))

        assertEquals(DeviceInfo.PLAYBACK_TYPE_LOCAL, endlessPlayer.deviceInfo.playbackType)

        screenOff()
        receivers.last().onReceive(context, Intent(Intent.ACTION_SCREEN_OFF))
        assertEquals(DeviceInfo.PLAYBACK_TYPE_REMOTE, endlessPlayer.deviceInfo.playbackType)

        shadowOf(powerManager).turnScreenOn(true)
        receivers.last().onReceive(context, Intent(Intent.ACTION_SCREEN_ON))
        assertEquals(DeviceInfo.PLAYBACK_TYPE_LOCAL, endlessPlayer.deviceInfo.playbackType)
    }

    @Test
    fun `without it the session stays local playback`() {
        attach(gestures())

        assertEquals(DeviceInfo.PLAYBACK_TYPE_LOCAL, endlessPlayer.deviceInfo.playbackType)
    }

    @Test
    fun `steps the phone keys made are not the headset's`() {
        screenOff()
        attach(gestures().copy(volumeHeadsetOnly = true))

        endlessPlayer.increaseDeviceVolume(0)
        step(8, 9)
        endlessPlayer.increaseDeviceVolume(0)
        step(9, 10)
        scope.advanceUntilIdle()

        verify(exactly = 0) { sessionCommands.perform(any<String>()) }
    }

    @Test
    fun `a phone key changes the stream without raising a second volume panel`() {
        screenOff()
        attach(gestures().copy(volumeHeadsetOnly = true))

        endlessPlayer.increaseDeviceVolume(AudioManager.FLAG_SHOW_UI or AudioManager.FLAG_PLAY_SOUND)

        verify {
            audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_RAISE,
                AudioManager.FLAG_PLAY_SOUND,
            )
        }
    }

    @Test
    fun `detaching gives the keys back`() {
        screenOff()
        val controller = attach(gestures().copy(volumeHeadsetOnly = true))

        controller.detach()

        assertEquals(DeviceInfo.PLAYBACK_TYPE_LOCAL, endlessPlayer.deviceInfo.playbackType)
    }

    @Test
    fun `the reserve holds the resting volume off the top so a step there still broadcasts`() {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)

        attach(gestures())
        scope.advanceUntilIdle()

        assertEquals(max - 2, audioManager.getStreamVolume(AudioManager.STREAM_MUSIC))
    }

    @Test
    fun `with the reserve off full volume is left alone`() {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)

        attach(gestures().copy(volumeReserveEdges = false))
        scope.advanceUntilIdle()

        assertEquals(max, audioManager.getStreamVolume(AudioManager.STREAM_MUSIC))
    }

    @Test
    fun `with no downward gesture the bottom stays reachable`() {
        val min = audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, min, 0)

        attach(gestures().copy(volumeDownDownAction = "none", volumeMixedAction = "none"))
        scope.advanceUntilIdle()

        assertEquals(min, audioManager.getStreamVolume(AudioManager.STREAM_MUSIC))
    }

    @Test
    fun `a downward gesture reserves the bottom`() {
        val min = audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, min, 0)

        attach(gestures().copy(volumeUpUpAction = "none", volumeMixedAction = "none"))
        scope.advanceUntilIdle()

        assertEquals(min + 2, audioManager.getStreamVolume(AudioManager.STREAM_MUSIC))
    }

    @Test
    fun `up twice from the reserved ceiling still makes a gesture`() {
        val ceiling = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) - 2
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, ceiling, 0)
        attach(gestures())

        step(ceiling, ceiling + 1)
        step(ceiling + 1, ceiling + 2)
        scope.advanceUntilIdle()

        verify(exactly = 1) { sessionCommands.perform("next") }
    }

    @Test
    fun `up and down only reserves a single step at each end`() {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)

        attach(
            gestures().copy(
                volumeUpUpAction = "none",
                volumeDownDownAction = "none",
                volumeHoldUpAction = "none",
                volumeHoldDownAction = "none",
            ),
        )
        scope.advanceUntilIdle()

        assertEquals(max - 1, audioManager.getStreamVolume(AudioManager.STREAM_MUSIC))
    }

    @Test
    fun `a gesture begun on a headset that leaves is dropped`() {
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, RESTING_VOLUME, 0)
        attach(gestures())
        step(8, 9)
        step(9, 10)

        every { activeOutput.bluetooth() } returns null
        outputs.captured.onAudioDevicesRemoved(emptyArray())
        scope.advanceUntilIdle()

        verify(exactly = 0) { sessionCommands.perform(any<String>()) }
        verify(exactly = 0) { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 8, 0) }
    }

    @Test
    fun `a gesture of a screen-off-only headset is dropped when the screen comes on`() {
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, RESTING_VOLUME, 0)
        screenOff()
        attach(gestures().copy(volumeScreenOffOnly = true))
        step(8, 9)
        step(9, 10)

        shadowOf(powerManager).turnScreenOn(true)
        receivers.last().onReceive(context, Intent(Intent.ACTION_SCREEN_ON))
        scope.advanceUntilIdle()

        verify(exactly = 0) { sessionCommands.perform(any<String>()) }
        verify(exactly = 0) { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 8, 0) }
    }

    @Test
    fun `a gesture is dropped when its headset's gestures are switched off`() {
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, RESTING_VOLUME, 0)
        attach(gestures())
        step(8, 9)
        step(9, 10)

        bluetoothPreferences.value = BluetoothPreferences(
            headsetProfiles = mapOf(headset.address to gestures().copy(volumeGestures = false)),
        )
        scope.advanceUntilIdle()

        verify(exactly = 0) { sessionCommands.perform(any<String>()) }
        verify(exactly = 0) { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 8, 0) }
    }

    private companion object {
        const val STEP_GAP_MS = 120L

        /** Inside the reserve, so only a gesture's restore would set the volume. */
        const val RESTING_VOLUME = 10
    }
}
