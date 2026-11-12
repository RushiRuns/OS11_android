package com.os11.app.data.sync.pairing

import com.os11.app.platform.network.DesktopDiscovery
import com.os11.app.platform.network.DiscoveryException
import com.os11.domain.logic.sync.AddressSource
import com.os11.domain.logic.sync.DiscoveredService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A discovery that shows [services] one by one at the given times, and never ends (like the real one). */
private class FakeDiscovery(private val services: List<Pair<Long, DiscoveredService>> = emptyList()) :
    DesktopDiscovery {
    var started = 0
    var cancelled = false

    override fun discover(): Flow<DiscoveredService> = flow {
        started++
        try {
            var at = 0L
            for ((time, service) in services) {
                delay(time - at)
                at = time
                emit(service)
            }
            delay(Long.MAX_VALUE)
        } finally {
            cancelled = true
        }
    }
}

private class FailingDiscovery : DesktopDiscovery {
    override fun discover(): Flow<DiscoveredService> = flow { throw DiscoveryException("no nsd") }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopLocatorTest {
    private val desk = PairedDesktop("desk-1", "Desk", "192.168.1.5", 7411, "ab".repeat(32), null)

    private fun named(host: String, port: Int = 7411) = DiscoveredService("OS11", host, port, mapOf("dev" to "desk-1"))

    private fun unnamed(host: String) = DiscoveredService("OS11", host, 7411)

    private fun hosts(located: Located) = located.candidates.map { "${it.address.host}:${it.address.port}" }

    @Test
    fun `it stops looking the moment an advertisement names this desktop`() = runTest {
        val discovery = FakeDiscovery(listOf(500L to unnamed("192.168.1.20"), 900L to named("192.168.1.40", 8000)))

        val located = DesktopLocator(discovery).locate(desk, timeoutMs = 4_000)

        assertEquals(900L, currentTime)
        assertTrue("the search was cancelled", discovery.cancelled)
        assertEquals(listOf("192.168.1.40:8000", "192.168.1.20:7411", "192.168.1.5:7411"), hosts(located))
        assertEquals("192.168.1.40", located.discovered?.address?.host)
        assertTrue(located.best?.claimsThisDesktop == true)
    }

    @Test
    fun `advertisements that name nobody make it wait the whole time and are offered before the saved one`() = runTest {
        val discovery = FakeDiscovery(listOf(300L to unnamed("192.168.1.20")))

        val located = DesktopLocator(discovery).locate(desk, timeoutMs = 4_000)

        assertEquals(4_000L, currentTime)
        assertEquals(listOf("192.168.1.20:7411", "192.168.1.5:7411"), hosts(located))
        assertEquals(AddressSource.DISCOVERED, located.best?.source)
        assertFalse(located.best?.claimsThisDesktop == true)
    }

    @Test
    fun `nothing found gives the saved address after the timeout`() = runTest {
        val located = DesktopLocator(FakeDiscovery()).locate(desk, timeoutMs = 4_000)

        assertEquals(4_000L, currentTime)
        assertEquals(listOf("192.168.1.5:7411"), hosts(located))
        assertEquals(AddressSource.LAST_KNOWN, located.best?.source)
        assertNull(located.discovered)
    }

    @Test
    fun `an advertisement for another desktop is ignored and the search goes on`() = runTest {
        val other = DiscoveredService("OS11", "192.168.1.99", 7411, mapOf("dev" to "someone-elses"))
        val located = DesktopLocator(FakeDiscovery(listOf(100L to other))).locate(desk, timeoutMs = 2_000)

        assertEquals(2_000L, currentTime)
        assertEquals(listOf("192.168.1.5:7411"), hosts(located))
    }

    @Test
    fun `discovery that cannot start quietly gives the saved address at once`() = runTest {
        val located = DesktopLocator(FailingDiscovery()).locate(desk, timeoutMs = 4_000)

        assertEquals(0L, currentTime)
        assertEquals(listOf("192.168.1.5:7411"), hosts(located))
    }

    @Test
    fun `cancelling the caller stops the search`() = runTest {
        val discovery = FakeDiscovery()
        val job = async { DesktopLocator(discovery).locate(desk, timeoutMs = 60_000) }
        advanceTimeBy(1_000)

        job.cancel()
        advanceTimeBy(1)

        assertTrue(discovery.cancelled)
        assertEquals(1, discovery.started)
    }
}
