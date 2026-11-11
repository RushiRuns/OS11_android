package com.os11.app.ui.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Test

class TypeFontsTest {

    private val text = FontFamily.SansSerif
    private val display = FontFamily.Cursive
    private val mono = FontFamily.Monospace

    @Test
    fun `screen titles and big numbers use the display face, everything else the text face`() {
        val type = os11Type(family = text, displayFamily = display, mono = mono)

        assertEquals(display, type.viewTitle.fontFamily)
        assertEquals(display, type.subViewTitle.fontFamily)
        assertEquals(display, type.statNumber.fontFamily)

        assertEquals(text, type.panelTitle.fontFamily)
        assertEquals(text, type.taskTitle.fontFamily)
        assertEquals(text, type.body.fontFamily)
        assertEquals(text, type.meta.fontFamily)
        assertEquals(text, type.chip.fontFamily)
        assertEquals(text, type.sectionLabel.fontFamily)
        assertEquals(mono, type.mono.fontFamily)
    }

    @Test
    fun `without a display face everything uses the text face`() {
        val type = os11Type(family = text)
        assertEquals(text, type.viewTitle.fontFamily)
        assertEquals(text, type.statNumber.fontFamily)
    }

    @Test
    fun `display styles are bold and the font step scales sizes`() {
        val medium = os11Type(family = text, displayFamily = display, step = OS11FontStep.Md)
        val extra = os11Type(family = text, displayFamily = display, step = OS11FontStep.Xl)
        assertEquals(FontWeight.Bold, medium.viewTitle.fontWeight)
        assertEquals(FontWeight.Bold, medium.subViewTitle.fontWeight)
        val expected = medium.viewTitle.fontSize.value * OS11FontStep.Xl.multiplier
        assertEquals(expected, extra.viewTitle.fontSize.value, 0.001f)
    }
}
