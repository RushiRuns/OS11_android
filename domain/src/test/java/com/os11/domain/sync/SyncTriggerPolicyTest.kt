package com.os11.domain.sync

import com.os11.domain.logic.sync.SyncTriggerPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncTriggerPolicyTest {
    private val now = 1_760_000_000_000L
    private val minute = 60_000L

    private fun push(lastSession: Long?, lastFailure: Long? = null) =
        SyncTriggerPolicy.shouldPushAfterWrite(lastSession, lastFailure, now)

    @Test
    fun `a desktop that was never reached is not pushed to`() {
        assertFalse(push(lastSession = null))
    }

    @Test
    fun `a desktop reached a short while ago is pushed to`() {
        assertTrue(push(lastSession = now))
        assertTrue(push(lastSession = now - 29 * minute))
        assertTrue("the limit itself still counts", push(lastSession = now - 30 * minute))
    }

    @Test
    fun `a desktop not reached for a long while is left to the periodic job`() {
        assertFalse(push(lastSession = now - 30 * minute - 1))
        assertFalse(push(lastSession = now - 3 * 24 * 60 * minute))
    }

    @Test
    fun `a recent failure pauses pushes, an older one does not`() {
        val seen = now - 10 * minute
        assertFalse(push(seen, lastFailure = now))
        assertFalse(push(seen, lastFailure = now - 5 * minute))
        assertTrue(push(seen, lastFailure = now - 5 * minute - 1))
    }

    @Test
    fun `a failure stamped in the future (clock set back) still pauses and does not crash`() {
        assertFalse(push(now - minute, lastFailure = now + minute))
    }

    @Test
    fun `the numbers are the ones SYNC md promises`() {
        assertEquals(15L, SyncTriggerPolicy.PERIODIC_MINUTES)
        assertEquals(2_000L, SyncTriggerPolicy.PUSH_DEBOUNCE_MS)
    }
}
