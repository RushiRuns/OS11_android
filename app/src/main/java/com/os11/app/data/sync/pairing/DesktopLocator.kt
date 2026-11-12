package com.os11.app.data.sync.pairing

import com.os11.app.platform.network.DesktopDiscovery
import com.os11.app.platform.network.DiscoveryException
import com.os11.domain.logic.sync.AddressSource
import com.os11.domain.logic.sync.CandidateAddress
import com.os11.domain.logic.sync.DesktopAddress
import com.os11.domain.logic.sync.DiscoveredService
import com.os11.domain.logic.sync.DiscoveryPolicy
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** Where to try to reach a paired desktop, best first. The address saved at pairing is always among them. */
data class Located(val candidates: List<CandidateAddress>) {
    val best: CandidateAddress? get() = candidates.firstOrNull()

    /** The best address the network itself showed, or null when only the saved one is left. */
    val discovered: CandidateAddress? get() = candidates.firstOrNull { it.source == AddressSource.DISCOVERED }
}

fun interface LocateDesktop {
    suspend fun locate(desktop: PairedDesktop): Located
}

/**
 * Finds a paired desktop: looks on the local network for a few seconds, ranks what it sees (see [DiscoveryPolicy])
 * and adds the address saved at pairing as the last resort (SYNC.md section 9: discovery, then the last known host
 * and port). It stops looking as soon as an advertisement names this desktop. If discovery cannot run at all it
 * quietly gives the saved address; the person never sees an error for that.
 */
@Singleton
class DesktopLocator @Inject constructor(private val discovery: DesktopDiscovery) : LocateDesktop {

    override suspend fun locate(desktop: PairedDesktop): Located = locate(desktop, DEFAULT_TIMEOUT_MS)

    suspend fun locate(desktop: PairedDesktop, timeoutMs: Long): Located {
        val seen = mutableListOf<DiscoveredService>()
        try {
            withTimeoutOrNull(timeoutMs) {
                discovery.discover().onEach { seen += it }.firstOrNull { it.claimedDeviceId == desktop.deviceId }
            }
        } catch (_: DiscoveryException) {
            // Discovery could not start: use what was seen (nothing) and the saved address.
        }
        val saved = DesktopAddress(desktop.host, desktop.port)
        return Located(DiscoveryPolicy.candidates(desktop.deviceId, saved, seen.toList()))
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 4_000L
    }
}
