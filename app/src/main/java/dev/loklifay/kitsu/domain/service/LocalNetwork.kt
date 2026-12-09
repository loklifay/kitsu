package dev.loklifay.kitsu.domain.service

import java.net.Inet4Address
import java.net.NetworkInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

data class NetworkAddress(val ip: String, val interfaceName: String, val type: NetworkInterfaceType)

enum class NetworkInterfaceType(val label: String) {
    WIFI("Wi-Fi"),
    ETHERNET("Ethernet"),
    VPN("VPN"),
    USB("USB"),
    BLUETOOTH("Bluetooth"),
    OTHER("Other"),
}

/**
 * Every IPv4 address the device currently answers on: how it can be reached from the LAN, whether
 * by the Wi-Fi transfer server or a Cast device pulling a track.
 */
// Enumerating interfaces throws on some devices; the result is an empty list there.
@Suppress("TooGenericExceptionCaught")
fun localIPv4Addresses(): List<NetworkAddress> = try {
    NetworkInterface.getNetworkInterfaces().asSequence()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { iface ->
            iface.inetAddresses.asSequence()
                .filterIsInstance<Inet4Address>()
                .filter { !it.isLoopbackAddress }
                .mapNotNull { address ->
                    address.hostAddress?.let {
                        NetworkAddress(it, iface.displayName ?: iface.name, classifyInterface(iface.name))
                    }
                }
        }
        .toList()
} catch (_: Exception) {
    emptyList()
}

/**
 * The address a device on the same network should use to reach this one.
 * A Cast device sits on the LAN and cannot route back through the VPN tunnel.
 */
fun lanAddress(): NetworkAddress? {
    val candidates = localIPv4Addresses().filter { it.type != NetworkInterfaceType.VPN }
    return candidates.firstOrNull { it.type == NetworkInterfaceType.WIFI }
        ?: candidates.firstOrNull { it.type == NetworkInterfaceType.ETHERNET }
        ?: candidates.firstOrNull()
}

internal fun classifyInterface(name: String): NetworkInterfaceType {
    val lower = name.lowercase()
    return when {
        lower.startsWith("wlan") || lower.startsWith("wifi") -> NetworkInterfaceType.WIFI

        lower.startsWith("eth") -> NetworkInterfaceType.ETHERNET

        lower.startsWith("tun") || lower.startsWith("tap") || lower.startsWith("ppp") -> NetworkInterfaceType.VPN

        // RNDIS on older phones, NCM on newer ones: either is the USB tethering link to a computer.
        lower.startsWith("usb") || lower.startsWith("rndis") || lower.startsWith("ncm") -> NetworkInterfaceType.USB

        lower.startsWith("bt") || lower.startsWith("bnep") -> NetworkInterfaceType.BLUETOOTH

        else -> NetworkInterfaceType.OTHER
    }
}

/**
 * The addresses as they come and go. No connectivity callback reports tethering,
 * so the interfaces are polled every few seconds.
 */
fun localIPv4AddressChanges(): Flow<List<NetworkAddress>> = flow {
    while (true) {
        emit(localIPv4Addresses())
        delay(ADDRESS_POLL_MS)
    }
}.distinctUntilChanged().flowOn(Dispatchers.IO)

private const val ADDRESS_POLL_MS = 3_000L
