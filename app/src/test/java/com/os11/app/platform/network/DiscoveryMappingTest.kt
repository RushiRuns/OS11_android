package com.os11.app.platform.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/**
 * Behaves like the map `NsdServiceInfo.getAttributes()` returns on Android, a view over an `ArrayMap`: it can be
 * iterated but its entry set cannot be copied (`toArray()` throws). Found on a real phone: the first version copied it
 * and the app died.
 */
private class UncopyableMap(private val inner: Map<String, ByteArray?>) : java.util.AbstractMap<String, ByteArray?>() {
    override val entries: MutableSet<MutableMap.MutableEntry<String, ByteArray?>>
        get() = object : java.util.AbstractSet<MutableMap.MutableEntry<String, ByteArray?>>() {
            override val size: Int get() = inner.size

            override fun iterator(): MutableIterator<MutableMap.MutableEntry<String, ByteArray?>> =
                inner.toMutableMap().entries.iterator()

            override fun toArray(): Array<Any?> =
                throw UnsupportedOperationException("like Android's ArrayMap entry set")
        }
}

class DiscoveryMappingTest {
    private fun ip(vararg octets: Int): InetAddress =
        InetAddress.getByAddress(ByteArray(octets.size) { octets[it].toByte() })

    private fun text(value: String) = value.toByteArray(Charsets.UTF_8)

    private fun hosts(addresses: List<InetAddress>, own: List<IpNetwork> = emptyList()) =
        toDiscoveredServices("x", addresses, 7411, emptyMap(), own).map { it.host }

    @Test
    fun `a resolved desktop becomes a service with its address, port and text attributes`() {
        val service = toDiscoveredServices(
            "OS11 Desk",
            listOf(ip(192, 168, 1, 5)),
            7411,
            mapOf("dev" to text("desk-1"), "v" to text("1")),
        ).single()

        assertEquals("OS11 Desk", service.instanceName)
        assertEquals("192.168.1.5", service.host)
        assertEquals(7411, service.port)
        assertEquals(mapOf("dev" to "desk-1", "v" to "1"), service.attributes)
        assertEquals("desk-1", service.claimedDeviceId)
    }

    @Test
    fun `every usable address is offered, those on the phone's own subnet first`() {
        val wifi = ip(192, 168, 1, 5)
        val wsl = ip(172, 22, 80, 1)
        val vpn = ip(10, 8, 0, 3)
        val phoneOn = listOf(IpNetwork(ip(192, 168, 1, 30), 24))

        assertEquals(listOf("192.168.1.5", "172.22.80.1", "10.8.0.3"), hosts(listOf(wsl, wifi, vpn), phoneOn))
        assertEquals(
            "without knowing the phone's network, local ranges still come before others",
            listOf("172.22.80.1", "10.8.0.3", "8.8.8.8"),
            hosts(listOf(ip(8, 8, 8, 8), wsl, vpn)),
        )
    }

    @Test
    fun `subnet matching follows the prefix length`() {
        val net = IpNetwork(ip(192, 168, 1, 30), 24)
        assertTrue(net.contains(ip(192, 168, 1, 5)))
        assertFalse(net.contains(ip(192, 168, 2, 5)))

        val wide = IpNetwork(ip(10, 1, 2, 3), 16)
        assertTrue(wide.contains(ip(10, 1, 200, 9)))
        assertFalse(wide.contains(ip(10, 2, 2, 3)))

        val odd = IpNetwork(ip(192, 168, 1, 130), 25) // 192.168.1.128 - 192.168.1.255
        assertTrue(odd.contains(ip(192, 168, 1, 200)))
        assertFalse(odd.contains(ip(192, 168, 1, 5)))

        assertTrue(IpNetwork(ip(1, 2, 3, 4), 0).contains(ip(200, 1, 1, 1)))
        assertTrue(IpNetwork(ip(1, 2, 3, 4), 32).contains(ip(1, 2, 3, 4)))
        assertFalse(IpNetwork(ip(1, 2, 3, 4), 32).contains(ip(1, 2, 3, 5)))
        assertFalse("a prefix out of range matches nothing", IpNetwork(ip(1, 2, 3, 4), 40).contains(ip(1, 2, 3, 4)))
    }

    @Test
    fun `loopback, link-local and IPv6 addresses are not used, and a service with none gives nothing`() {
        val v6 = InetAddress.getByName("fe80::1ff:fe23:4567:890a")
        assertEquals(emptyList<String>(), hosts(listOf(ip(127, 0, 0, 1))))
        assertEquals(emptyList<String>(), hosts(listOf(ip(169, 254, 3, 4))))
        assertEquals(emptyList<String>(), hosts(listOf(v6)))
        assertEquals(emptyList<String>(), hosts(emptyList()))
        assertEquals(listOf("192.168.1.5"), hosts(listOf(v6, ip(192, 168, 1, 5))))
    }

    @Test
    fun `the same address twice is offered once`() {
        assertEquals(listOf("192.168.1.5"), hosts(listOf(ip(192, 168, 1, 5), ip(192, 168, 1, 5))))
    }

    @Test
    fun `attributes in a map that cannot be copied, like Android's, are still read`() {
        val android = UncopyableMap(mapOf("dev" to text("desk-1"), "v" to text("1"), "extra" to text("x")))

        val service = toDiscoveredServices("OS11", listOf(ip(192, 168, 1, 5)), 7411, android).single()

        assertEquals(mapOf("dev" to "desk-1", "v" to "1", "extra" to "x"), service.attributes)
        assertEquals("desk-1", service.claimedDeviceId)
    }

    @Test
    fun `the cap on attributes also holds for a map that cannot be copied`() {
        val many = UncopyableMap((1..40).associate { "k$it" to text("v") })
        assertEquals(16, toDiscoveredServices("x", listOf(ip(192, 168, 1, 5)), 1, many).single().attributes.size)
    }

    @Test
    fun `an empty or null attribute value reads as empty text`() {
        val service = toDiscoveredServices(
            "x",
            listOf(ip(192, 168, 1, 5)),
            1,
            mapOf("flag" to null, "empty" to ByteArray(0)),
        ).single()
        assertEquals(mapOf("flag" to "", "empty" to ""), service.attributes)
        assertEquals(null, service.claimedDeviceId)
    }

    @Test
    fun `attributes that come off the air are capped in number and length`() {
        val many = (1..40).associate { "k$it" to text("v") }
        assertEquals(16, toDiscoveredServices("x", listOf(ip(192, 168, 1, 5)), 1, many).single().attributes.size)

        val long = toDiscoveredServices(
            "x",
            listOf(ip(192, 168, 1, 5)),
            1,
            mapOf("dev" to text("a".repeat(5000))),
        ).single()
        assertEquals(255, long.attributes.getValue("dev").length)
    }

    @Test
    fun `text that is not valid UTF-8 does not crash`() {
        val bad = byteArrayOf(0xC3.toByte(), 0x28, 0xFF.toByte())
        val service = toDiscoveredServices("x", listOf(ip(192, 168, 1, 5)), 1, mapOf("dev" to bad)).single()
        assertTrue(service.attributes.containsKey("dev"))
    }
}
