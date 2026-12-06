package dev.loklifay.kitsu.service.playback

import android.app.Service
import android.content.Context
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.BluetoothPreferences
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.DeviceProfileDao
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.service.ActiveAudioOutput
import dev.loklifay.kitsu.domain.service.ActiveAudioOutput.Companion.isBluetooth
import dev.loklifay.kitsu.domain.service.ActiveAudioOutput.Companion.isHeadphoneOutput
import dev.loklifay.kitsu.domain.service.ActiveAudioOutput.Companion.readableAddress
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import dev.loklifay.kitsu.domain.service.DeviceProfileLimits
import dev.loklifay.kitsu.domain.service.OutputTemplate
import dev.loklifay.kitsu.domain.service.withTemplate
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Follows the audio output and headphones. Effects rebind from [Player.Listener.onAudioSessionIdChanged] (the id
 * resolves off-thread); outputs come from [AudioDeviceCallback] because Bluetooth broadcasts also fire for watches.
 */
@UnstableApi
@ServiceScoped
class AudioOutputController @Inject constructor(
    private val service: Service,
    private val audioEffectsService: AudioEffectsService,
    private val activeAudioOutput: ActiveAudioOutput,
    private val deviceProfileDao: DeviceProfileDao,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val trackParameters: TrackPlaybackParameters,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var host: PlaybackHost? = null
    private var exoPlayer: ExoPlayer? = null
    private var bluetoothPrefs = BluetoothPreferences()

    /** Set by the pause a disconnect caused; anything the user does to playback afterwards clears it. */
    private var pausedByDisconnect = false

    /** Which output's speed is already on the player, so the wheel in the player menu survives. */
    private var appliedSpeed: Pair<String, Int>? = null

    /** Null until registration has reported the outputs that were already there. */
    private var knownOutputs: Set<Int>? = null

    /** The pending resume, and the id of the output it waits on. */
    private var resumeJob: Job? = null
    private var resumingOutputId: Int? = null

    private val audioManager: AudioManager
        get() = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val sessionListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) = attachAudioSession(audioSessionId)
    }

    private val localPlayerListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            pausedByDisconnect = !playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
            if (!pausedByDisconnect) cancelResume()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState != Player.STATE_IDLE) return
            pausedByDisconnect = false
            cancelResume()
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            val outputs = addedDevices.filter { it.isHeadphoneOutput() }
            val known = knownOutputs
            knownOutputs = known.orEmpty() + outputs.map { it.id }
            // The registration call lists everything already connected; none of it just arrived.
            val arrived = known?.let { outputs.filter { it.id !in known } }.orEmpty()
            arrived.firstOrNull()?.let(::onOutputConnected)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            val gone = removedDevices.filter { it.isHeadphoneOutput() }
            if (gone.isEmpty()) return
            knownOutputs = knownOutputs.orEmpty() - gone.map { it.id }.toSet()
            if (gone.any { it.id == resumingOutputId }) cancelResume()
            followOutput(currentOutputAddress())
        }
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        exoPlayer = host.exoPlayer
        host.sessionPlayer.addListener(sessionListener)
        host.exoPlayer.addListener(localPlayerListener)
        host.exoPlayer.setHandleAudioBecomingNoisy(bluetoothPrefs.pauseOnDisconnect)
        attachAudioSession(host.exoPlayer.audioSessionId)

        scope.launch {
            userPreferencesRepository.bluetoothPreferences.collect { prefs ->
                bluetoothPrefs = prefs
                exoPlayer?.setHandleAudioBecomingNoisy(prefs.pauseOnDisconnect)
            }
        }
        scope.launch {
            audioEffectsService.activeOutput.collect { applyPlaybackSpeed(it.profile) }
        }

        audioManager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
    }

    override fun detach() {
        audioManager.unregisterAudioDeviceCallback(deviceCallback)
        cancelResume()
        knownOutputs = null
        pausedByDisconnect = false
        appliedSpeed = null
        host?.sessionPlayer?.removeListener(sessionListener)
        exoPlayer?.removeListener(localPlayerListener)
        host = null
        audioEffectsService.release()
        exoPlayer = null
    }

    private fun attachAudioSession(sessionId: Int) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET) return
        audioEffectsService.attachToSession(sessionId)
        followOutput(currentOutputAddress())
    }

    private fun onOutputConnected(device: AudioDeviceInfo) {
        val address = when {
            device.isBluetooth() -> device.readableAddress() ?: currentOutputAddress()
            device.type in ActiveAudioOutput.USB_TYPES -> AudioEffectsService.USB_ADDRESS
            else -> AudioEffectsService.WIRED_ADDRESS
        }
        followOutput(address)
        scope.launch { deviceProfileDao.updateLastConnected(address, System.currentTimeMillis()) }
        cancelResume()
        resumingOutputId = device.id
        resumeJob = scope.launch { resumeAfterConnect(address) }
    }

    private fun cancelResume() {
        resumeJob?.cancel()
        resumeJob = null
        resumingOutputId = null
    }

    /**
     * Selected at once, in callback order, so no later event can be overtaken by a stale one.
     * A first USB DAC gets its profile afterwards, and the selection follows the new row.
     */
    private fun followOutput(address: String) {
        audioEffectsService.selectOutput(address)
        if (address != AudioEffectsService.USB_ADDRESS) return
        scope.launch {
            if (deviceProfileDao.getProfileByAddress(address) != null) return@launch
            deviceProfileDao.insertIfAbsent(
                DeviceProfileEntity(name = "", deviceAddress = address, deviceType = USB_TYPE)
                    .withTemplate(OutputTemplate.USB_DAC),
            )
        }
    }

    /**
     * The output's A/V offset: negative rewinds to replay what it clips right after connecting, positive waits.
     * Every wait may outlive the reason to resume, so the conditions are checked again before touching the player.
     */
    private suspend fun resumeAfterConnect(address: String) {
        val player = exoPlayer ?: return
        if (!mayResume(player)) return
        val delayMs = bluetoothPrefs.resumeDelay.toLong()
        if (delayMs > 0) delay(delayMs)
        val offsetMs = deviceProfileDao.getProfileByAddress(address)?.bluetoothDelayMs ?: 0
        if (offsetMs > 0) delay(offsetMs.toLong())
        if (!mayResume(player)) return
        if (offsetMs < 0) player.seekTo((player.currentPosition + offsetMs).coerceAtLeast(0))
        player.play()
    }

    /** Past Media3's grace period the service is out of the foreground and a start would be refused. */
    private fun mayResume(player: ExoPlayer): Boolean = pausedByDisconnect &&
        player.mediaItemCount > 0 &&
        bluetoothPrefs.resumeOnConnect == RESUME_ON_CONNECT &&
        isInForeground()

    private fun isInForeground(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        (service.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) != 0

    /**
     * A configured output brings its own playback speed when it takes over or the number is edited.
     * An output with its profile off leaves the player's speed wheel alone.
     */
    private fun applyPlaybackSpeed(profile: DeviceProfileEntity?) {
        if (profile == null || !profile.isActive) {
            appliedSpeed = null
            return
        }
        // Media3 rejects a speed that is not positive, which would end this collector for good.
        val speed = profile.playbackSpeed.coerceIn(
            DeviceProfileLimits.MIN_SPEED_PERCENT,
            DeviceProfileLimits.MAX_SPEED_PERCENT,
        )
        val key = profile.deviceAddress to speed
        if (key == appliedSpeed) return
        if (trackParameters.setBaseSpeed(speed / PERCENT)) appliedSpeed = key
    }

    private fun currentOutputAddress(): String = activeAudioOutput.currentAddress()

    private companion object {
        /** `playbackSpeed` is stored in percent, the way the wheel in the player shows it. */
        const val PERCENT = 100f
        const val RESUME_ON_CONNECT = "resume"
        const val USB_TYPE = "usb"
    }
}
