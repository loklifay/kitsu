package dev.loklifay.kitsu.service.playback

import android.app.Service
import android.content.Context
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import dev.loklifay.kitsu.data.datastore.BluetoothPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.DeviceProfileDao
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.service.ActiveAudioOutput
import dev.loklifay.kitsu.domain.service.ActiveProfile
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import dev.loklifay.kitsu.service.EndlessShufflePlayer
import dev.loklifay.kitsu.service.PlaybackHost
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * "Resume when headphones connect" ignores Bluetooth broadcasts (watches and car kits send them too),
 * and a later pause clears its flag so playback cannot start hours after the headphones came off.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AudioOutputControllerTest {

    private val audioManager = mockk<AudioManager>(relaxed = true)
    private val service = mockk<Service>(relaxed = true) {
        every { getSystemService(Context.AUDIO_SERVICE) } returns audioManager
        every { foregroundServiceType } returns ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
    }
    private val exoPlayer = mockk<ExoPlayer>(relaxed = true)
    private val localListener = slot<Player.Listener>()
    private val deviceCallback = slot<AudioDeviceCallback>()
    private val activeOutput = MutableStateFlow(ActiveProfile())
    private val bluetoothPreferences = MutableStateFlow(BluetoothPreferences())
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val profileDao = mockk<DeviceProfileDao>(relaxed = true)
    private val audioEffects = mockk<AudioEffectsService>(relaxed = true) {
        every { activeOutput } returns this@AudioOutputControllerTest.activeOutput
    }

    @Before
    fun setUp() {
        every { exoPlayer.addListener(capture(localListener)) } returns Unit
        every { exoPlayer.mediaItemCount } returns 3
        every { audioManager.registerAudioDeviceCallback(capture(deviceCallback), any()) } returns Unit
        every { audioManager.getDevices(any()) } returns emptyArray()
    }

    private val trackParameters = mockk<TrackPlaybackParameters> {
        // PlaybackParameters refuses a speed that is not positive.
        every { setBaseSpeed(any()) } answers {
            require(firstArg<Float>() > 0f)
            true
        }
    }

    private fun attach(prefs: BluetoothPreferences = BluetoothPreferences(), profile: DeviceProfileEntity? = null) {
        bluetoothPreferences.value = prefs
        val preferences = mockk<UserPreferencesRepository> {
            every { bluetoothPreferences } returns this@AudioOutputControllerTest.bluetoothPreferences
        }
        activeOutput.value = ActiveProfile(profile = profile)
        AudioOutputController(
            service = service,
            audioEffectsService = audioEffects,
            activeAudioOutput = ActiveAudioOutput(service),
            deviceProfileDao = profileDao,
            userPreferencesRepository = preferences,
            trackParameters = trackParameters,
            scope = scope,
        ).attach(
            PlaybackHost(
                exoPlayer = exoPlayer,
                endlessPlayer = mockk<EndlessShufflePlayer>(relaxed = true),
                sessionPlayer = mockk<Player>(relaxed = true),
                session = mockk<MediaLibrarySession>(relaxed = true),
            ),
        )
    }

    private fun output(type: Int, id: Int) = mockk<AudioDeviceInfo> {
        every { this@mockk.type } returns type
        every { this@mockk.id } returns id
        every { isSink } returns true
        every { address } returns "00:11:22:33:44:55"
    }

    private fun connectionsSoFar(vararg devices: AudioDeviceInfo) =
        deviceCallback.captured.onAudioDevicesAdded(arrayOf(*devices))

    private fun connect(device: AudioDeviceInfo) = deviceCallback.captured.onAudioDevicesAdded(arrayOf(device))

    private fun headphonesPulledOut() = localListener.captured.onPlayWhenReadyChanged(
        false,
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY,
    )

    @Test
    fun `headphones that come back after pausing playback resume it`() {
        attach()
        connectionsSoFar()
        headphonesPulledOut()

        connect(output(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, id = 7))

        verify(exactly = 1) { exoPlayer.play() }
    }

    /** Registration reports every output already there; none of them just arrived. */
    @Test
    fun `outputs present at registration resume nothing`() {
        attach()
        headphonesPulledOut()

        connectionsSoFar(output(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, id = 7))

        verify(exactly = 0) { exoPlayer.play() }
    }

    @Test
    fun `the call path of a headset resumes nothing`() {
        attach()
        connectionsSoFar()
        headphonesPulledOut()

        connect(output(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, id = 8))

        verify(exactly = 0) { exoPlayer.play() }
    }

    @Test
    fun `a pause the user made after the disconnect is kept`() {
        attach()
        connectionsSoFar()
        headphonesPulledOut()
        localListener.captured.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        localListener.captured.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)

        connect(output(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, id = 9))

        verify(exactly = 0) { exoPlayer.play() }
    }

    /** Android 12+ refuses a background start to a service that has already left the foreground. */
    @Test
    fun `a service out of the foreground does not try to resume`() {
        every { service.foregroundServiceType } returns 0
        attach()
        connectionsSoFar()
        headphonesPulledOut()

        connect(output(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, id = 7))

        verify(exactly = 0) { exoPlayer.play() }
    }

    @Test
    fun `pausing when headphones are pulled out follows the setting`() {
        attach(BluetoothPreferences(pauseOnDisconnect = false))

        verify { exoPlayer.setHandleAudioBecomingNoisy(false) }
    }

    @Test
    fun `an output's speed becomes the base speed, not the player's current one`() {
        attach(profile = DeviceProfileEntity(name = "Buds", deviceAddress = "00:11:22:33:44:55", playbackSpeed = 150))

        verify(exactly = 1) { trackParameters.setBaseSpeed(1.5f) }
        verify(exactly = 0) { exoPlayer.setPlaybackSpeed(any()) }
    }

    @Test
    fun `an output that takes over again brings its speed back`() {
        val buds = DeviceProfileEntity(name = "Buds", deviceAddress = "00:11:22:33:44:55", playbackSpeed = 150)
        attach(profile = buds)

        activeOutput.value = ActiveProfile()
        activeOutput.value = ActiveProfile(profile = buds)

        verify(exactly = 2) { trackParameters.setBaseSpeed(1.5f) }
    }

    /** The speed wheel in the player must survive an equalizer edit on the same output. */
    @Test
    fun `editing another field of the active output leaves the speed alone`() {
        val buds = DeviceProfileEntity(name = "Buds", deviceAddress = "00:11:22:33:44:55", playbackSpeed = 150)
        attach(profile = buds)

        activeOutput.value = ActiveProfile(profile = buds.copy(eqPreset = "Rock"))

        verify(exactly = 1) { trackParameters.setBaseSpeed(1.5f) }
    }

    @Test
    fun `a stored speed of zero does not stop later speeds from applying`() {
        val buds = DeviceProfileEntity(name = "Buds", deviceAddress = "00:11:22:33:44:55", playbackSpeed = 0)
        attach(profile = buds)

        activeOutput.value = ActiveProfile(profile = buds.copy(playbackSpeed = 150))

        verify(exactly = 1) { trackParameters.setBaseSpeed(1.5f) }
    }

    /** The connection's own bookkeeping may finish after the headphones are gone again. */
    @Test
    fun `headphones that leave while their connection is still being recorded stay deselected`() {
        val recorded = CompletableDeferred<Unit>()
        coEvery { profileDao.updateLastConnected(any(), any()) } coAnswers { recorded.await() }
        attach()
        connectionsSoFar()
        val buds = output(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, id = 7)
        connect(buds)

        deviceCallback.captured.onAudioDevicesRemoved(arrayOf(buds))
        recorded.complete(Unit)

        verifyOrder {
            audioEffects.selectOutput(BUDS_ADDRESS)
            audioEffects.selectOutput(AudioEffectsService.SPEAKER_ADDRESS)
        }
        verify(exactly = 1) { audioEffects.selectOutput(BUDS_ADDRESS) }
    }

    @Test
    fun `headphones that leave again while the resume waits do not start the speaker`() {
        attach(BluetoothPreferences(resumeDelay = RESUME_DELAY_MS))
        connectionsSoFar()
        headphonesPulledOut()
        val buds = output(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, id = 7)

        connect(buds)
        deviceCallback.captured.onAudioDevicesRemoved(arrayOf(buds))
        scope.advanceUntilIdle()

        verify(exactly = 0) { exoPlayer.play() }
    }

    @Test
    fun `a track the user starts while the resume waits is not rewound by the output's offset`() {
        coEvery { profileDao.getProfileByAddress(BUDS_ADDRESS) } returns
            DeviceProfileEntity(name = "Buds", deviceAddress = BUDS_ADDRESS, bluetoothDelayMs = -300)
        attach(BluetoothPreferences(resumeDelay = RESUME_DELAY_MS))
        connectionsSoFar()
        headphonesPulledOut()

        connect(output(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, id = 7))
        localListener.captured.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        scope.advanceUntilIdle()

        verify(exactly = 0) { exoPlayer.seekTo(any<Long>()) }
    }

    @Test
    fun `an output's offset rewinds the resume only while its profile is on`() {
        every { exoPlayer.currentPosition } returns 60_000L
        val buds = DeviceProfileEntity(name = "Buds", deviceAddress = BUDS_ADDRESS, bluetoothDelayMs = -300)
        coEvery { profileDao.getProfileByAddress(BUDS_ADDRESS) } returns buds.copy(isActive = false) andThen buds
        attach()
        connectionsSoFar()

        headphonesPulledOut()
        connect(output(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, id = 7))
        verify(exactly = 1) { exoPlayer.play() }
        verify(exactly = 0) { exoPlayer.seekTo(any<Long>()) }

        headphonesPulledOut()
        connect(output(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, id = 8))
        verify(exactly = 1) { exoPlayer.seekTo(59_700L) }
    }

    @Test
    fun `turning the resume off while it waits keeps playback paused`() {
        attach(BluetoothPreferences(resumeDelay = RESUME_DELAY_MS))
        connectionsSoFar()
        headphonesPulledOut()

        connect(output(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, id = 7))
        bluetoothPreferences.value = BluetoothPreferences(resumeOnConnect = "never", resumeDelay = RESUME_DELAY_MS)
        scope.advanceUntilIdle()

        verify(exactly = 0) { exoPlayer.play() }
    }

    private companion object {
        const val BUDS_ADDRESS = "00:11:22:33:44:55"
        const val RESUME_DELAY_MS = 2_000
    }
}
