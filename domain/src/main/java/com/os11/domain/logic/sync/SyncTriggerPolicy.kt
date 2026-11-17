package com.os11.domain.logic.sync

/**
 * When the phone starts a sync by itself (SYNC.md section 10). Pure numbers and one rule; the Android side
 * (WorkManager, the network callback, the outbox watcher) only asks and acts.
 */
object SyncTriggerPolicy {
    /** WorkManager's own minimum for a periodic job. */
    const val PERIODIC_MINUTES = 15L

    /** A local write is pushed after this much quiet, so a burst of edits becomes one session. */
    const val PUSH_DEBOUNCE_MS = 2_000L

    /** A new network is given this long to settle (and flapping to calm down) before a session is asked for. */
    const val NETWORK_SETTLE_MS = 3_000L

    /** After asking for a session, ask for the next one no sooner than this, whatever the trigger. */
    const val MIN_GAP_BETWEEN_REQUESTS_MS = 15_000L

    /** The desktop counts as "seen recently" if a session with it ended this long ago or less (two periodic runs). */
    const val PEER_SEEN_RECENTLY_MS = 30 * 60_000L

    /** After a failed attempt, a local write does not start another one for this long; the periodic job still does. */
    const val PAUSE_AFTER_FAILURE_MS = 5 * 60_000L

    /**
     * Whether a local write should ask for a session now. Only when the desktop was reached a short while ago (so it
     * is probably on) and the last attempt did not just fail (a desktop that is asleep must not cost a search and a
     * connect timeout on every edit).
     *
     * @param lastSessionAtMs when a session with the desktop last ended well, or null if never
     * @param lastFailureAtMs when the latest attempt failed, or null if the latest attempt did not fail
     */
    fun shouldPushAfterWrite(lastSessionAtMs: Long?, lastFailureAtMs: Long?, nowMs: Long): Boolean {
        if (lastSessionAtMs == null || nowMs - lastSessionAtMs > PEER_SEEN_RECENTLY_MS) return false
        return lastFailureAtMs == null || nowMs - lastFailureAtMs > PAUSE_AFTER_FAILURE_MS
    }
}
