package dev.loklifay.kitsu.service.playback

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import dagger.hilt.android.scopes.ServiceScoped
import dev.loklifay.kitsu.data.datastore.BluetoothPreferences
import dev.loklifay.kitsu.data.datastore.HeadsetButtonProfile
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.datastore.buttonSettingsFor
import dev.loklifay.kitsu.domain.model.GestureAction
import dev.loklifay.kitsu.domain.service.ActiveAudioOutput
import dev.loklifay.kitsu.service.InputEventLog
import dev.loklifay.kitsu.service.InputSource
import dev.loklifay.kitsu.service.PlaybackComponent
import dev.loklifay.kitsu.service.PlaybackHost
import dev.loklifay.kitsu.service.RemoteVolume
import dev.loklifay.kitsu.service.session.SessionCommandCoordinator
import dev.loklifay.kitsu.util.WallClock
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Media keys for a headset that has none (Logitech G435): its ＋/− arrive only as volume steps, which become gestures
 * and are undone. "Reserve edges" keeps the resting volume off the ends: a step at the limit broadcasts nothing.
 */
@UnstableApi
@ServiceScoped
class VolumeGestureController @Inject constructor(
    private val service: Service,
    private val preferencesRepository: UserPreferencesRepository,
    private val activeAudioOutput: ActiveAudioOutput,
    private val inputEventLog: InputEventLog,
    private val sessionCommands: SessionCommandCoordinator,
    private val clock: WallClock,
    private val scope: CoroutineScope,
) : PlaybackComponent {

    private var host: PlaybackHost? = null
    private var preferences = BluetoothPreferences()
    private var preferencesJob: Job? = null
    private var finishJob: Job? = null
    private val run = VolumeStepRun()

    /** The headset the run in progress belongs to. */
    private var runAddress: String? = null
    private var lastStepMs: Long? = null

    /** The level the controller itself just set; the one broadcast reporting it back is its own echo. */
    private var expectedEcho: Int? = null

    private val audioManager: AudioManager
        get() = service.getSystemService(AudioManager::class.java)

    private val powerManager: PowerManager
        get() = service.getSystemService(PowerManager::class.java)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getIntExtra(EXTRA_STREAM_TYPE, -1) != AudioManager.STREAM_MUSIC) return
            host?.endlessPlayer?.notifyDeviceVolumeChanged()
            val volume = intent.getIntExtra(EXTRA_VOLUME, -1)
            val previous = intent.getIntExtra(EXTRA_PREVIOUS_VOLUME, -1)
            if (volume < 0 || previous < 0 || volume == previous) return
            onStep(volume, previous)
        }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = updateInterception()
    }

    private val outputs = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = updateInterception()

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = updateInterception()
    }

    /**
     * The phone's volume keys while the session poses as remote. The system already shows the session's
     * volume row (`MediaSessionRecord.adjustVolume`), so [AudioManager.FLAG_SHOW_UI] would add a second one.
     */
    private val phoneKeys = object : RemoteVolume {
        override val minVolume: Int
            get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC)
            } else {
                0
            }
        override val maxVolume: Int get() = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        override val volume: Int get() = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        override val muted: Boolean get() = audioManager.isStreamMute(AudioManager.STREAM_MUSIC)

        override fun adjust(direction: Int, flags: Int) {
            inputEventLog.recordPhoneVolumeKey(if (direction > 0) "VOLUME_UP" else "VOLUME_DOWN")
            val adjustment = if (direction > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, adjustment, flags.withoutUi())
        }

        override fun set(volume: Int, flags: Int) {
            inputEventLog.recordPhoneVolumeKey("VOLUME $volume")
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, flags.withoutUi())
        }

        override fun setMuted(muted: Boolean, flags: Int) {
            inputEventLog.recordPhoneVolumeKey(if (muted) "MUTE" else "UNMUTE")
            val adjustment = if (muted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, adjustment, flags.withoutUi())
        }
    }

    override fun attach(host: PlaybackHost) {
        this.host = host
        preferencesJob = scope.launch {
            preferencesRepository.bluetoothPreferences.collect {
                preferences = it
                updateInterception()
            }
        }
        ContextCompat.registerReceiver(
            service,
            receiver,
            IntentFilter(VOLUME_CHANGED_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        audioManager.registerAudioDeviceCallback(outputs, null)
        ContextCompat.registerReceiver(
            service,
            screen,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun detach() {
        audioManager.unregisterAudioDeviceCallback(outputs)
        service.unregisterReceiver(receiver)
        service.unregisterReceiver(screen)
        host?.endlessPlayer?.remoteVolume = null
        host = null
        preferencesJob?.cancel()
        discardRun()
    }

    /**
     * Only with the screen off: a remote session makes the output switcher show a single "casting device"
     * (`MediaRouter2Manager` matches a remote session against remote routes only).
     */
    private fun updateInterception() {
        val player = host?.endlessPlayer ?: return
        if (run.inProgress && runProfile() == null) discardRun()
        val profile = activeAudioOutput.bluetooth()?.address?.let(preferences.headsetProfiles::get)
        val wanted = profile?.volumeGestures == true && profile.volumeHeadsetOnly && !powerManager.isInteractive
        player.remoteVolume = if (wanted) phoneKeys else null
        enforceReserve(profile)
    }

    private fun onStep(volume: Int, previous: Int) {
        if (volume == expectedEcho) {
            expectedEcho = null
            return
        }
        val now = clock.nowMs()
        val arrow = if (volume > previous) "↑" else "↓"
        val gap = lastStepMs?.let { " +${now - it} ms" }.orEmpty()
        lastStepMs = now
        val step = "$arrow $previous → $volume$gap"
        if (inputEventLog.sawLocalVolumeKeyWithin(LOCAL_KEY_GRACE_MS)) {
            inputEventLog.record(InputSource.VOLUME, step, "phone key")
            return
        }
        val output = activeAudioOutput.bluetooth()
        val profile = output?.address?.let(preferences.headsetProfiles::get)
        if (profile?.volumeGestures == true && profile.volumeScreenOffOnly && powerManager.isInteractive) {
            inputEventLog.record(InputSource.VOLUME, step, "screen on")
            return
        }
        inputEventLog.record(InputSource.VOLUME, step, output?.name.orEmpty())
        if (profile?.volumeGestures != true) return

        run.onStep(direction = volume - previous, previous = previous, atMs = now)
        runAddress = output.address
        val clickWindowMs = preferences.buttonSettingsFor(output.address).clickWindowMs.toLong()
        val waitMs = if (profile.hasHoldAction()) maxOf(clickWindowMs, VolumeStepRun.HOLD_SETTLE_MS) else clickWindowMs
        finishJob?.cancel()
        finishJob = scope.launch {
            delay(waitMs)
            finishRun()
        }
    }

    /** The run's headset profile while it is still the output and its gestures still apply; null otherwise. */
    private fun runProfile(): HeadsetButtonProfile? {
        val address = runAddress?.takeIf { it == activeAudioOutput.bluetooth()?.address } ?: return null
        return preferences.headsetProfiles[address]?.takeIf {
            it.volumeGestures && !(it.volumeScreenOffOnly && powerManager.isInteractive)
        }
    }

    /** No restore and no action: the steps may have moved another output's volume by now. */
    private fun discardRun() {
        finishJob?.cancel()
        finishJob = null
        run.finish()
        runAddress = null
        expectedEcho = null
    }

    private fun finishRun() {
        val profile = runProfile() ?: return discardRun()
        runAddress = null
        val volumeBefore = run.volumeBefore
        val gesture = run.finish(
            holdUp = profile.volumeHoldUpAction != ACTION_NONE,
            holdDown = profile.volumeHoldDownAction != ACTION_NONE,
        )
        if (gesture == null) {
            enforceReserve(profile)
            return
        }
        val target = reserveRange(profile)?.let { volumeBefore.coerceIn(it.first, it.last) } ?: volumeBefore
        if (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) != target) {
            expectedEcho = target
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }
        val action = when (gesture) {
            VolumeGesture.UP_UP -> profile.volumeUpUpAction
            VolumeGesture.DOWN_DOWN -> profile.volumeDownDownAction
            VolumeGesture.MIXED -> profile.volumeMixedAction
            VolumeGesture.HOLD_UP -> profile.volumeHoldUpAction
            VolumeGesture.HOLD_DOWN -> profile.volumeHoldDownAction
        }
        inputEventLog.record(InputSource.VOLUME, "GESTURE ${gesture.name}", action)
        sessionCommands.perform(action)
    }

    /**
     * Keeps the resting volume within [reserveRange] so a step at an end still broadcasts. Runs when a
     * change settles, never mid-run; its own correction comes back as the [expectedEcho] step.
     */
    private fun enforceReserve(profile: HeadsetButtonProfile?) {
        if (profile == null || run.inProgress) return
        val range = reserveRange(profile) ?: return
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val clamped = current.coerceIn(range.first, range.last)
        if (clamped == current) return
        expectedEcho = clamped
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0)
        inputEventLog.record(InputSource.VOLUME, "RESERVE $current → $clamped", profile.name)
    }

    /**
     * The band the resting volume is held in, or null. Only an end a gesture uses is kept clear, so a
     * headset with no down gesture can still be silenced.
     */
    private fun reserveRange(profile: HeadsetButtonProfile): IntRange? {
        if (!profile.volumeGestures || !profile.volumeReserveEdges) return null
        if (profile.volumeScreenOffOnly && powerManager.isInteractive) return null
        val top = topReserve(profile)
        val bottom = bottomReserve(profile)
        if (top == 0 && bottom == 0) return null
        val min = phoneKeys.minVolume
        val ceil = (phoneKeys.maxVolume - top).coerceAtLeast(min)
        val floor = (min + bottom).coerceAtMost(ceil)
        return floor..ceil
    }

    private fun topReserve(profile: HeadsetButtonProfile): Int = when {
        profile.volumeUpUpAction != ACTION_NONE || profile.volumeHoldUpAction != ACTION_NONE -> CLICK_RESERVE
        profile.volumeMixedAction != ACTION_NONE -> MIXED_RESERVE
        else -> 0
    }

    private fun bottomReserve(profile: HeadsetButtonProfile): Int = when {
        profile.volumeDownDownAction != ACTION_NONE || profile.volumeHoldDownAction != ACTION_NONE -> CLICK_RESERVE
        profile.volumeMixedAction != ACTION_NONE -> MIXED_RESERVE
        else -> 0
    }

    private fun HeadsetButtonProfile.hasHoldAction(): Boolean =
        volumeHoldUpAction != ACTION_NONE || volumeHoldDownAction != ACTION_NONE

    companion object {
        private val ACTION_NONE = GestureAction.NONE.key

        // Steps kept clear of an end: two for a double-press, one for the single step of ＋−.
        private const val CLICK_RESERVE = 2
        private const val MIXED_RESERVE = 1

        // Hidden in AudioManager (@hide / @SystemApi), sent to any registered receiver.
        private const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        private const val EXTRA_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        private const val EXTRA_VOLUME = "android.media.EXTRA_VOLUME_STREAM_VALUE"
        private const val EXTRA_PREVIOUS_VOLUME = "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE"

        private const val LOCAL_KEY_GRACE_MS = 300L
    }
}

private fun Int.withoutUi(): Int = this and AudioManager.FLAG_SHOW_UI.inv()
