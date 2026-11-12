package com.os11.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class OSListHeaderTest {
    @Test
    fun `the count line says no, one and many`() {
        assertEquals("No tasks", countText(0, "task"))
        assertEquals("1 task", countText(1, "task"))
        assertEquals("12 tasks", countText(12, "task"))
    }

    @Test
    fun `a word with its own plural is used`() {
        assertEquals("No projects", countText(0, "project"))
        assertEquals("3 entries", countText(3, "entry", "entries"))
    }
}
