package com.os11.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

/**
 * Contrast helpers behind the palettes in Tokens.kt (WCAG 2.x relative luminance).
 * ThemeContrastTest checks the finished palettes; these helpers are what keep a user's own accent usable.
 */

/** Contrast ratio between [foreground] (blended over [background] if translucent) and [background]. */
fun contrastRatio(foreground: Color, background: Color): Float {
    val front = foreground.compositeOver(background).luminance()
    val back = background.luminance()
    return (max(front, back) + 0.05f) / (min(front, back) + 0.05f)
}

internal val OnAccentInk = Color(0xFF0B1B2B)

/** White or a deep ink, whichever reads better on [background]. Used for text and icons on filled accent areas. */
fun os11ReadableOn(background: Color): Color =
    if (contrastRatio(Color.White, background) >= contrastRatio(OnAccentInk, background)) Color.White else OnAccentInk

private fun bestTextContrastOn(fill: Color): Float =
    max(contrastRatio(Color.White, fill), contrastRatio(OnAccentInk, fill))

/** Moves [color] toward [toward] in 2% steps until it reaches [minRatio] against every color in [against]. */
internal fun ensureContrast(color: Color, against: List<Color>, minRatio: Float, toward: Color): Color {
    var step = 0
    while (step <= SEARCH_STEPS) {
        val candidate = lerp(color, toward, step / SEARCH_STEPS.toFloat())
        if (against.all { contrastRatio(candidate, it) >= minRatio }) return candidate
        step++
    }
    return toward
}

/**
 * A fill that is visible on every [surfaces] entry (3:1) and carries readable text (4.5:1). Moves the user's accent
 * toward [away] (white on dark, black on light) in 2% steps until both hold.
 */
internal fun fillAccent(requested: Color, surfaces: List<Color>, away: Color): Color {
    var step = 0
    while (step <= SEARCH_STEPS) {
        val candidate = lerp(requested, away, step / SEARCH_STEPS.toFloat())
        if (surfaces.all { contrastRatio(candidate, it) >= 3f } && bestTextContrastOn(candidate) >= 4.5f) {
            return candidate
        }
        step++
    }
    return away
}

private const val SEARCH_STEPS = 50
