package com.os11.app.data.sync

import com.os11.app.data.sync.pairing.PairedDesktop
import com.os11.app.data.sync.pairing.PairedDesktopStore
import com.os11.domain.logic.sync.SyncTriggerPolicy
import com.os11.domain.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** The newest position in this phone's outbox. It grows when something is written locally (SYNC.md section 5). */
fun interface OutboxWatch {
    fun latestSeq(): Flow<Long>
}

/** Emits when a network that is not metered becomes available (Wi-Fi, in practice), and once for one already there. */
fun interface NetworkEvents {
    fun unmeteredAvailable(): Flow<Unit>
}

/** What can be asked of the system's job scheduler. Never a foreground service, never a wake lock. */
interface SyncScheduler {
    /** Every 15 minutes, on a network that is not metered. Safe to call again. */
    fun schedulePeriodic()

    /** One short session as soon as a network that is not metered is there. Requests that pile up run one by one. */
    fun requestSoon()

    /** Nothing is paired any more: stop all of it. */
    fun cancelAll()
}

/**
 * Starts syncing by itself while a computer is paired (SYNC.md section 10): schedules the periodic job, asks for a
 * session when a network that is not metered appears, and asks for one a moment after a local write when the computer
 * was reached recently ([SyncTriggerPolicy]). Everything stops when the last computer is unpaired.
 *
 * This runs in the app's process, so the two quick triggers (network, write) work while the process is alive; the
 * periodic job is the one that works when it is not.
 */
@Singleton
class SyncTriggers @Inject constructor(
    private val desktops: PairedDesktopStore,
    private val status: SyncStatusStore,
    private val outbox: OutboxWatch,
    private val network: NetworkEvents,
    private val scheduler: SyncScheduler,
    private val clock: Clock,
) {
    private val started = AtomicBoolean(false)

    /** Starts watching in [scope]. A second call does nothing. */
    fun start(scope: CoroutineScope) {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            desktops.observe().map { it.isNotEmpty() }.distinctUntilChanged().collectLatest { paired ->
                if (paired) whilePaired() else scheduler.cancelAll()
            }
        }
    }

    @OptIn(FlowPreview::class)
    private suspend fun whilePaired() = coroutineScope {
        scheduler.schedulePeriodic()
        val onNetwork = network.unmeteredAvailable().debounce(SyncTriggerPolicy.NETWORK_SETTLE_MS).map { }
        val onWrite = outbox.latestSeq()
            .increases()
            .debounce(SyncTriggerPolicy.PUSH_DEBOUNCE_MS)
            .filter { shouldPush() }
            .map { }
        // A conflated channel holds at most one waiting request: triggers that arrive during the gap after a request
        // replace each other and become one request when the gap ends.
        val waiting = Channel<Unit>(Channel.CONFLATED)
        launch { merge(onNetwork, onWrite).collect { waiting.trySend(Unit) } }
        while (true) {
            waiting.receive()
            scheduler.requestSoon()
            delay(SyncTriggerPolicy.MIN_GAP_BETWEEN_REQUESTS_MS)
        }
    }

    private suspend fun shouldPush(): Boolean {
        val now = clock.wallMs()
        val attempts = status.observe().value
        return desktops.observe().first().any { desktop ->
            val failedAt = attempts[desktop.deviceId]?.takeIf { it.failed }?.atMs
            SyncTriggerPolicy.shouldPushAfterWrite(lastSessionOf(desktop), failedAt, now)
        }
    }

    private fun lastSessionOf(desktop: PairedDesktop): Long? =
        desktop.lastConnectedAt?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
}

/** Passes on only the values that are higher than the one before; the first value is a starting point, not a write. */
internal fun Flow<Long>.increases(): Flow<Long> = flow {
    var previous: Long? = null
    collect { value ->
        val before = previous
        previous = value
        if (before != null && value > before) emit(value)
    }
}
