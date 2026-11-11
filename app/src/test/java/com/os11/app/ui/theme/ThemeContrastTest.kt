package com.os11.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The palettes carry their own accessibility guarantee: text 4.5:1, icons and control outlines 3:1 (WCAG AA),
 * in both themes, for the default accent and for every accent preset in Settings > Appearance.
 */
class ThemeContrastTest {

    private val presetAccents = listOf(
        OS11DefaultAccent, // stored default, resolves to Sky
        Color(0xFF10B981), // Emerald
        Color(0xFF8B5CF6), // Purple
        Color(0xFFF59E0B), // Amber
        Color(0xFFF43F5E), // Rose
        Color(0xFF06B6D4), // Cyan
    )

    private fun palettes(): List<Pair<String, OS11Colors>> = presetAccents.flatMap { accent ->
        val label = "accent ${accent.value.toString(16)}"
        listOf(
            "dark, $label" to os11DarkColors(accent),
            "light, $label" to os11LightColors(accent),
        )
    }

    private fun check(name: String, foreground: Color, background: Color, minimum: Float, what: String) {
        val ratio = contrastRatio(foreground, background)
        assertTrue("$name: $what is %.2f:1, needs $minimum:1".format(ratio), ratio >= minimum)
    }

    private fun textSurfaces(c: OS11Colors) = listOf(c.surfaceBase, c.surfaceSidebar, c.surfaceRaised, c.surfaceOverlay)

    @Test
    fun `body text has 4_5 to 1 on every surface in both themes`() {
        for ((name, c) in palettes()) {
            for (surface in textSurfaces(c)) {
                check(name, c.textPrimary, surface, 4.5f, "primary text on $surface")
                check(name, c.textSecondary, surface, 4.5f, "secondary text on $surface")
            }
        }
    }

    @Test
    fun `placeholder text has 4_5 to 1 on the page and on fields`() {
        for ((name, c) in palettes()) {
            check(name, c.textPlaceholder, c.surfaceBase, 4.5f, "placeholder on base")
            check(name, c.textPlaceholder, c.surfaceRaised, 4.5f, "placeholder on raised")
        }
    }

    @Test
    fun `tertiary text has 3 to 1 on the page`() {
        for ((name, c) in palettes()) {
            check(name, c.textTertiary, c.surfaceBase, 3f, "tertiary text on base")
            check(name, c.textTertiary, c.surfaceRaised, 3f, "tertiary text on raised")
        }
    }

    @Test
    fun `text on accent fills has 4_5 to 1`() {
        for ((name, c) in palettes()) {
            check(name, c.textOnAccent, c.accent, 4.5f, "text on accent")
        }
    }

    @Test
    fun `accent text passes on the page and on its own tint`() {
        for ((name, c) in palettes()) {
            val tint = c.accentMuted.compositeOver(c.surfaceBase)
            check(name, c.accentText, c.surfaceBase, 4.5f, "accent text on base")
            check(name, c.accentText, c.surfaceRaised, 4.5f, "accent text on raised")
            check(name, c.accentText, tint, 4.5f, "accent text on accent tint")
            check(name, c.textLink, c.surfaceBase, 4.5f, "link on base")
        }
    }

    @Test
    fun `accent fills and checkbox outlines have 3 to 1 on the page`() {
        for ((name, c) in palettes()) {
            check(name, c.accent, c.surfaceBase, 3f, "accent on base")
            check(name, c.accent, c.surfaceRaised, 3f, "accent on raised")
            check(name, c.checkboxBorder, c.surfaceBase, 3f, "checkbox outline on base")
            check(name, c.checkboxBorder, c.surfaceRaised, 3f, "checkbox outline on raised")
        }
    }

    @Test
    fun `status colors pass as text and priority bars pass as graphics`() {
        for ((name, c) in palettes()) {
            for (surface in listOf(c.surfaceBase, c.surfaceRaised)) {
                check(name, c.success, surface, 4.5f, "success on $surface")
                check(name, c.warning, surface, 4.5f, "warning on $surface")
                check(name, c.danger, surface, 4.5f, "danger on $surface")
                check(name, c.info, surface, 4.5f, "info on $surface")
                check(name, c.star, surface, 3f, "star on $surface")
                check(name, c.priorityLow, surface, 3f, "priority low on $surface")
                check(name, c.priorityMedium, surface, 3f, "priority medium on $surface")
                check(name, c.priorityHigh, surface, 3f, "priority high on $surface")
                check(name, c.priorityCritical, surface, 3f, "priority critical on $surface")
            }
        }
    }

    @Test
    fun `all twelve tag colors have 3 to 1 on the page in both themes`() {
        for ((name, c) in palettes().take(2)) {
            for ((tagName, color) in c.tags.allNames.zip(c.tags.all)) {
                check(name, color, c.surfaceBase, 3f, "tag $tagName on base")
                check(name, color, c.surfaceRaised, 3f, "tag $tagName on raised")
            }
        }
    }

    @Test
    fun `default accent resolves to Sky in each theme and a custom accent is kept`() {
        assertEquals(OS11SkyLight, os11LightColors().accent)
        assertEquals(OS11SkyDark, os11DarkColors().accent)
        assertEquals(OS11SkyLight, os11ResolveAccent(OS11DefaultAccent, dark = false))
        assertEquals(OS11SkyDark, os11ResolveAccent(OS11DefaultAccent, dark = true))
        val emerald = Color(0xFF10B981)
        assertEquals(emerald, os11ResolveAccent(emerald, dark = true))
    }

    @Test
    fun `a too light accent is darkened on paper and a too dark accent is lightened on ink`() {
        val pale = Color(0xFFFFF3B0)
        val navy = Color(0xFF0A1A44)
        val onPaper = os11LightColors(pale)
        val onInk = os11DarkColors(navy)
        assertTrue(contrastRatio(onPaper.accent, onPaper.surfaceBase) >= 3f)
        assertTrue(contrastRatio(onInk.accent, onInk.surfaceBase) >= 3f)
        assertTrue(onPaper.accent != pale)
        assertTrue(onInk.accent != navy)
    }

    @Test
    fun `the two palettes are flagged and differ`() {
        assertTrue(os11DarkColors().isDark)
        assertTrue(!os11LightColors().isDark)
        assertTrue(os11LightColors().surfaceBase.red > os11DarkColors().surfaceBase.red)
    }

    @Test
    fun `theme mode parses stored values and falls back to system`() {
        assertEquals(OS11ThemeMode.System, OS11ThemeMode.fromDbValue(null))
        assertEquals(OS11ThemeMode.System, OS11ThemeMode.fromDbValue("nonsense"))
        assertEquals(OS11ThemeMode.Light, OS11ThemeMode.fromDbValue("light"))
        assertEquals(OS11ThemeMode.Dark, OS11ThemeMode.fromDbValue(" DARK "))
    }
}
