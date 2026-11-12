package com.os11.app.ui.features.inbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class InboxFormatTest {
    private val now = Instant.parse("2026-11-11T12:00:00Z")

    @Test
    fun `minutes hours days are counted`() {
        assertEquals("Captured just now", InboxFormat.capturedLabel("2026-11-11T11:59:40Z", now))
        assertEquals("Captured 5m ago", InboxFormat.capturedLabel("2026-11-11T11:55:00.000Z", now))
        assertEquals("Captured 2h ago", InboxFormat.capturedLabel("2026-11-11T10:00:00Z", now))
        assertEquals("Captured yesterday", InboxFormat.capturedLabel("2026-11-10T09:00:00Z", now))
        assertEquals("Captured 3d ago", InboxFormat.capturedLabel("2026-11-08T11:00:00Z", now))
    }

    @Test
    fun `a time in the future counts as just now`() {
        assertEquals("Captured just now", InboxFormat.capturedLabel("2026-11-11T12:05:00Z", now))
    }

    @Test
    fun `a missing or unreadable time gives nothing`() {
        assertNull(InboxFormat.capturedLabel(null, now))
        assertNull(InboxFormat.capturedLabel("not a time", now))
    }

    @Test
    fun `the to sort label splits the count from the words`() {
        assertEquals("5" to " to sort", InboxFormat.toSortLabel(5))
        assertEquals("" to "Inbox zero", InboxFormat.toSortLabel(0))
    }
}
