package com.os11.app.ui.features.inbox

import java.time.Duration
import java.time.Instant

private const val MINUTES_PER_HOUR = 60L
private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR

/** Pure text for the Inbox, kept out of the screen so it can be tested. */
object InboxFormat {
    /** "Captured 2h ago"; null when the creation time is missing or unreadable. */
    fun capturedLabel(createdAtIso: String?, now: Instant): String? {
        val created = createdAtIso?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
        val minutes = Duration.between(created, now).toMinutes().coerceAtLeast(0)
        val ago = when {
            minutes < 1 -> "just now"
            minutes < MINUTES_PER_HOUR -> "${minutes}m ago"
            minutes < MINUTES_PER_DAY -> "${minutes / MINUTES_PER_HOUR}h ago"
            minutes < 2 * MINUTES_PER_DAY -> "yesterday"
            else -> "${minutes / MINUTES_PER_DAY}d ago"
        }
        return "Captured $ago"
    }

    /** The count and the words after it: "5" and " to sort", or nothing to count and "Inbox zero". */
    fun toSortLabel(count: Int): Pair<String, String> = if (count <= 0) "" to "Inbox zero" else "$count" to " to sort"
}
