package com.os11.app.data.sync

import com.os11.app.data.db.OS11Database
import com.os11.app.data.sync.lan.SyncConnection
import com.os11.app.data.sync.lan.SyncSessionRunner
import com.os11.app.data.sync.lan.TransportException
import com.os11.app.data.sync.pairing.LocateDesktop
import com.os11.app.data.sync.pairing.OwnDevice
import com.os11.app.data.sync.pairing.PairedDesktop
import com.os11.app.data.sync.pairing.PairedDesktopStore
import com.os11.app.data.sync.pairing.TransportFactory
import com.os11.domain.logic.sync.BlobEndpoint
import com.os11.domain.logic.sync.BlobEngine
import com.os11.domain.logic.sync.CandidateAddress
import com.os11.domain.logic.sync.ClientAuthGate
import com.os11.domain.logic.sync.ClockSkewException
import com.os11.domain.logic.sync.DefaultHlcClock
import com.os11.domain.logic.sync.DesktopAddress
import com.os11.domain.logic.sync.SyncItem
import com.os11.domain.logic.sync.SyncPeerStore
import com.os11.domain.logic.sync.SyncSession
import com.os11.domain.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SyncResult {
    /**
     * A session ran to its end. [received] changes were applied here; the desktop confirmed this phone's outbox
     * up to [sentUpTo].
     */
    data class Synced(val received: Int, val sentUpTo: Long) : SyncResult

    data object NotPaired : SyncResult

    /** Another sync is already running; nothing was started. */
    data object AlreadyRunning : SyncResult

    /** Nothing could be connected to at any address tried. [kind] is the last reason, null if there was no address. */
    data class NotReached(val kind: TransportException.Kind?) : SyncResult

    /** The desktop said no: `auth_failed`, `unknown_peer`, `version_mismatch`, ... */
    data class Refused(val code: String) : SyncResult

    /**
     * The two clocks are more than a day apart (SYNC.md section 6, the clock-skew guard), so the batch was not
     * applied: one badly set clock must not win every future conflict. Nothing changed on either side.
     */
    data object ClockMismatch : SyncResult

    /** Something unexpected went wrong mid-session. The batch in progress was not applied; try again. */
    data object Failed : SyncResult

    /** Connected, then the connection dropped mid-session. Nothing is lost: it resumes where it stopped. */
    data object Interrupted : SyncResult
}

/** One sync with one paired desktop, now (SYNC.md section 10, "Manual"). */
fun interface SyncNow {
    suspend fun syncNow(deviceId: String): SyncResult
}

/** A connection that stays open while the app is on screen (SYNC.md section 10, "app in foreground"). */
fun interface LiveSessions {
    /**
     * Connects to [deviceId] and stays connected until the connection ends, the caller cancels or somebody asks for a
     * session of their own ([LiveConnection.interrupt]). [localWrites] emits after something was written here.
     * [onInStep] is called every time both sides have nothing left to send; its `received` counts what came in since
     * the call before.
     */
    suspend fun stayConnected(
        deviceId: String,
        localWrites: Flow<Unit>,
        onInStep: suspend (SyncResult.Synced) -> Unit,
    ): SyncResult
}

/** The open connection, as the rest of the app sees it. */
interface LiveConnection {
    /** The computer this phone is connected to right now, or null. */
    val connected: StateFlow<String?>

    /** Closes the open connection, and returns once another session can start. */
    suspend fun interrupt()

    /** Where there is never an open connection (tests). */
    object None : LiveConnection {
        override val connected: StateFlow<String?> = MutableStateFlow(null)

        override suspend fun interrupt() = Unit
    }
}

/** Makes this device's side of a session: its outbox, its cursors, and the writer for what the desktop sends. */
fun interface PeerStoreFactory {
    fun create(ownDeviceId: String): SyncPeerStore
}

class RoomPeerStoreFactory @Inject constructor(
    private val db: OS11Database,
    private val hlc: DefaultHlcClock,
    private val clock: Clock,
    private val snapshot: QueueSnapshot,
    private val marks: SnapshotMarks,
    private val files: AttachmentFiles,
) : PeerStoreFactory {
    override fun create(ownDeviceId: String): SyncPeerStore = RoomSyncPeerStore(
        db,
        ApplyRemoteWriter(db, hlc, clock, files),
        clock,
        ownDeviceId,
        SnapshotSupport(snapshot, marks),
    )
}

/** Counts what a session moved, for the result; passes everything through. */
private class CountingPeerStore(private val inner: SyncPeerStore) : SyncPeerStore by inner {
    var received = 0
        private set
    var sentUpTo = 0L
        private set

    override suspend fun applyFromPeer(peerId: String, items: List<SyncItem>, throughSeq: Long) {
        inner.applyFromPeer(peerId, items, throughSeq)
        received += items.size
    }

    override suspend fun recordAcked(peerId: String, seq: Long) {
        inner.recordAcked(peerId, seq)
        sentUpTo = maxOf(sentUpTo, seq)
    }
}

/**
 * Locates the desktop, connects to it pinned to the certificate from the QR code, authenticates, and runs one short
 * session. Up to [MAX_ADDRESSES] addresses are tried in order (what discovery found, then the saved one); an
 * address that is not the paired computer fails at the TLS handshake and the next is tried. A successful session
 * records when it happened and, if it was not the saved address, remembers the one that worked.
 *
 * A session that stays ([stayConnected]) tries the saved address first, without waiting for a search, and searches the
 * network only if nothing answers there. One session runs at a time, whichever kind.
 */
@Singleton
@Suppress("TooManyFunctions") // one session, from finding the computer to what it ended in, in its two forms
class DefaultSyncNow @Inject constructor(
    private val store: PairedDesktopStore,
    private val locator: LocateDesktop,
    private val own: OwnDevice,
    private val peers: PeerStoreFactory,
    private val transports: TransportFactory,
    private val maintenance: OutboxMaintenance = OutboxMaintenance.None,
    private val resync: ResyncRequests = ResyncRequests.None,
    private val blobs: BlobPortProvider = BlobPortProvider.None,
) : SyncNow,
    SyncActivity,
    LiveSessions,
    LiveConnection {
    private val running = Mutex()
    private val activeDevice = MutableStateFlow<String?>(null)
    private val connectedDevice = MutableStateFlow<String?>(null)

    /** The session that is staying open, so that it can be ended from outside; [ended] once the next may start. */
    private class Open(val deviceId: String, val session: Job) {
        val ended = CompletableDeferred<Unit>()
    }

    @Volatile
    private var open: Open? = null

    override val active: StateFlow<String?> = activeDevice.asStateFlow()

    override val connected: StateFlow<String?> = connectedDevice.asStateFlow()

    override suspend fun interrupt() {
        val current = open ?: return
        current.session.cancel()
        current.ended.await()
    }

    override suspend fun stayConnected(
        deviceId: String,
        localWrites: Flow<Unit>,
        onInStep: suspend (SyncResult.Synced) -> Unit,
    ): SyncResult {
        if (!running.tryLock()) return SyncResult.AlreadyRunning
        var mine: Open? = null
        try {
            return coroutineScope {
                val session =
                    async(start = CoroutineStart.LAZY) { connectAndStay(deviceId, Stay(localWrites, onInStep)) }
                mine = Open(deviceId, session).also { open = it }
                try {
                    session.await()
                } catch (_: CancellationException) {
                    ensureActive() // the caller was cancelled: pass that on
                    SyncResult.Interrupted // otherwise it was interrupt()
                }
            }
        } finally {
            open = null
            activeDevice.value = null
            connectedDevice.value = null
            running.unlock()
            mine?.ended?.complete(Unit)
        }
    }

    override suspend fun syncNow(deviceId: String): SyncResult {
        // an open connection to another computer makes way, or this one would not be synced while the app is open
        if (open?.let { it.deviceId != deviceId } == true) interrupt()
        if (!running.tryLock()) return SyncResult.AlreadyRunning
        activeDevice.value = deviceId
        try {
            val desktop = store.find(deviceId)
            val secret = store.secretOf(deviceId)
            return if (desktop == null || secret == null) {
                SyncResult.NotPaired
            } else {
                cleanUpOutbox()
                tryAddresses(desktop, secret)
            }
        } finally {
            activeDevice.value = null
            running.unlock()
        }
    }

    /** Housekeeping only (SYNC.md section 8): a failure here must never stop a sync. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun cleanUpOutbox() {
        try {
            maintenance.prune()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // the next session tries again
        }
    }

    /** Everything about the computer a session is with. */
    private class Target(val desktop: PairedDesktop, val secret: ByteArray, val me: OwnDevice.Identity)

    /** What a session that stays open needs on top of a short one. */
    private class Stay(val localWrites: Flow<Unit>, val onInStep: suspend (SyncResult.Synced) -> Unit)

    private suspend fun tryAddresses(desktop: PairedDesktop, secret: ByteArray): SyncResult {
        val target = Target(desktop, secret, own.identity())
        return tryEach(target, locator.locate(desktop).candidates, stay = null)
    }

    private suspend fun connectAndStay(deviceId: String, stay: Stay): SyncResult {
        val desktop = store.find(deviceId)
        val secret = store.secretOf(deviceId)
        if (desktop == null || secret == null) return SyncResult.NotPaired
        cleanUpOutbox()
        val target = Target(desktop, secret, own.identity())
        // the address that worked last time first: nothing to wait for, so an opened app is connected at once
        val saved = DesktopAddress(desktop.host, desktop.port)
        val first = attempt(target, saved, stay)
        return if (first is Attempt.Finished) {
            first.result
        } else {
            tryEach(target, locator.locate(desktop).candidates.filter { it.address != saved }, stay, first)
        }
    }

    /** Tries [candidates] in order until one connects. [before] is how an attempt made already went. */
    private suspend fun tryEach(
        target: Target,
        candidates: List<CandidateAddress>,
        stay: Stay?,
        before: Attempt? = null,
    ): SyncResult {
        var lastFailure = (before as? Attempt.NotReached)?.kind
        for (candidate in candidates.take(MAX_ADDRESSES)) {
            when (val attempt = attempt(target, candidate.address, stay)) {
                is Attempt.Finished -> return attempt.result
                is Attempt.NotReached -> lastFailure = attempt.kind
            }
        }
        return SyncResult.NotReached(lastFailure)
    }

    private sealed interface Attempt {
        data class Finished(val result: SyncResult) : Attempt

        data class NotReached(val kind: TransportException.Kind) : Attempt
    }

    private suspend fun attempt(target: Target, address: DesktopAddress, stay: Stay?): Attempt {
        val connection = try {
            transports.create(address.host, address.port, target.desktop.fingerprint).connect()
        } catch (e: TransportException) {
            return Attempt.NotReached(e.kind)
        }
        return Attempt.Finished(runSession(target, address, connection, stay))
    }

    /**
     * Runs the session and turns how it ended into a result. Reading the peer's batch can throw (a clock more than a
     * day off, something unexpected); that must end in a result the screen can show and never escape as a crash. The
     * batch being applied is in one transaction, so a failure leaves the data and the cursors as they were.
     * Cancellation is not a failure and is passed on.
     */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun runSession(
        target: Target,
        address: DesktopAddress,
        connection: SyncConnection,
        stay: Stay?,
    ): SyncResult = try {
        val desktop = target.desktop
        val counting = CountingPeerStore(peers.create(target.me.id))
        val askForEverything = resync.consume(desktop.deviceId)
        val session = SyncSession(counting, desktop.deviceId, askForEverything = askForEverything)
        val gate = ClientAuthGate(session, target.me.id, target.secret)
        // Attachment files follow the changes over the same connection (SYNC.md section 7).
        val endpoint = blobs.get()?.let { BlobEndpoint(gate, BlobEngine(it, ready = { gate.isIdle() })) } ?: gate
        var delivered = false
        try {
            val outcome = if (stay == null) {
                SyncSessionRunner(endpoint, connection, SyncSessionRunner.Config()).run()
            } else {
                val runner = SyncSessionRunner(endpoint, connection, STAYING)
                runStaying(runner, desktop, address, counting, stay) { delivered = true }
            }
            when (outcome) {
                SyncSessionRunner.Outcome.Ended -> {
                    delivered = true
                    remember(desktop, address)
                    SyncResult.Synced(counting.received, counting.sentUpTo)
                }
                is SyncSessionRunner.Outcome.Refused -> SyncResult.Refused(outcome.code)
                is SyncSessionRunner.Outcome.Disconnected -> SyncResult.Interrupted
            }
        } finally {
            // A session that did not get to the end may not have delivered the request: it is asked again next time.
            if (askForEverything && !delivered) resync.request(desktop.deviceId)
        }
    } catch (_: ClockSkewException) {
        SyncResult.ClockMismatch
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        SyncResult.Failed
    }

    /**
     * Runs a session that stays. Each time both sides have nothing left to send, the computer counts as connected,
     * [inStep] is called and [stay] is told what came in since the time before.
     */
    private suspend fun runStaying(
        runner: SyncSessionRunner,
        desktop: PairedDesktop,
        address: DesktopAddress,
        counting: CountingPeerStore,
        stay: Stay,
        inStep: () -> Unit,
    ): SyncSessionRunner.Outcome {
        activeDevice.value = desktop.deviceId
        var reported = 0
        var wasInStep = false
        return try {
            runner.run(stay.localWrites) {
                if (wasInStep) store.markConnected(desktop.deviceId) else remember(desktop, address)
                wasInStep = true
                inStep()
                activeDevice.value = null
                connectedDevice.value = desktop.deviceId
                val arrived = counting.received - reported
                reported = counting.received
                stay.onInStep(SyncResult.Synced(arrived, counting.sentUpTo))
            }
        } finally {
            // "Synced 2 min ago" counts from when the connection was closed, not from the last change
            if (wasInStep) withContext(NonCancellable) { store.markConnected(desktop.deviceId) }
        }
    }

    /** A session got through: when it was, and the address that worked if it was not the saved one. */
    private suspend fun remember(desktop: PairedDesktop, address: DesktopAddress) {
        store.markConnected(desktop.deviceId)
        if (address.host != desktop.host || address.port != desktop.port) {
            store.updateAddress(desktop.deviceId, address.host, address.port)
        }
    }

    companion object {
        const val MAX_ADDRESSES = 3

        /**
         * A session that stays: looked at twice a second, and a local change goes out after half a second of quiet.
         * The quiet time is longer than the tick, or a short exchange between two ticks would not be reported.
         */
        private val STAYING = SyncSessionRunner.Config(
            tickMs = 500,
            quietMs = 1_000,
            pushDebounceMs = 500,
            stopWhenIdle = false,
        )
    }
}
