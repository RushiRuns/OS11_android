package com.os11.app.data.sync

import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Send everything" (SYNC.md section 8, first pairing): queues every synced row and tombstone of this phone again so
 * a computer that was paired for the first time, or after the phone had synced with another, receives them. It is a
 * button and not automatic on pairing on purpose: it sends whatever is on the phone, including test data left over
 * from earlier (the mock desktop's sample tasks, for one), so the person decides when.
 */
fun interface QueueSnapshot {
    /** Returns how many entries were queued. */
    suspend fun queue(): Int
}

@Singleton
class DefaultQueueSnapshot @Inject constructor(private val writer: TrackedWriter) : QueueSnapshot {
    override suspend fun queue(): Int = writer.queueSnapshot()
}
