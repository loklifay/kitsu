package dev.loklifay.kitsu.domain.service

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Reading the address needs `BLUETOOTH_CONNECT`. */
data class BluetoothOutput(val address: String, val name: String)

/**
 * The output playing now; the equalizer profile and per-headset button settings follow it.
 * An AVRCP `KeyEvent` carries no device address, so this is the only way to tell which headset pressed.
 */
@Singleton
class ActiveAudioOutput @Inject constructor(@param:ApplicationContext private val context: Context) {

    private val audioManager: AudioManager
        get() = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun bluetooth(): BluetoothOutput? = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .firstOrNull { it.isBluetooth() }
        ?.let { device -> device.readableAddress()?.let { BluetoothOutput(it, device.productName.toString()) } }

    fun currentAddress(): String {
        bluetooth()?.let { return it.address }
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return when {
            outputs.any { it.type in USB_TYPES } -> AudioEffectsService.USB_ADDRESS
            outputs.any { it.type in WIRED_TYPES } -> AudioEffectsService.WIRED_ADDRESS
            else -> AudioEffectsService.SPEAKER_ADDRESS
        }
    }

    companion object {
        /** USB headsets share the wired-headphone profile. */
        val WIRED_TYPES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
        )

        /** A USB DAC is an output of its own, where the pure output mode applies. */
        val USB_TYPES = setOf(
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY,
        )

        // SCO is excluded: it is the call path and comes and goes with every call.
        private val BLUETOOTH_MEDIA_TYPES = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
        )

        fun AudioDeviceInfo.isBluetooth(): Boolean = type in BLUETOOTH_MEDIA_TYPES

        fun AudioDeviceInfo.isHeadphoneOutput(): Boolean =
            isSink && (isBluetooth() || type in WIRED_TYPES || type in USB_TYPES)

        // Readable only with BLUETOOTH_CONNECT and from API 28; null falls back to the speaker profile.
        fun AudioDeviceInfo.readableAddress(): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
            return try {
                address.takeIf { it.isNotEmpty() }
            } catch (_: SecurityException) {
                null
            }
        }
    }
}
