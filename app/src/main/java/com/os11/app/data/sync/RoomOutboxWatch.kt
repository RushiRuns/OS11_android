package com.os11.app.data.sync

import com.os11.app.data.db.OS11Database
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Watches the outbox table instead of hooking the write path, so [TrackedWriter] (the hot path, with its own timing
 * test) is untouched. Changes applied from the desktop never touch the outbox, so they do not trigger a push.
 */
@Singleton
class RoomOutboxWatch @Inject constructor(private val db: OS11Database) : OutboxWatch {
    override fun latestSeq(): Flow<Long> = db.syncQueueDao().observeLatestSeq()
}
