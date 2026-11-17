package com.os11.domain.logic.sync

/** "just now", "5 min ago", "2 h ago", "yesterday", "3 days ago": how long ago something happened. */
object RelativeTime {
    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 60 * MINUTE_MS
    private const val DAY_MS = 24 * HOUR_MS

    /**
     * @param thenMs when it happened (epoch milliseconds)
     * @param nowMs the current time. A moment in the future (the two clocks disagree) reads as "just now".
     */
    fun ago(thenMs: Long, nowMs: Long): String {
        val elapsed = nowMs - thenMs
        return when {
            elapsed < MINUTE_MS -> "just now"
            elapsed < HOUR_MS -> "${elapsed / MINUTE_MS} min ago"
            elapsed < DAY_MS -> "${elapsed / HOUR_MS} h ago"
            elapsed < 2 * DAY_MS -> "yesterday"
            else -> "${elapsed / DAY_MS} days ago"
        }
    }
}
