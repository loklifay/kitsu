package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.data.datastore.UserPreferencesRepository
import dev.loklifay.kitsu.data.local.dao.DeviceProfileDao
import dev.loklifay.kitsu.data.local.entity.DeviceProfileEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Makes an output's profile the one way, whoever asks first. A new profile inherits the app-wide A/V offset
 * and is off: adding it must not change how anything sounds.
 */
@Singleton
class DeviceProfileSeed @Inject constructor(
    private val profiles: DeviceProfileDao,
    private val preferences: UserPreferencesRepository,
) {

    /** Two callers at once make one row; an existing profile is never touched. */
    suspend fun ensure(address: String, name: String = "") {
        if (profiles.getProfileByAddress(address) != null) return
        profiles.insertIfAbsent(
            DeviceProfileEntity(
                name = name,
                deviceAddress = address,
                deviceType = typeOf(address),
                bluetoothDelayMs = preferences.bluetoothPreferences.first().bluetoothAudioDelay,
                isActive = false,
            ),
        )
    }

    internal companion object {
        fun typeOf(address: String) = when (address) {
            AudioEffectsService.SPEAKER_ADDRESS -> "speaker"
            AudioEffectsService.WIRED_ADDRESS -> "wired"
            AudioEffectsService.USB_ADDRESS -> "usb"
            else -> "bluetooth"
        }
    }
}
