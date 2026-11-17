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
}
