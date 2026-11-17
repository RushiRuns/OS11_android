@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength", "MatchingDeclarationName")

package com.os11.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.db.DatabaseInitializer
import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.DeviceEntity
import com.os11.app.data.sync.ApplyRemoteWriter
import com.os11.app.data.sync.AttachmentBlobPort
import com.os11.app.data.sync.AttachmentFiles
import com.os11.app.data.sync.InMemorySnapshotMarks
import com.os11.app.data.sync.QueueSnapshot
import com.os11.app.data.sync.RoomOutboxMaintenance
import com.os11.app.data.sync.RoomSyncPeerStore
import com.os11.app.data.sync.SnapshotSupport
import com.os11.app.data.sync.TrackedWriter
import com.os11.domain.id.DefaultIdGenerator
import com.os11.domain.logic.sync.DefaultHlcClock
import com.os11.domain.logic.sync.SyncFrame
import com.os11.domain.logic.sync.SyncSession
import com.os11.domain.time.TestClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import java.nio.file.Files

/**
 * A whole device on an in-memory database: the real [TrackedWriter] for local writes, the real [ApplyRemoteWriter] and
 * [RoomSyncPeerStore] for what comes from the other device, and its own clock.
 */
internal class RoomDevice(
    val id: String,
    startMs: Long = 1_760_000_000_000L,
    files: AttachmentFiles? = null,
    maxAttachmentMb: Int = 25,
) {
    val db: OS11Database = OS11Database.buildInMemory(ApplicationProvider.getApplicationContext<Context>())
    val clock = TestClock(startMs)
    private val hlc = DefaultHlcClock(clock, id)
    val writer = TrackedWriter(db, hlc, clock, DefaultIdGenerator())
    val marks = InMemorySnapshotMarks()
    val store = RoomSyncPeerStore(
        db,
        ApplyRemoteWriter(db, hlc, clock, files),
        clock,
        id,
        SnapshotSupport(QueueSnapshot { writer.queueSnapshot() }, marks),
    )
    val maintenance = RoomOutboxMaintenance(db, clock)

    /** Where this device keeps attachment files, and the disk side of its file transfer. */
    val attachmentsRoot: java.io.File = Files.createTempDirectory("os11-attachments-").toFile()
    val blobs = AttachmentBlobPort(db, attachmentsRoot, Dispatchers.Unconfined, null, maxAttachmentMb)

    init {
        runBlocking { DatabaseInitializer.seedDefaults(db, clock) }
    }

    /** `sync_peer_state` points at `devices`: pairing (S2) adds the row, a test does it here. */
    fun pairWith(peer: RoomDevice) = runBlocking {
        db.deviceDao().upsert(
            DeviceEntity(id = peer.id, deviceName = "peer", deviceType = "test", createdAt = clock.nowIso()),
        )
    }

    fun close() {
        db.close()
        attachmentsRoot.deleteRecursively()
    }
}

/** One session between two devices over a reliable, ordered link, run until both have nothing left to send. */
internal fun sync(a: RoomDevice, b: RoomDevice, aAsksForEverything: Boolean = false) = runBlocking {
    val sessionA = SyncSession(a.store, b.id, askForEverything = aAsksForEverything)
    val sessionB = SyncSession(b.store, a.id)
    val toB = ArrayDeque<SyncFrame>(sessionA.start())
    val toA = ArrayDeque<SyncFrame>()
    var steps = 0
    while ((toA.isNotEmpty() || toB.isNotEmpty()) && steps++ < 2_000) {
        toB.removeFirstOrNull()?.let { toA += sessionB.receive(it) }
        toA.removeFirstOrNull()?.let { toB += sessionA.receive(it) }
    }
    assertTrue("both sides finished", sessionA.isIdle() && sessionB.isIdle())
}
