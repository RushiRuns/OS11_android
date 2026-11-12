package com.os11.domain.sync

import com.os11.domain.logic.sync.AddressSource
import com.os11.domain.logic.sync.CandidateAddress
import com.os11.domain.logic.sync.DesktopAddress
import com.os11.domain.logic.sync.DiscoveredService
import com.os11.domain.logic.sync.DiscoveryPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryPolicyTest {
    private fun service(host: String, port: Int = 7411, dev: String? = null, name: String = "OS11") =
        DiscoveredService(name, host, port, if (dev == null) emptyMap() else mapOf("dev" to dev))

    private val saved = DesktopAddress("192.168.1.5", 7411)

    private fun addresses(list: List<CandidateAddress>) = list.map { "${it.address.host}:${it.address.port}" }

    @Test
    fun `an advertisement that names this desktop comes first, the saved address last`() {
        val found = listOf(service("192.168.1.9", dev = "other"), service("192.168.1.40", 8000, dev = "desk-1"))

        val result = DiscoveryPolicy.candidates("desk-1", saved, found)

        assertEquals(listOf("192.168.1.40:8000", "192.168.1.5:7411"), addresses(result))
        assertEquals(AddressSource.DISCOVERED, result[0].source)
        assertTrue(result[0].claimsThisDesktop)
        assertEquals(AddressSource.LAST_KNOWN, result[1].source)
    }

    @Test
    fun `advertisements that name no desktop rank after the ones that do and before the saved address`() {
        val found = listOf(service("192.168.1.20"), service("192.168.1.30", dev = "desk-1"))

        val result = DiscoveryPolicy.candidates("desk-1", saved, found)

        assertEquals(listOf("192.168.1.30:7411", "192.168.1.20:7411", "192.168.1.5:7411"), addresses(result))
        assertEquals(listOf(true, false, false), result.map { it.claimsThisDesktop })
    }

    @Test
    fun `an advertisement naming a different desktop is never a candidate`() {
        val result = DiscoveryPolicy.candidates("desk-1", null, listOf(service("192.168.1.9", dev = "someone-elses")))
        assertTrue(result.isEmpty())
    }

    @Test
    fun `nothing found falls back to the saved address, and nothing at all gives nothing`() {
        assertEquals(listOf("192.168.1.5:7411"), addresses(DiscoveryPolicy.candidates("desk-1", saved, emptyList())))
        assertTrue(DiscoveryPolicy.candidates("desk-1", null, emptyList()).isEmpty())
    }

    @Test
    fun `each address appears once, at its best rank`() {
        val found =
            listOf(service("192.168.1.5", 7411), service("192.168.1.5", 7411, dev = "desk-1"), service("192.168.1.5"))

        val result = DiscoveryPolicy.candidates("desk-1", saved, found)

        assertEquals(listOf("192.168.1.5:7411"), addresses(result))
        assertEquals(AddressSource.DISCOVERED, result.single().source)
        assertTrue("the named advertisement won the rank", result.single().claimsThisDesktop)
    }

    @Test
    fun `the same host on another port is a different address`() {
        val result = DiscoveryPolicy.candidates("desk-1", saved, listOf(service("192.168.1.5", 7412, dev = "desk-1")))
        assertEquals(listOf("192.168.1.5:7412", "192.168.1.5:7411"), addresses(result))
    }

    @Test
    fun `unusable addresses are dropped`() {
        val bad = listOf(
            service(""), service("  "), service("127.0.0.1"), service("localhost"), service("fe80::1ff:fe23:4567:890a"),
            service("192.168.1.20", port = 0), service("192.168.1.20", port = 70_000), service("a b"), service("a/b"),
        )
        bad.forEach { assertFalse(it.host, DiscoveryPolicy.isUsable(it)) }
        assertTrue(DiscoveryPolicy.candidates("desk-1", null, bad).isEmpty())
        assertTrue(DiscoveryPolicy.isUsable(service("192.168.1.20")))
        assertTrue(DiscoveryPolicy.isUsable(service("desk.local")))
    }

    @Test
    fun `a blank claimed id counts as none`() {
        val blank = DiscoveredService("OS11", "192.168.1.20", 7411, mapOf("dev" to "  "))
        assertEquals(null, blank.claimedDeviceId)
        assertEquals(listOf("192.168.1.20:7411"), addresses(DiscoveryPolicy.candidates("desk-1", null, listOf(blank))))
    }
}
