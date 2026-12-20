package com.os11.app.data.sync

import com.os11.app.di.IoDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Starts a sync with one paired computer because the person asked for it (the Sync now button). */
fun interface ManualSync {
    /** Returns at once; the result is recorded where the screens read it. */
    fun start(deviceId: String)
}

/**
 * Runs a manual sync in a scope that belongs to the app, not to the screen that asked. Leaving the Sync screen (or
 * rotating it) in the middle of a session therefore no longer cuts the session off: closing a screen is not a
 * dropped connection, and a first sync of thousands of changes takes long enough to notice.
 */
@Singleton
class AppScopeManualSync @Inject constructor(
    private val syncNow: SyncNow,
    @IoDispatcher dispatcher: CoroutineDispatcher,
    private val live: LiveConnection = LiveConnection.None,
) : ManualSync {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    // [DefaultSyncNow] turns what can go wrong in a session into a result; anything that still gets out here would
    // end the whole app from a scope nobody is watching, so it is caught and the next sync starts clean.
    @Suppress("TooGenericExceptionCaught")
    override fun start(deviceId: String) {
        scope.launch {
            try {
                // the person's request runs as a session of its own, so an open connection makes way for it
                live.interrupt()
                syncNow.syncNow(deviceId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Not recorded: it is not a sync result, and the next trigger tries again.
            }
        }
    }
}
