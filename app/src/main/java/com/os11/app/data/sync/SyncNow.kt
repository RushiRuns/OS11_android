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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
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
 */
@Singleton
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
    SyncActivity {
    private val running = Mutex()
    private val activeDevice = MutableStateFlow<String?>(null)

    override val active: StateFlow<String?> = activeDevice.asStateFlow()

    override suspend fun syncNow(deviceId: String): SyncResult {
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

    private suspend fun tryAddresses(desktop: PairedDesktop, secret: ByteArray): SyncResult {
        val me = own.identity()
        var lastFailure: TransportException.Kind? = null
        for (candidate in locator.locate(desktop).candidates.take(MAX_ADDRESSES)) {
            when (val attempt = attempt(desktop, secret, me, candidate)) {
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

    private suspend fun attempt(
        desktop: PairedDesktop,
        secret: ByteArray,
        me: OwnDevice.Identity,
        candidate: CandidateAddress,
    ): Attempt {
        val address = candidate.address
        val connection = try {
            transports.create(address.host, address.port, desktop.fingerprint).connect()
        } catch (e: TransportException) {
            return Attempt.NotReached(e.kind)
        }
        return Attempt.Finished(runSession(desktop, secret, me, address, connection))
    }

    /**
     * Runs the session and turns how it ended into a result. Reading the peer's batch can throw (a clock more than a
     * day off, something unexpected); that must end in a result the screen can show and never escape as a crash. The
     * batch being applied is in one transaction, so a failure leaves the data and the cursors as they were.
     * Cancellation is not a failure and is passed on.
     */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun runSession(
        desktop: PairedDesktop,
        secret: ByteArray,
        me: OwnDevice.Identity,
        address: DesktopAddress,
        connection: SyncConnection,
    ): SyncResult = try {
        val counting = CountingPeerStore(peers.create(me.id))
        val askForEverything = resync.consume(desktop.deviceId)
        val session = SyncSession(counting, desktop.deviceId, askForEverything = askForEverything)
        val gate = ClientAuthGate(session, me.id, secret)
        // Attachment files follow the changes over the same connection (SYNC.md section 7).
        val endpoint = blobs.get()?.let { BlobEndpoint(gate, BlobEngine(it, ready = { gate.isIdle() })) } ?: gate
        val outcome = SyncSessionRunner(endpoint, connection, SyncSessionRunner.Config()).run()
        // A session that did not get to the end may not have delivered the request: it is asked again next time.
        if (askForEverything && outcome != SyncSessionRunner.Outcome.Ended) resync.request(desktop.deviceId)
        when (outcome) {
            SyncSessionRunner.Outcome.Ended -> {
                store.markConnected(desktop.deviceId)
                if (address.host != desktop.host || address.port != desktop.port) {
                    store.updateAddress(desktop.deviceId, address.host, address.port)
                }
                SyncResult.Synced(counting.received, counting.sentUpTo)
            }
            is SyncSessionRunner.Outcome.Refused -> SyncResult.Refused(outcome.code)
            is SyncSessionRunner.Outcome.Disconnected -> SyncResult.Interrupted
        }
    } catch (_: ClockSkewException) {
        SyncResult.ClockMismatch
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        SyncResult.Failed
    }

    companion object {
        const val MAX_ADDRESSES = 3
    }
}
