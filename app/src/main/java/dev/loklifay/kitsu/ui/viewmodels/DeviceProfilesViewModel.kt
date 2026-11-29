package dev.loklifay.kitsu.ui.viewmodels

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.loklifay.kitsu.data.local.dao.DeviceProfileDao
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import dev.loklifay.kitsu.domain.service.DeviceProfileSeed
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The per-output audio profiles: one row per speaker, wired output or paired Bluetooth device. */
@HiltViewModel
class DeviceProfilesViewModel @Inject constructor(
    private val deviceProfileDao: DeviceProfileDao,
    private val profileSeed: DeviceProfileSeed,
    @param:ApplicationContext private val context: Context,
) : ViewModel() {

    val deviceProfiles: StateFlow<List<DeviceProfileEntity>> =
        deviceProfileDao.getAllProfiles()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), emptyList())

    private val outputRereads = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Followed live while the screen shows it; null only until the first reading. */
    val currentOutput: StateFlow<CurrentOutput?> = merge(outputChanges(), outputRereads)
        .map { audioManager.currentOutput() }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), null)

    private val audioManager: AudioManager
        get() = context.getSystemService(AudioManager::class.java)

    /** A granted permission changes what can be read with no output change. */
    fun rereadOutput() {
        outputRereads.tryEmit(Unit)
    }

    /** Stores a profile under the device's real MAC, the key connections are matched on. */
    fun addDeviceProfile(name: String, address: String) {
        viewModelScope.launch { insertIfAbsent(name, address) }
    }

    /** Names the profile before the equalizer opens it, which creates a missing one nameless. */
    fun openProfile(name: String, address: String, onReady: () -> Unit) {
        viewModelScope.launch {
            insertIfAbsent(name, address)
            onReady()
        }
    }

    fun deleteDeviceProfile(id: Long) {
        viewModelScope.launch {
            deviceProfileDao.deleteById(id)
        }
    }

    private suspend fun insertIfAbsent(name: String, address: String) = profileSeed.ensure(address, name)

    // Registering the callback replays the current outputs, so the first reading needs no trigger.
    private fun outputChanges(): Flow<Unit> = callbackFlow {
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                trySend(Unit)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                trySend(Unit)
            }
        }
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        awaitClose { audioManager.unregisterAudioDeviceCallback(callback) }
    }

    private companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5000L
    }
}
