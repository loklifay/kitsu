package dev.loklifay.kitsu.domain.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The card labels a USB tethering address and stops suggesting tethering once one is there, so every
 * name the link goes by has to read as USB: RNDIS on older phones, NCM on newer ones.
 */
class InterfaceTypeTest {

    @Test
    fun `every name of the tethering link is USB`() {
        listOf("rndis0", "ncm0", "usb0").forEach { assertEquals(NetworkInterfaceType.USB, classifyInterface(it)) }
    }

    @Test
    fun `Wi-Fi and a VPN tunnel keep their own types`() {
        assertEquals(NetworkInterfaceType.WIFI, classifyInterface("wlan0"))
        assertEquals(NetworkInterfaceType.VPN, classifyInterface("tun0"))
    }
}
