package com.os11.app.data.sync

import android.content.Context
import android.content.SharedPreferences
import com.os11.app.data.db.OS11Database
import com.os11.domain.time.Clock
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Housekeeping done before a session (SYNC.md section 8, "Outbox retention"): the outbox was never emptied, so it only
 * grew. [prune] deletes the rows that every paired computer has confirmed once they are older than 14 days.
 */
fun interface OutboxMaintenance {
    /** Returns how many outbox rows were deleted. */
    suspend fun prune(): Int

    companion object {
        /** Does nothing (tests that are not about this). */
        val None = OutboxMaintenance { 0 }
    }
}

/**
 * A row is needed while some paired computer has not confirmed it (its number is above that computer's
 * `last_sent_seq`) and while it is younger than [KEEP_DAYS]. A computer not seen for [INACTIVE_DAYS] does not hold the
 * outbox back: it is resynced when it returns (the cursor check in the session). With no paired computer nothing is
 * deleted, because the outbox is what a first pairing sends. The newest row is never deleted, so the highest number
 * cannot go backwards, and the rows that go are always the oldest, so the numbers left are one unbroken run and
 * "the lowest number left, minus one" says exactly how much is gone.
 */
@Singleton
class RoomOutboxMaintenance @Inject constructor(private val db: OS11Database, private val clock: Clock) :
    OutboxMaintenance {
    override suspend fun prune(): Int = db.inWriteTransaction {
        val devices = db.deviceDao().getAll()
        if (devices.isEmpty()) return@inWriteTransaction 0
        val states = db.syncPeerStateDao().getAll().associateBy { it.peerDeviceId }
        val now = clock.wallMs()
        val seenCutoff = now - INACTIVE_DAYS * DAY_MS

        var confirmedByAll = Long.MAX_VALUE
        for (device in devices) {
            val state = states[device.id]
            val lastSeen = listOfNotNull(device.lastConnected, state?.lastSyncedAt, device.createdAt)
                .mapNotNull { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
                .maxOrNull() ?: 0L
            if (lastSeen < seenCutoff) continue // away for months: it is resynced when it comes back
            confirmedByAll = minOf(confirmedByAll, state?.lastSentSeq ?: 0L)
        }

        val queue = db.syncQueueDao()
        val newest = queue.maxSeq() ?: return@inWriteTransaction 0
        val cutoffIso = Instant.ofEpochMilli(now - KEEP_DAYS * DAY_MS).toString()
        // The first row still wanted for its age: everything before it may go, nothing after it (no gaps).
        val firstYoung = queue.minSeqCreatedAtOrAfter(cutoffIso)
        val limit = minOf(confirmedByAll, firstYoung?.let { it - 1 } ?: Long.MAX_VALUE, newest - 1)
        if (limit <= 0) return@inWriteTransaction 0
        val before = queue.count()
        queue.deleteSeqLessThanOrEqual(limit)
        before - queue.count()
    }

    companion object {
        const val KEEP_DAYS = 14L
        const val INACTIVE_DAYS = 90L
        private const val DAY_MS = 24L * 60 * 60 * 1000
    }
}

/**
 * Remembers, per computer, the highest outbox number at the time a snapshot was queued for it, so a second snapshot is
 * not
 * queued while the first has not been fully confirmed (SYNC.md section 8). Local bookkeeping, not synced.
 */
interface SnapshotMarks {
    fun get(peerId: String): Long?

    fun set(peerId: String, through: Long)

    fun clear(peerId: String)
}

class InMemorySnapshotMarks : SnapshotMarks {
    private val marks = ConcurrentHashMap<String, Long>()

    override fun get(peerId: String): Long? = marks[peerId]

    override fun set(peerId: String, through: Long) {
        marks[peerId] = through
    }

    override fun clear(peerId: String) {
        marks.remove(peerId)
    }
}

@Singleton
class PrefsSnapshotMarks(private val prefs: SharedPreferences) : SnapshotMarks {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    override fun get(peerId: String): Long? = if (prefs.contains(peerId)) prefs.getLong(peerId, 0L) else null

    override fun set(peerId: String, through: Long) {
        prefs.edit().putLong(peerId, through).apply()
    }

    override fun clear(peerId: String) {
        prefs.edit().remove(peerId).apply()
    }

    private companion object {
        const val FILE = "os11_sync_snapshots"
    }
}

/**
 * "Get everything from the computer": the person asked, so the next session sends a `resync_request` right after the
 * handshake. Kept in memory: the sync that follows the tap starts at once.
 */
interface ResyncRequests {
    fun request(deviceId: String)

    /** True once for each [request]; clears it. */
    fun consume(deviceId: String): Boolean

    companion object {
        val None = object : ResyncRequests {
            override fun request(deviceId: String) = Unit

            override fun consume(deviceId: String): Boolean = false
        }
    }
}

@Singleton
class InMemoryResyncRequests @Inject constructor() : ResyncRequests {
    private val asked = ConcurrentHashMap.newKeySet<String>()

    override fun request(deviceId: String) {
        asked.add(deviceId)
    }

    override fun consume(deviceId: String): Boolean = asked.remove(deviceId)
}
