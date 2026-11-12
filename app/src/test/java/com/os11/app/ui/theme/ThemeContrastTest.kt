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
    fun `chips and secondary buttons are readable on their own surface`() {
        for ((name, c) in palettes()) {
            check(name, c.textPrimary, c.surfaceChip, 4.5f, "text on chip")
            check(name, c.textSecondary, c.surfaceChip, 4.5f, "secondary text on chip")
            check(name, c.accentText, c.surfaceChip, 4.5f, "accent text on chip")
            check(name, c.textDisabled.copy(alpha = 1f), c.surfaceChip, 1.2f, "disabled text is visible at all")
        }
    }

    @Test
    fun `priority marks are readable text on the page and on rows`() {
        for ((name, c) in palettes()) {
            for (surface in listOf(c.surfaceBase, c.surfaceRaised, c.surfaceSelected.compositeOver(c.surfaceBase))) {
                check(name, c.warning, surface, 4.5f, "medium mark on $surface")
                check(name, c.priorityMarkHigh, surface, 4.5f, "high mark on $surface")
                check(name, c.textOverdue, surface, 4.5f, "overdue date on $surface")
                check(name, c.priorityCritical, surface, 4.5f, "critical mark on $surface")
            }
        }
    }

    @Test
    fun `danger buttons carry readable text`() {
        for ((name, c) in palettes()) {
            check(name, os11ReadableOn(c.danger), c.danger, 4.5f, "text on the danger button")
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
    fun `text and icons read on the board surfaces in both themes`() {
        for ((name, c) in palettes()) {
            // The search field only carries text; accent icons and text sit on the page and on cards.
            check(name, c.textPrimary, c.surfaceField, 4.5f, "primary text on a field")
            check(name, c.textSecondary, c.surfaceField, 4.5f, "secondary text on a field")
            for (surface in listOf(c.surfaceGroup, c.surfaceCard)) {
                check(name, c.textPrimary, surface, 4.5f, "primary text on $surface")
                check(name, c.textSecondary, surface, 4.5f, "secondary text on $surface")
                check(name, c.accent, surface, 3f, "accent icon on $surface")
                check(name, c.accentText, surface, 4.5f, "accent text on $surface")
            }
            check(name, c.textSecondary, c.surfaceChip, 4.5f, "secondary text on a chip")
        }
    }

    @Test
    fun `area colours and their tint carry text on a card in both themes`() {
        for ((name, c) in palettes()) {
            val tint = if (c.isDark) 0.14f else 0.10f
            for (area in c.areaColors) {
                check(name, area, c.surfaceCard, 3f, "area colour $area on a card")
                val header = area.copy(alpha = tint).compositeOver(c.surfaceCard)
                check(name, c.textPrimary, header, 4.5f, "primary text on the $area header")
                check(name, c.textSecondary, header, 4.5f, "secondary text on the $area header")
            }
        }
    }

    @Test
    fun `goal pills, notification icons and plan blocks carry their text and icons`() {
        for ((name, c) in palettes()) {
            // A state pill: its colour as text on its own 12% tint over a card (Goals, Goal details).
            for (tone in listOf(c.priorityMarkHigh, c.textOverdue, c.textSecondary)) {
                val pill = tone.copy(alpha = 0.12f).compositeOver(c.surfaceCard)
                check(name, tone, pill, 4.5f, "pill text $tone on its tint")
            }
            check(name, c.textOverdue, c.surfaceCard, 4.5f, "overdue number on a card")
            check(name, c.priorityMarkHigh, c.surfaceCard, 4.5f, "high mark on a card")
            // A notification kind icon sits on its 12% tint over a card; icons need 3:1.
            val kindTones = listOf(c.accentText, c.priorityMarkHigh, c.areaColors[0], c.areaColors[2])
            for (tone in kindTones) {
                val chip = tone.copy(alpha = 0.12f).compositeOver(c.surfaceCard)
                check(name, tone, chip, 3f, "notification icon $tone on its tint")
            }
            // A Day Plan block: text on its area (or accent) tint over the page.
            for (tone in c.areaColors + c.accent) {
                val block = tone.copy(alpha = 0.14f).compositeOver(c.surfaceBase)
                check(name, c.textPrimary, block, 4.5f, "block title on the $tone tint")
                check(name, c.textSecondary, block, 4.5f, "block time on the $tone tint")
            }
        }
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
