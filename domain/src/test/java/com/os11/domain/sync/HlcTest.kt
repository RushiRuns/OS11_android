package com.os11.domain.sync

import com.os11.domain.logic.sync.ClockSkewException
import com.os11.domain.logic.sync.DefaultHlcClock
import com.os11.domain.logic.sync.Hlc
import com.os11.domain.time.TestClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HlcTest {

    @Test
    fun parse_and_format_roundtrip() {
        val original = Hlc.format(1760086800000L, 3, "9f3c21ab")
        assertEquals("1760086800000-0003-9f3c21ab", original.raw)
        assertEquals(1760086800000L, original.wallMs)
        assertEquals(3, original.counter)
        assertEquals("9f3c21ab", original.deviceId)

        val parsed = Hlc.parse(original.raw)
        assertEquals(original, parsed)
    }

    @Test
    fun compareTo_orders_chronologically() {
        val hlc1 = Hlc.format(1000L, 0, "device01")
        val hlc2 = Hlc.format(1000L, 1, "device01")
        val hlc3 = Hlc.format(2000L, 0, "device01")
        val hlc4 = Hlc.format(2000L, 0, "device02")

        assertTrue(hlc1 < hlc2)
        assertTrue(hlc2 < hlc3)
        assertTrue(hlc3 < hlc4)
    }

    @Test
    fun local_event_ticks_wall_or_increments_counter() {
        val clock = TestClock(1000L)
        val hlcClock = DefaultHlcClock(clock, "dev1")

        val h1 = hlcClock.tick()
        assertEquals(1000L, h1.wallMs)
        assertEquals(0, h1.counter)

        // Same time ticks counter
        val h2 = hlcClock.tick()
        assertEquals(1000L, h2.wallMs)
        assertEquals(1, h2.counter)

        // Advancing wall resets counter
        clock.advanceBy(500L)
        val h3 = hlcClock.tick()
        assertEquals(1500L, h3.wallMs)
        assertEquals(0, h3.counter)
    }

    @Test
    fun receive_folds_remote_hlc_correctly() {
        val clock = TestClock(1000L)
        val hlcClock = DefaultHlcClock(clock, "dev1")
        hlcClock.tick() // 1000L, 0, dev1

        // Receive remote with higher wall
        val remote1 = Hlc.format(2000L, 5, "dev2")
        val next1 = hlcClock.receive(remote1)
        assertEquals(2000L, next1.wallMs)
        assertEquals(6, next1.counter)

        // Receive remote with same wall and higher counter
        val remote2 = Hlc.format(2000L, 10, "dev3")
        val next2 = hlcClock.receive(remote2)
        assertEquals(2000L, next2.wallMs)
        assertEquals(11, next2.counter)
    }

    @Test(expected = ClockSkewException::class)
    fun receive_rejects_excessive_clock_skew() {
        val clock = TestClock(1000L)
        val hlcClock = DefaultHlcClock(clock, "dev1")

        // 25 hours ahead
        val skewedWall = 1000L + 25L * 60 * 60 * 1000
        val skewedRemote = Hlc.format(skewedWall, 0, "dev2")
        hlcClock.receive(skewedRemote)
    }

    @Test
    fun seed_constant_has_lowest_ordering() {
        val realHlc = Hlc.format(100L, 0, "dev1")
        assertTrue(Hlc.SEED < realHlc)
        assertFalse(Hlc.isSkewed(realHlc, 1000L))
    }

    // --- the device part (a placeholder once became "localdev" on every change the phone sent) ---

    @Test
    fun a_clock_without_a_device_id_refuses_to_stamp_until_it_is_bound() {
        val hlcClock = DefaultHlcClock(TestClock(1000L), null)
        assertFalse(hlcClock.isBound)
        assertThrowsIllegalState { hlcClock.tick() }
        assertThrowsIllegalState { hlcClock.receive(Hlc.format(500L, 0, "9f3c21ab")) }

        hlcClock.bindDevice("f8413eef-0f37-4e15-be1d-4cc9d40dc711")
        assertTrue(hlcClock.isBound)
        assertEquals("1000".padStart(13, '0') + "-0000-f8413eef", hlcClock.tick().raw)
    }

    @Test
    fun binding_picks_up_where_the_clock_left_off_and_never_goes_back() {
        val hlcClock = DefaultHlcClock(TestClock(1000L), null)
        hlcClock.bindDevice("f8413eef-0f37-4e15-be1d-4cc9d40dc711", Hlc.format(5000L, 7, "f8413eef"))
        // the wall clock (1000) is behind what was stored (5000): the clock goes on from the stored value
        assertEquals(Hlc.format(5000L, 8, "f8413eef"), hlcClock.tick())
    }

    @Test
    fun binding_twice_keeps_the_first_device_id() {
        val hlcClock = DefaultHlcClock(TestClock(1000L), null)
        hlcClock.bindDevice("f8413eef-0f37-4e15-be1d-4cc9d40dc711")
        hlcClock.bindDevice("aaaaaaaa-0000-0000-0000-000000000000")
        assertEquals("f8413eef", hlcClock.tick().deviceId)
    }

    @Test
    fun a_name_is_not_a_device_id_and_a_clock_made_with_one_keeps_working_for_tests() {
        val hlcClock = DefaultHlcClock(TestClock(1000L), null)
        for (name in listOf("local-device", "localdev", "device", "", "zzzzzzzz-zzzz")) {
            val failed = runCatching { hlcClock.bindDevice(name) }.exceptionOrNull()
            assertTrue("'$name' must be refused", failed is IllegalArgumentException)
            assertFalse(hlcClock.isBound)
        }
        // the constructor with a fixed id is unchanged (tests and fakes use it)
        assertEquals("0000dev1", DefaultHlcClock(TestClock(1000L), "dev1").tick().deviceId) // padded, as before
    }

    private fun assertThrowsIllegalState(block: () -> Unit) {
        val failed = runCatching(block).exceptionOrNull()
        assertTrue("expected IllegalStateException but got $failed", failed is IllegalStateException)
    }
}
