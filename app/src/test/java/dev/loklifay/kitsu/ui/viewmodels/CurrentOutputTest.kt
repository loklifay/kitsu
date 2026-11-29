package dev.loklifay.kitsu.ui.viewmodels

import android.media.AudioDeviceInfo
import android.media.AudioManager
import dev.loklifay.kitsu.domain.service.AudioEffectsService
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The output the equalizer profile follows is picked Bluetooth, USB DAC, wired, speaker, and a headset
 * whose address the missing permission hides is not passed off as the speaker. Robolectric: the address needs API 28+.
 */
@RunWith(RobolectricTestRunner::class)
class CurrentOutputTest {

    private fun device(type: Int, address: String? = "AA:BB", name: String = "G435") = mockk<AudioDeviceInfo> {
        every { this@mockk.type } returns type
        every { productName } returns name
        if (address == null) {
            every { this@mockk.address } throws SecurityException("BLUETOOTH_CONNECT")
        } else {
            every { this@mockk.address } returns address
        }
    }

    private fun outputs(vararg devices: AudioDeviceInfo) = mockk<AudioManager> {
        every { getDevices(AudioManager.GET_DEVICES_OUTPUTS) } returns arrayOf(*devices)
    }

    @Test
    fun `a bluetooth headset wins over wired headphones`() {
        val manager = outputs(
            device(AudioDeviceInfo.TYPE_WIRED_HEADPHONES),
            device(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP),
        )

        assertEquals(CurrentOutput(OutputKind.BLUETOOTH, "G435", "AA:BB"), manager.currentOutput())
    }

    @Test
    fun `a headset whose address is hidden is still named, with no profile to open`() {
        val manager = outputs(device(AudioDeviceInfo.TYPE_BLE_HEADSET, address = null))

        assertEquals(CurrentOutput(OutputKind.LE_AUDIO, "G435", null), manager.currentOutput())
    }

    @Test
    fun `a usb headset shares the wired profile, and nothing plugged in means the speaker`() {
        assertEquals(
            CurrentOutput(OutputKind.USB, null, AudioEffectsService.WIRED_ADDRESS),
            outputs(device(AudioDeviceInfo.TYPE_USB_HEADSET)).currentOutput(),
        )
        assertEquals(
            CurrentOutput(OutputKind.SPEAKER, null, AudioEffectsService.SPEAKER_ADDRESS),
            outputs(device(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)).currentOutput(),
        )
    }

    @Test
    fun `a usb DAC is an output of its own, ahead of wired headphones`() {
        val manager = outputs(
            device(AudioDeviceInfo.TYPE_WIRED_HEADPHONES),
            device(AudioDeviceInfo.TYPE_USB_DEVICE, name = "Apple DAC"),
        )

        assertEquals(
            CurrentOutput(OutputKind.USB, "Apple DAC", AudioEffectsService.USB_ADDRESS),
            manager.currentOutput(),
        )
    }
}
