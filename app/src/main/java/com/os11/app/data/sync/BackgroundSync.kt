package com.os11.app.data.sync

import com.os11.app.data.sync.pairing.PairedDesktopStore
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One short session with every paired computer, one after another (SYNC.md section 10). What the periodic job and the
 * "network came back" and "something changed" requests all run. Each result is recorded by the [SyncNow] it calls, so a
 * failure here still shows on the Sync screen; a failure with one computer does not stop the next.
 */
@Singleton
class BackgroundSync @Inject constructor(private val desktops: PairedDesktopStore, private val syncNow: SyncNow) {
    suspend fun runAll(): Map<String, SyncResult> {
        val results = LinkedHashMap<String, SyncResult>()
        for (desktop in desktops.observe().first()) {
            results[desktop.deviceId] = syncNow.syncNow(desktop.deviceId)
        }
        return results
    }

    companion object {
        /** How many times a cut-off session is tried again by the same job (WorkManager waits 30 s, then 60 s, ...). */
        const val MAX_RETRIES = 3

        /**
         * A session that was cut off after the computer was reached (a Wi-Fi blip, the desktop app restarting) is worth
         * another try soon, and it resumes where it stopped. Nothing else is: a computer that could not be found is
         * probably asleep, and asking again every half minute would only cost battery; a refusal or a failure will not
         * change by itself. The periodic job and the other triggers cover those.
         *
         * @param attempt how many times this job has already been tried again (0 for the first run)
         */
        fun shouldRetry(results: Collection<SyncResult>, attempt: Int): Boolean =
            attempt < MAX_RETRIES && results.any { it == SyncResult.Interrupted }
    }
}
