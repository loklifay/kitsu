package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.ui.viewmodels.WifiTransferViewModel
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * `Host` is the DNS-rebinding check: only a name, never a bare address, can be repointed at a LAN IP.
 * "No PIN" stays valid for browsing, a PIN too short to survive the throttle is refused, writing needs one.
 */
class WifiServerGuardsTest {

    @Test
    fun `an address with a port is how the server is normally reached`() {
        assertTrue(WifiTransferService.isNumericHost("192.168.1.45:8080"))
        assertTrue(WifiTransferService.isNumericHost("10.0.0.2"))
        assertTrue(WifiTransferService.isNumericHost("[fe80::1%wlan0]:8080"))
    }

    @Test
    fun `the device itself may use the loopback name`() {
        assertTrue(WifiTransferService.isNumericHost("localhost:8080"))
    }

    @Test
    fun `a domain name is refused however plausible it looks`() {
        assertFalse(WifiTransferService.isNumericHost("kitsu.local:8080"))
        assertFalse(WifiTransferService.isNumericHost("attacker.example.com"))
        assertFalse(WifiTransferService.isNumericHost("192.168.1.45.nip.io:8080"))
    }

    @Test
    fun `a missing or malformed Host is refused rather than assumed`() {
        assertFalse(WifiTransferService.isNumericHost(null))
        assertFalse(WifiTransferService.isNumericHost("   "))
        assertFalse(WifiTransferService.isNumericHost("192.168.1.999"))
        assertFalse(WifiTransferService.isNumericHost("192.168.1"))
    }

    @Test
    fun `no PIN stays a valid choice`() {
        assertTrue(WifiTransferViewModel.isPinAcceptable(""))
    }

    @Test
    fun `a PIN short enough to guess is not`() {
        assertFalse(WifiTransferViewModel.isPinAcceptable("1"))
        assertFalse(WifiTransferViewModel.isPinAcceptable("123"))
        assertTrue(WifiTransferViewModel.isPinAcceptable("1234"))
    }

    @Test
    fun `full access without a PIN leaves the server read-only`() {
        assertFalse(WifiTransferService.grantsWrites(fullAccess = true, pin = null))
        assertFalse(WifiTransferService.grantsWrites(fullAccess = true, pin = "   "))
        assertTrue(WifiTransferService.grantsWrites(fullAccess = true, pin = "4821"))
        assertFalse(WifiTransferService.grantsWrites(fullAccess = false, pin = "4821"))
    }
}
