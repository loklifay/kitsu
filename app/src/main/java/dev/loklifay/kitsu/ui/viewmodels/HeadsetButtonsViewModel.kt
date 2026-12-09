package dev.loklifay.kitsu.ui.viewmodels

import android.view.KeyEvent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.loklifay.kitsu.data.datastore.HeadsetButtonProfile
import dev.loklifay.kitsu.data.datastore.PreferenceKeys
import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.domain.service.ActiveAudioOutput
import dev.loklifay.kitsu.domain.service.BluetoothOutput
import dev.loklifay.kitsu.service.HeadsetKeyMonitor
import dev.loklifay.kitsu.service.playback.VolumeGesture
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Compatibility-mode values for all headsets or one; a press traces only to a Bluetooth address. */
@HiltViewModel
class HeadsetButtonsViewModel @Inject constructor(
    private val monitor: HeadsetKeyMonitor,
    private val preferencesRepository: UserPreferencesRepository,
    private val activeAudioOutput: ActiveAudioOutput,
) : ViewModel() {

    val recording: StateFlow<Boolean> = monitor.recording

    private val _connected = MutableStateFlow<BluetoothOutput?>(null)

    /** The Bluetooth output playing when the screen last looked, null without one or without permission. */
    val connected: StateFlow<BluetoothOutput?> = _connected.asStateFlow()

    private val _target = MutableStateFlow<String?>(null)

    /** Whose values the screen edits: a headset's address, or null for all headsets. */
    val target: StateFlow<String?> = _target.asStateFlow()

    private var recordingJob: Job? = null

    /** Looks at the current output again, and edits that headset's values if it already has its own. */
    fun refreshConnected() {
        viewModelScope.launch {
            val output = activeAudioOutput.bluetooth()
            _connected.value = output
            val profiles = preferencesRepository.bluetoothPreferences.first().headsetProfiles
            if (output != null && output.address in profiles) _target.value = output.address
        }
    }

    fun selectTarget(address: String?) {
        _target.value = address
    }

    fun startRecording() {
        recordingJob?.cancel()
        val address = _target.value
        recordingJob = viewModelScope.launch {
            val keyCode = withTimeoutOrNull(RECORDING_TIMEOUT_MS) {
                monitor.recorded.onSubscription { monitor.startRecording() }.first()
            }
            monitor.stopRecording()
            if (keyCode != null) setKeys(address, recordedKeys(keyCode))
        }
    }

    fun cancelRecording() {
        recordingJob?.cancel()
        monitor.stopRecording()
    }

    fun forgetRecordedKey() = setKeys(_target.value, emptySet())

    fun setClickWindow(ms: Int) {
        val address = _target.value
        viewModelScope.launch {
            if (address == null) {
                preferencesRepository.updatePreference(PreferenceKeys.EXPERIMENTAL_CLICK_WINDOW, ms)
            } else {
                updateProfile(address) { it.copy(clickWindowMs = ms) }
            }
        }
    }

    fun setLongPress(ms: Int) {
        val address = _target.value
        viewModelScope.launch {
            if (address == null) {
                preferencesRepository.updatePreference(PreferenceKeys.HEADSET_LONG_PRESS_MS, ms)
            } else {
                updateProfile(address) { it.copy(longPressMs = ms) }
            }
        }
    }

    /** A volume step names no headset, so these values belong to the connected one. */
    fun setVolumeGestures(enabled: Boolean) {
        val address = _connected.value?.address ?: return
        viewModelScope.launch { updateProfile(address) { it.copy(volumeGestures = enabled) } }
    }

    fun setVolumeAction(gesture: VolumeGesture, action: String) {
        val address = _connected.value?.address ?: return
        viewModelScope.launch {
            updateProfile(address) { profile ->
                when (gesture) {
                    VolumeGesture.UP_UP -> profile.copy(volumeUpUpAction = action)
                    VolumeGesture.DOWN_DOWN -> profile.copy(volumeDownDownAction = action)
                    VolumeGesture.MIXED -> profile.copy(volumeMixedAction = action)
                    VolumeGesture.HOLD_UP -> profile.copy(volumeHoldUpAction = action)
                    VolumeGesture.HOLD_DOWN -> profile.copy(volumeHoldDownAction = action)
                }
            }
        }
    }

    fun setVolumeHeadsetOnly(enabled: Boolean) {
        val address = _connected.value?.address ?: return
        viewModelScope.launch { updateProfile(address) { it.copy(volumeHeadsetOnly = enabled) } }
    }

    fun setVolumeScreenOffOnly(enabled: Boolean) {
        val address = _connected.value?.address ?: return
        viewModelScope.launch { updateProfile(address) { it.copy(volumeScreenOffOnly = enabled) } }
    }

    fun setVolumeReserveEdges(enabled: Boolean) {
        val address = _connected.value?.address ?: return
        viewModelScope.launch { updateProfile(address) { it.copy(volumeReserveEdges = enabled) } }
    }

    /** Drops the headset's own values in favour of the general ones. */
    fun resetTarget() {
        val address = _target.value ?: return
        viewModelScope.launch { preferencesRepository.updateHeadsetProfiles { it - address } }
    }

    override fun onCleared() {
        monitor.stopRecording()
    }

    private fun setKeys(address: String?, keys: Set<Int>) {
        viewModelScope.launch {
            if (address == null) {
                preferencesRepository.updatePreference(PreferenceKeys.HEADSET_BUTTON_KEYS, keys.joinToString(","))
            } else {
                updateProfile(address) { it.copy(keys = keys) }
            }
        }
    }

    private suspend fun updateProfile(address: String, change: (HeadsetButtonProfile) -> HeadsetButtonProfile) {
        val name = _connected.value?.takeIf { it.address == address }?.name ?: address
        preferencesRepository.updateHeadsetProfiles { profiles ->
            profiles + (address to change(profiles[address] ?: HeadsetButtonProfile(name = name)))
        }
    }

    companion object {
        /** How long a recording waits for a key; the screen counts it down. */
        const val RECORDING_TIMEOUT_MS = 15_000L
    }
}

/** A headset that toggles over AVRCP sends PLAY and PAUSE by turns, so recording one claims both. */
internal fun recordedKeys(keyCode: Int): Set<Int> = when (keyCode) {
    KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE ->
        setOf(KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE)

    else -> setOf(keyCode)
}
