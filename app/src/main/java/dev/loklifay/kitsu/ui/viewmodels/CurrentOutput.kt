package dev.loklifay.kitsu.ui.viewmodels

import android.media.AudioDeviceInfo
import android.media.AudioManager
import dev.loklifay.kitsu.domain.service.ActiveAudioOutput
import dev.loklifay.kitsu.domain.service.ActiveAudioOutput.Companion.isBluetooth
import dev.loklifay.kitsu.domain.service.ActiveAudioOutput.Companion.readableAddress
import dev.loklifay.kitsu.domain.service.AudioEffectsService

enum class OutputKind { SPEAKER, WIRED, USB, BLUETOOTH, LE_AUDIO }

/**
 * The output sound goes to now. [profileAddress] is the key of its equalizer profile; null for a Bluetooth
 * device when the nearby-devices permission is not granted.
 */
data class CurrentOutput(val kind: OutputKind, val name: String?, val profileAddress: String?)

/** Same precedence as [ActiveAudioOutput.currentAddress]: Bluetooth, then USB, then wired, then the speaker. */
internal fun AudioManager.currentOutput(): CurrentOutput {
    val outputs = getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    outputs.firstOrNull { it.isBluetooth() }?.let { device ->
        val kind = if (device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) OutputKind.BLUETOOTH else OutputKind.LE_AUDIO
        return CurrentOutput(
            kind = kind,
            name = device.productName?.toString()?.takeIf { it.isNotBlank() },
            profileAddress = device.readableAddress(),
        )
    }
    outputs.firstOrNull { it.type in ActiveAudioOutput.USB_TYPES }?.let { device ->
        val name = device.productName?.toString()?.takeIf { it.isNotBlank() }
        return CurrentOutput(OutputKind.USB, name = name, profileAddress = AudioEffectsService.USB_ADDRESS)
    }
    outputs.firstOrNull { it.type in ActiveAudioOutput.WIRED_TYPES }?.let { device ->
        val kind = if (device.type == AudioDeviceInfo.TYPE_USB_HEADSET) OutputKind.USB else OutputKind.WIRED
        return CurrentOutput(kind, name = null, profileAddress = AudioEffectsService.WIRED_ADDRESS)
    }
    return CurrentOutput(OutputKind.SPEAKER, name = null, profileAddress = AudioEffectsService.SPEAKER_ADDRESS)
}
