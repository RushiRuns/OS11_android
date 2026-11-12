package com.os11.app.ui.features.search

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchHighlightTest {
    private val bold = SpanStyle(fontWeight = FontWeight.Bold)

    @Test
    fun `the first match is found whatever its case`() {
        assertEquals(7..10, matchRange("Review launch plan", "LAUN"))
        assertEquals(0..3, matchRange("Plan Q1 goals", "plan"))
    }

    @Test
    fun `no match and an empty query give nothing`() {
        assertNull(matchRange("Plan Q1 goals", "zzz"))
        assertNull(matchRange("Plan Q1 goals", "  "))
    }

    @Test
    fun `the match is the only part in the emphasis style`() {
        val text = highlighted("Review launch plan", "plan", bold)
        assertEquals("Review launch plan", text.text)
        assertEquals(1, text.spanStyles.size)
        assertEquals("plan", text.text.substring(text.spanStyles[0].start, text.spanStyles[0].end))
    }

    @Test
    fun `a title with no match has no styled part`() {
        assertEquals(0, highlighted("Buy paper", "plan", bold).spanStyles.size)
    }
}
