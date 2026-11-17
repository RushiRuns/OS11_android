package com.os11.app.data.sync

import com.os11.app.data.db.OS11Database
import com.os11.domain.logic.sync.Hlc
import com.os11.domain.logic.sync.HlcClock

/**
 * Gives the sync clock the phone's real device id (the first 8 hex characters of `local_identity.id`, SYNC.md
 * section 4) and where it left off. The id lives in the database, so it is not known when Hilt makes the clock;
 * every writer calls this before it stamps anything, and after the first time it costs one flag check. (Until
 * 2026-11-17 the clock was made with the placeholder "local-device", so every change the phone sent carried the
 * device part `localdev`.)
 */
internal suspend fun HlcClock.bindToIdentity(db: OS11Database) {
    if (isBound) return
    val id = db.localIdentityDao().get()?.id ?: return
    val last = db.syncLocalStateDao().get()?.lastHlc?.let { runCatching { Hlc.parse(it) }.getOrNull() }
    bindDevice(id, last)
}
