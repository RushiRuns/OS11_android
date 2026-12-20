package com.os11.app.data.sync

import com.os11.app.data.sync.lan.TransportException
import com.os11.domain.logic.sync.RelativeTime

/** What the Sync screen says about one paired computer: one line, plain words, never a dialog (SYNC.md section 10). */
object SyncMessages {
    /** Shown instead of [statusLine] while the app is connected to the computer. */
    const val CONNECTED = "Connected. Changes sync as you make them."

    /**
     * @param lastSyncedAtMs when the last successful session ended, or null if none ever did
     * @param syncing a sync is running right now
     * @param last what the latest attempt in this app run ended in, or null if none was made yet
     */
    fun statusLine(lastSyncedAtMs: Long?, nowMs: Long, syncing: Boolean, last: SyncResult?): String {
        val since = lastSyncedAtMs?.let { RelativeTime.ago(it, nowMs) }
        return when {
            syncing || last == SyncResult.AlreadyRunning -> "Syncing..."
            last == null -> if (since != null) "Synced $since" else "Not synced yet"
            else -> forResult(last, since)
        }
    }

    private fun forResult(result: SyncResult, since: String?): String {
        val lastSynced = if (since != null) " Last synced $since." else ""
        return when (result) {
            is SyncResult.Synced -> synced(result)
            SyncResult.NotPaired -> "Not paired."
            SyncResult.AlreadyRunning -> "Syncing..."
            is SyncResult.NotReached ->
                if (result.kind == TransportException.Kind.CERTIFICATE_MISMATCH) {
                    "That is not the paired computer.$lastSynced"
                } else {
                    "Desktop not found.$lastSynced"
                }
            is SyncResult.Refused -> "${forRefusal(result.code)}$lastSynced"
            SyncResult.Interrupted -> "Sync was interrupted. It picks up where it stopped.$lastSynced"
            SyncResult.ClockMismatch ->
                "The clocks on this phone and the computer do not match. Check the date and time on both.$lastSynced"
            SyncResult.Failed -> "Something went wrong while syncing. Nothing was lost. Try again.$lastSynced"
        }
    }

    private fun synced(result: SyncResult.Synced): String = when (result.received) {
        0 -> "Synced just now."
        1 -> "Synced just now. 1 change received."
        else -> "Synced just now. ${result.received} changes received."
    }

    fun forRefusal(code: String): String = when (code) {
        "auth_failed", "unknown_peer" ->
            "This phone is no longer paired with that computer. Unpair it here and pair again."
        "version_mismatch" -> "Update OS11 on both devices."
        else -> "The computer refused to sync."
    }
}
