package com.os11.app.data.sync

import com.os11.app.data.sync.lan.TransportException.Kind
import com.os11.domain.time.TestClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncAttemptCodecTest {
    private val at = 1_760_000_000_000L

    private fun roundTrip(result: SyncResult): SyncAttempt? = SyncAttemptCodec.decode(
        SyncAttemptCodec.encode(SyncAttempt(at, result)) ?: error("not encodable: $result"),
    )

    @Test
    fun `every kind of attempt reads back as it was written`() {
        val results = listOf(
            SyncResult.Synced(received = 3, sentUpTo = 4_144),
            SyncResult.Synced(received = 0, sentUpTo = 0),
            SyncResult.NotReached(Kind.UNREACHABLE),
            SyncResult.NotReached(Kind.CERTIFICATE_MISMATCH),
            SyncResult.NotReached(null),
            SyncResult.Refused("auth_failed"),
            SyncResult.ClockMismatch,
            SyncResult.Failed,
            SyncResult.Interrupted,
        )
        results.forEach { assertEquals(SyncAttempt(at, it), roundTrip(it)) }
    }

    @Test
    fun `a refusal code that holds the separator still reads back whole`() {
        assertEquals(SyncAttempt(at, SyncResult.Refused("a|b|c")), roundTrip(SyncResult.Refused("a|b|c")))
    }

    @Test
    fun `results that are not an attempt are not stored`() {
        assertNull(SyncAttemptCodec.encode(SyncAttempt(at, SyncResult.NotPaired)))
        assertNull(SyncAttemptCodec.encode(SyncAttempt(at, SyncResult.AlreadyRunning)))
    }

    @Test
    fun `text that does not read back gives nothing instead of an error`() {
        listOf(
            "",
            "garbage",
            "abc|synced|1|2",
            "$at|synced",
            "$at|synced|x|2",
            "$at|synced|1",
            "$at|refused",
            "$at|something_new",
            "|failed",
        ).forEach { assertNull(it, SyncAttemptCodec.decode(it)) }
    }

    @Test
    fun `a transport kind from a later version of the app reads as unknown, not as a crash`() {
        assertEquals(
            SyncAttempt(at, SyncResult.NotReached(null)),
            SyncAttemptCodec.decode("$at|not_reached|SOMETHING_NEW"),
        )
    }

    @Test
    fun `failed is true for everything but a finished session`() {
        assertFalse(SyncAttempt(at, SyncResult.Synced(0, 0)).failed)
        assertTrue(SyncAttempt(at, SyncResult.NotReached(null)).failed)
        assertTrue(SyncAttempt(at, SyncResult.Refused("x")).failed)
        assertTrue(SyncAttempt(at, SyncResult.ClockMismatch).failed)
    }
}

class VisibleResultTest {
    private val at = 1_760_000_000_000L

    @Test
    fun `no attempt shows nothing`() {
        assertNull((null as SyncAttempt?).visibleResult(at))
    }

    @Test
    fun `a session that just finished says so, an older one falls back to the last-synced time`() {
        val synced = SyncAttempt(at, SyncResult.Synced(3, 9))
        assertEquals(SyncResult.Synced(3, 9), synced.visibleResult(at + 59_999))
        assertNull("a minute on, 'just now' would be wrong", synced.visibleResult(at + 60_000))
        assertNull(synced.visibleResult(at + 3 * 3_600_000L))
    }

    @Test
    fun `a failure stays visible however old it is`() {
        val failed = SyncAttempt(at, SyncResult.NotReached(Kind.TIMEOUT))
        assertEquals(failed.result, failed.visibleResult(at))
        assertEquals(failed.result, failed.visibleResult(at + 5 * 24 * 3_600_000L))
    }

    @Test
    fun `a failure shows on the status line the way the phone says it`() {
        val failed = SyncAttempt(at, SyncResult.NotReached(Kind.UNREACHABLE))
        val now = at + 600_000L
        val line = SyncMessages.statusLine(at - 2 * 3_600_000L, now, false, failed.visibleResult(now))
        assertEquals("Desktop not found. Last synced 2 h ago.", line)
    }
}

class RecordingSyncNowTest {
    private val clock = TestClock(1_760_000_000_000L)
    private val status = MemoryStatusStore()

    private fun recording(result: suspend () -> SyncResult) = RecordingSyncNow({ result() }, status, clock)

    @Test
    fun `a finished session is recorded with the time it ended`() = runBlocking {
        val result = recording { SyncResult.Synced(2, 7) }.syncNow("desk-1")

        assertEquals(SyncResult.Synced(2, 7), result)
        assertEquals(SyncAttempt(clock.wallMs(), SyncResult.Synced(2, 7)), status.observe().value["desk-1"])
    }

    @Test
    fun `a failure is recorded and returned unchanged`() = runBlocking {
        val result = recording { SyncResult.NotReached(Kind.UNREACHABLE) }.syncNow("desk-1")

        assertEquals(SyncResult.NotReached(Kind.UNREACHABLE), result)
        assertEquals(SyncResult.NotReached(Kind.UNREACHABLE), status.observe().value["desk-1"]?.result)
    }

    @Test
    fun `the newest attempt replaces the one before`() = runBlocking {
        var answer: SyncResult = SyncResult.Failed
        val sync = recording { answer }
        sync.syncNow("desk-1")
        clock.advanceBy(900_000)
        answer = SyncResult.Synced(0, 0)
        sync.syncNow("desk-1")

        assertEquals(SyncResult.Synced(0, 0), status.observe().value["desk-1"]?.result)
        assertEquals(2, status.recorded.size)
    }

    @Test
    fun `a run that did not happen is not an attempt`() = runBlocking {
        recording { SyncResult.AlreadyRunning }.syncNow("desk-1")
        recording { SyncResult.NotPaired }.syncNow("desk-1")

        assertTrue(status.observe().value.isEmpty())
    }

    @Test
    fun `a cancelled run records nothing and the cancellation goes on`() = runBlocking {
        val sync = recording { throw CancellationException("stopped") }

        val thrown = runCatching { sync.syncNow("desk-1") }.exceptionOrNull()

        assertTrue(thrown is CancellationException)
        assertTrue(status.observe().value.isEmpty())
    }

    @Test
    fun `each computer has its own latest attempt`() = runBlocking {
        recording { SyncResult.Failed }.syncNow("desk-1")
        recording { SyncResult.Synced(1, 1) }.syncNow("desk-2")

        assertEquals(setOf("desk-1", "desk-2"), status.observe().value.keys)
    }
}
