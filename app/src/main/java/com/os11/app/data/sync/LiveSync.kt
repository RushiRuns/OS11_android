package com.os11.app.data.sync

import com.os11.app.data.sync.pairing.PairedDesktopStore
import com.os11.domain.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** Whether a screen of the app is showing. */
interface AppOnScreen {
    val onScreen: Flow<Boolean>
}

/** Whether the network in use now is not metered (Wi-Fi, in practice). */
fun interface UnmeteredNetwork {
    fun isUp(): Boolean
}

/** Told when changes from the computer were applied while the app was connected to it. */
fun interface SyncArrivals {
    suspend fun onRemoteChanges()
}

/**
 * Keeps a connection to the paired computer open while the app is on screen (SYNC.md section 10, "app in
 * foreground"): it connects as soon as the app is opened, keeps trying while the computer is not there, and connects
 * again when the connection drops, so changes move both ways within seconds. A moment after the app leaves the screen
 * the connection is closed; from then on [SyncTriggers] and the periodic job do the syncing. Never on a metered
 * network, and no service or wake lock keeps it alive.
 */
@Singleton
@Suppress("LongParameterList") // each one is a different thing the loop waits on or tells
class LiveSync @Inject constructor(
    private val screen: AppOnScreen,
    private val desktops: PairedDesktopStore,
    private val sessions: LiveSessions,
    private val outbox: OutboxWatch,
    private val network: UnmeteredNetwork,
    private val status: SyncStatusStore,
    private val arrivals: SyncArrivals,
    private val clock: Clock,
) {
    private val started = AtomicBoolean(false)

    /** Starts watching in [scope]. A second call does nothing. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(scope: CoroutineScope) {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            // Leaving for a moment (a rotation, a glance at another app) keeps the connection.
            val visible = screen.onScreen.distinctUntilChanged().transformLatest { onScreen ->
                if (!onScreen) delay(LEAVE_GRACE_MS)
                emit(onScreen)
            }
            val paired = desktops.observe().map { list -> list.map { it.deviceId } }
            combine(visible, paired) { onScreen, ids -> if (onScreen) ids else emptyList() }
                .distinctUntilChanged()
                .collectLatest { ids -> if (ids.isNotEmpty()) stayWith(ids) }
        }
    }

    /** Runs until cancelled. With more than one computer, the first that answers keeps the connection. */
    private suspend fun stayWith(ids: List<String>) {
        var misses = 0
        while (true) {
            val outcomes = if (network.isUp()) ids.map { connect(it) } else emptyList()
            val wait = when {
                Outcome.WAS_CONNECTED in outcomes -> {
                    misses = 0
                    RECONNECT_MS
                }
                Outcome.PROBLEM in outcomes -> PROBLEM_WAIT_MS
                else -> {
                    misses++
                    if (misses <= QUICK_TRIES) RETRY_MS else SLOW_RETRY_MS
                }
            }
            delay(wait)
        }
    }

    private enum class Outcome {
        /** It was connected, and the connection has ended. */
        WAS_CONNECTED,

        /** The computer is not there, or another session was running: worth another try soon. */
        NOT_NOW,

        /** Something trying again will not fix by itself (no longer paired, versions, clocks). */
        PROBLEM,
    }

    /** One connection, for as long as it lasts. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun connect(deviceId: String): Outcome {
        var connected = false
        val result = try {
            sessions.stayConnected(deviceId, outbox.latestSeq().increases().map { }) { synced ->
                connected = true
                status.record(deviceId, SyncAttempt(clock.wallMs(), synced))
                if (synced.received > 0) arrivals.onRemoteChanges()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            SyncResult.Failed
        }
        // A connection that ends after everything was in step is not a failure to show.
        if (connected) return Outcome.WAS_CONNECTED
        status.record(deviceId, SyncAttempt(clock.wallMs(), result))
        return when (result) {
            is SyncResult.Refused, SyncResult.ClockMismatch, SyncResult.Failed -> Outcome.PROBLEM
            else -> Outcome.NOT_NOW
        }
    }

    companion object {
        /** How long the connection is kept after the app leaves the screen. */
        const val LEAVE_GRACE_MS = 10_000L

        /** After a connection ends, the next one is tried this soon. */
        const val RECONNECT_MS = 2_000L

        /** While the computer is not there: this often for the first [QUICK_TRIES], then [SLOW_RETRY_MS]. */
        const val RETRY_MS = 3_000L
        const val SLOW_RETRY_MS = 15_000L
        const val QUICK_TRIES = 20

        /** After an answer that trying again will not change. */
        const val PROBLEM_WAIT_MS = 60_000L
    }
}
