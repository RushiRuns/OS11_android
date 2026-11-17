package com.os11.app.data.sync

import com.os11.app.data.sync.lan.TransportException.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncMessagesTest {
    private val now = 1_760_000_000_000L
    private val twoHoursAgo = now - 2 * 3_600_000L

    private fun line(last: SyncResult?, since: Long? = twoHoursAgo, syncing: Boolean = false) =
        SyncMessages.statusLine(since, now, syncing, last)

    @Test
    fun `before any attempt it says when the last sync was, or that there was none`() {
        assertEquals("Synced 2 h ago", line(null))
        assertEquals("Not synced yet", line(null, since = null))
    }

    @Test
    fun `while syncing it says so, whatever came before`() {
        assertEquals("Syncing...", line(null, syncing = true))
        assertEquals("Syncing...", line(SyncResult.NotReached(Kind.UNREACHABLE), syncing = true))
        assertEquals("Syncing...", line(SyncResult.AlreadyRunning))
    }

    @Test
    fun `a good sync says how much arrived`() {
        assertEquals("Synced just now.", line(SyncResult.Synced(0, 5)))
        assertEquals("Synced just now. 1 change received.", line(SyncResult.Synced(1, 0)))
        assertEquals("Synced just now. 3 changes received.", line(SyncResult.Synced(3, 0)))
    }

    @Test
    fun `a computer that could not be reached keeps the last good time in view`() {
        assertEquals("Desktop not found. Last synced 2 h ago.", line(SyncResult.NotReached(Kind.UNREACHABLE)))
        assertEquals("Desktop not found. Last synced 2 h ago.", line(SyncResult.NotReached(Kind.TIMEOUT)))
        assertEquals("Desktop not found. Last synced 2 h ago.", line(SyncResult.NotReached(null)))
        assertEquals("Desktop not found.", line(SyncResult.NotReached(Kind.UNREACHABLE), since = null))
    }

    @Test
    fun `another computer at the address is not mistaken for the paired one`() {
        assertEquals(
            "That is not the paired computer. Last synced 2 h ago.",
            line(SyncResult.NotReached(Kind.CERTIFICATE_MISMATCH)),
        )
    }

    @Test
    fun `a refusal says what to do`() {
        val unpaired = line(SyncResult.Refused("auth_failed"))
        assertTrue(unpaired, unpaired.contains("Unpair it here and pair again"))
        assertEquals(unpaired, line(SyncResult.Refused("unknown_peer")))
        assertTrue(line(SyncResult.Refused("version_mismatch")).startsWith("Update OS11 on both devices."))
        assertTrue(line(SyncResult.Refused("something_new")).startsWith("The computer refused to sync."))
    }

    @Test
    fun `an interruption promises to resume, and not paired is plain`() {
        assertTrue(line(SyncResult.Interrupted).startsWith("Sync was interrupted. It picks up where it stopped."))
        assertEquals("Not paired.", line(SyncResult.NotPaired))
    }

    @Test
    fun `a clock problem and an unexpected failure each get their own plain line`() {
        assertEquals(
            "The clocks on this phone and the computer do not match. " +
                "Check the date and time on both. Last synced 2 h ago.",
            line(SyncResult.ClockMismatch),
        )
        assertEquals(
            "Something went wrong while syncing. Nothing was lost. Try again. Last synced 2 h ago.",
            line(SyncResult.Failed),
        )
    }

    @Test
    fun `no internal code word reaches the person`() {
        val results = listOf(
            SyncResult.Synced(2, 2),
            SyncResult.NotPaired,
            SyncResult.NotReached(Kind.PROTOCOL),
            SyncResult.NotReached(Kind.CERTIFICATE_MISMATCH),
            SyncResult.Refused("auth_failed"),
            SyncResult.Refused("version_mismatch"),
            SyncResult.Refused("x"),
            SyncResult.Interrupted,
            SyncResult.ClockMismatch,
            SyncResult.Failed,
        )
        results.forEach { result ->
            val text = line(result)
            assertFalse(text, listOf("auth_", "_peer", "CERTIFICATE", "PROTOCOL", "otp").any { text.contains(it) })
        }
    }
}
