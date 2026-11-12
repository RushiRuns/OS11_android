package com.os11.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.os11.app.ui.theme.OS11Colors
import com.os11.app.ui.theme.OS11Motion
import com.os11.app.ui.theme.OS11Theme

enum class OSPriority(val value: Int, val label: String) {
    None(0, "None"),
    Low(1, "Low"),
    Medium(2, "Medium"),
    High(3, "High"),
    Critical(4, "Critical"),
    ;

    companion object {
        fun fromInt(value: Int): OSPriority = when (value) {
            1 -> Low
            2 -> Medium
            3 -> High
            4 -> Critical
            else -> None
        }
    }
}

/**
 * The mark shown in front of a task title (ADR-A16): `!` medium, `!!` high, `!!!` critical. Low and none show no mark
 * on the row (low is set and seen in the task sheet). Pure so it can be tested.
 */
fun osPriorityMark(priority: OSPriority): String? = when (priority) {
    OSPriority.Medium -> "!"
    OSPriority.High -> "!!"
    OSPriority.Critical -> "!!!"
    OSPriority.None, OSPriority.Low -> null
}

/** Color of [osPriorityMark]: amber, orange (as on the boards), red; all pass 4.5:1 as text (ThemeContrastTest). */
fun osPriorityMarkColor(priority: OSPriority, colors: OS11Colors): Color = when (priority) {
    OSPriority.Medium -> colors.warning
    OSPriority.High -> colors.priorityMarkHigh
    OSPriority.Critical -> colors.priorityCritical
    OSPriority.None, OSPriority.Low -> Color.Unspecified
}

@Composable
fun osPriorityMarkColor(priority: OSPriority): Color = osPriorityMarkColor(priority, OS11Theme.colors)

/**
 * Priority bar component. Still used where a vertical bar fits (Day Plan, board cards, the priority picker); task
 * rows show [osPriorityMark] instead.
 *
 * Rules:
 * 1. Priority is a 2.5dp left border only. Never a badge, icon, or separate element.
 * 2. Critical priority pulses (alpha only, reduced-motion aware).
 */
@Composable
fun OSPriorityBar(priority: OSPriority, modifier: Modifier = Modifier) {
    if (priority == OSPriority.None) return

    val colors = OS11Theme.colors
    val layout = OS11Theme.layout
    val reduceMotion = OS11Theme.reduceMotion

    val baseColor = when (priority) {
        OSPriority.None -> colors.priorityNone
        OSPriority.Low -> colors.priorityLow
        OSPriority.Medium -> colors.priorityMedium
        OSPriority.High -> colors.priorityHigh
        OSPriority.Critical -> colors.priorityCritical
    }

    val alpha = if (priority == OSPriority.Critical && !reduceMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "PriorityPulse")
        val animatedAlpha by infiniteTransition.animateFloat(
            initialValue = 1.0f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = OS11Motion.CriticalPulse / 2,
                    easing = OS11Motion.EaseInOut,
                ),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "CriticalAlpha",
        )
        animatedAlpha
    } else {
        1.0f
    }

    Box(
        modifier = modifier
            .width(layout.priorityBorderWidth)
            .fillMaxHeight()
            .background(baseColor.copy(alpha = alpha)),
    )
}
