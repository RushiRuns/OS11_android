package com.os11.domain.logic.sync

/** What the desktop advertises on the local network and how the phone reads it (SYNC.md section 9, Discovery). */
object DiscoveryProtocol {
    /** The service type in the form Android's NsdManager takes; on the wire it is `_os11-sync._tcp.local`. */
    const val SERVICE_TYPE = "_os11-sync._tcp."

    /** TXT key: the desktop's device id. Optional; a hint for choosing between several desktops, never an identity. */
    const val ATTR_DEVICE = "dev"
}

/** One advertisement the phone resolved: where it says the desktop is, and its TXT attributes (UTF-8 text). */
data class DiscoveredService(
    val instanceName: String,
    val host: String,
    val port: Int,
    val attributes: Map<String, String> = emptyMap(),
) {
    /** The device id the advertisement claims, or null when it carries none. */
    val claimedDeviceId: String? get() = attributes[DiscoveryProtocol.ATTR_DEVICE]?.takeIf { it.isNotBlank() }
}

data class DesktopAddress(val host: String, val port: Int)

enum class AddressSource { DISCOVERED, LAST_KNOWN }

/**
 * An address to try, in order. [claimsThisDesktop] is true when the advertisement named this very desktop; that ranks
 * it first but proves nothing: anyone on the Wi-Fi can advertise any name. What proves it is the pinned certificate,
 * checked when the connection is made.
 */
data class CandidateAddress(val address: DesktopAddress, val source: AddressSource, val claimsThisDesktop: Boolean)

/** Turns what the network showed into the addresses to try for one paired desktop. Pure: tested with no network. */
object DiscoveryPolicy {
    private const val MAX_PORT = 65_535

    /**
     * Order: advertisements that name this desktop, then advertisements that name none (an older or simpler desktop),
     * then the address saved at pairing. An advertisement that names a *different* desktop is dropped, as is one with
     * an unusable address. Each address appears once, at its best rank.
     */
    fun candidates(
        deviceId: String,
        lastKnown: DesktopAddress?,
        found: List<DiscoveredService>,
    ): List<CandidateAddress> {
        val usable = found.filter { isUsable(it) }
        val named = usable.filter { it.claimedDeviceId == deviceId }
        val unnamed = usable.filter { it.claimedDeviceId == null }
        val ranked = named.map { candidate(it, claims = true) } + unnamed.map { candidate(it, claims = false) }
        val saved = lastKnown?.let { CandidateAddress(it, AddressSource.LAST_KNOWN, claimsThisDesktop = false) }
        return (ranked + listOfNotNull(saved)).distinctBy { it.address }
    }

    private fun candidate(service: DiscoveredService, claims: Boolean) =
        CandidateAddress(DesktopAddress(service.host, service.port), AddressSource.DISCOVERED, claims)

    /** A host a phone on a LAN can dial: not empty, not loopback, not an IPv6 link-local address (needs a scope id). */
    fun isUsable(service: DiscoveredService): Boolean {
        val host = service.host.trim()
        return host.isNotEmpty() &&
            service.port in 1..MAX_PORT &&
            !host.startsWith("127.") &&
            !host.equals("localhost", ignoreCase = true) &&
            !host.startsWith("fe80", ignoreCase = true) &&
            host.none { it.isWhitespace() || it == '/' }
    }
}
