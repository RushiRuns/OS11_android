package com.os11.app.platform.network

import com.os11.domain.logic.sync.DiscoveredService
import kotlinx.coroutines.flow.Flow
import java.net.Inet4Address
import java.net.InetAddress

/** Discovery could not run (no NsdManager, or the system refused to start it). The caller uses the saved address. */
class DiscoveryException(message: String) : Exception(message)

/** Looks for OS11 desktops advertising on the local network (SYNC.md section 9, Discovery). */
interface DesktopDiscovery {
    /**
     * A cold flow: collecting starts the search, cancelling the collection stops it. Emits each address of each desktop
     * once it is resolved (a computer with several network adapters advertises several); never completes on its own.
     * Fails with [DiscoveryException] when the search cannot start.
     */
    fun discover(): Flow<DiscoveredService>
}

/** A network this phone is on: its own address and the prefix length (24 for 192.168.1.0/24). */
internal data class IpNetwork(val address: InetAddress, val prefixLength: Int) {
    fun contains(other: InetAddress): Boolean {
        val mine = address.address
        val theirs = other.address
        if (address !is Inet4Address || other !is Inet4Address || prefixLength !in 0..IPV4_BITS) return false
        val fullBytes = prefixLength / BITS_PER_BYTE
        val restBits = prefixLength % BITS_PER_BYTE
        val sameBytes = (0 until fullBytes).all { mine[it] == theirs[it] }
        val mask = (BYTE_MASK shl (BITS_PER_BYTE - restBits)) and BYTE_MASK
        val sameRest = restBits == 0 || (mine[fullBytes].toInt() and mask) == (theirs[fullBytes].toInt() and mask)
        return sameBytes && sameRest
    }

    private companion object {
        const val IPV4_BITS = 32
        const val BITS_PER_BYTE = 8
        const val BYTE_MASK = 0xff
    }
}

/**
 * Reads the TXT entries one by one. It must not copy the map's entry set (`entries.take(n)`, `toList()`): on Android
 * the map that `NsdServiceInfo` returns is a view over an `ArrayMap`, whose entry set throws
 * `UnsupportedOperationException` when copied, which on a system callback thread kills the app. A plain JVM map does
 * not show this, so a test uses one that refuses to be copied.
 */
private fun readAttributes(attributes: Map<String, ByteArray?>): Map<String, String> {
    val text = LinkedHashMap<String, String>()
    for ((key, value) in attributes) {
        if (text.size >= MAX_ATTRIBUTES) break
        text[key] = String(value ?: ByteArray(0), Charsets.UTF_8).take(MAX_ATTRIBUTE_LENGTH)
    }
    return text
}

private const val MAX_ATTRIBUTES = 16
private const val MAX_ATTRIBUTE_LENGTH = 255

/**
 * Turns what the system resolved into services, one per address a phone can use, best first: addresses on a network
 * this phone is on, then other local-network addresses, then the rest. A computer with a Wi-Fi card, a virtual
 * machine and a VPN advertises all of their addresses, and only one is reachable; trying the one on the phone's own
 * subnet first avoids a long wait on the others. IPv6 is not used yet (a link-local one needs a scope id). TXT values
 * arrive as bytes and are read as UTF-8, with the count and length of the entries capped because they come off the
 * air.
 */
internal fun toDiscoveredServices(
    name: String,
    addresses: List<InetAddress>,
    port: Int,
    attributes: Map<String, ByteArray?>,
    ownNetworks: List<IpNetwork> = emptyList(),
): List<DiscoveredService> {
    val text = readAttributes(attributes)
    fun rank(address: Inet4Address) = when {
        ownNetworks.any { it.contains(address) } -> 0
        address.isSiteLocalAddress -> 1
        else -> 2
    }
    return addresses
        .filterIsInstance<Inet4Address>()
        .filter { !it.isLoopbackAddress && !it.isLinkLocalAddress && !it.isAnyLocalAddress }
        .distinctBy { it.hostAddress }
        .sortedBy { rank(it) }
        .map { DiscoveredService(name, it.hostAddress.orEmpty(), port, text) }
}
