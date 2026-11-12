package com.os11.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PriorityMarkTest {

    @Test
    fun `medium high and critical show one two and three exclamation marks`() {
        assertEquals("!", osPriorityMark(OSPriority.Medium))
        assertEquals("!!", osPriorityMark(OSPriority.High))
        assertEquals("!!!", osPriorityMark(OSPriority.Critical))
    }

    @Test
    fun `none and low show no mark on the row`() {
        assertNull(osPriorityMark(OSPriority.None))
        assertNull(osPriorityMark(OSPriority.Low))
    }

    @Test
    fun `every stored priority value maps to a mark or to none`() {
        val marks = (0..4).map { osPriorityMark(OSPriority.fromInt(it)) }
        assertEquals(listOf(null, null, "!", "!!", "!!!"), marks)
        // Unknown values behave as no priority instead of crashing.
        assertNull(osPriorityMark(OSPriority.fromInt(99)))
    }
}
