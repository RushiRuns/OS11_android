package com.os11.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.os11.app.ui.theme.OS11AnimationSpecs
import com.os11.app.ui.theme.OS11Theme

// The tick's corners as fractions of the circle's diameter (left, middle, right).
private const val TICK_START_X = 0.27f
private const val TICK_START_Y = 0.52f
private const val TICK_MID_X = 0.44f
private const val TICK_MID_Y = 0.69f
private const val TICK_END_X = 0.74f
private const val TICK_END_Y = 0.33f

private const val UNCHECKED_SCALE = 0.85f
private const val PULSE_ALPHA = 0.35f
private const val PULSE_GROWTH = 0.6f
private const val TICK_STROKE_FACTOR = 1.5f

/**
 * OS11 checkbox (ADR-A16): a circle with a thin ring, 24dp visual, 48dp touch target.
 *
 * Completing draws the tick (it draws itself), fills the circle with a spring (permitted motion site 1) and sends one
 * soft ring outward. Reduced motion shows the final state at once. Haptics are the caller's job. [uncheckedRing]
 * recolours the empty ring (the Inbox's top task has an accent ring).
 */
@Composable
fun OSCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
    uncheckedRing: Color? = null,
) {
    val colors = OS11Theme.colors
    val layout = OS11Theme.layout
    val reduceMotion = OS11Theme.reduceMotion
    val interactionSource = remember { MutableInteractionSource() }

    val fill by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = OS11AnimationSpecs.fastTween(reduceMotion),
        label = "CheckboxFill",
    )
    // Site 1: spring overshoot on check.
    val scale by animateFloatAsState(
        targetValue = if (checked) 1f else UNCHECKED_SCALE,
        animationSpec = OS11AnimationSpecs.checkboxSpring(reduceMotion),
        label = "CheckboxScale",
    )
    val tick by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = OS11AnimationSpecs.defaultTween(reduceMotion),
        label = "CheckboxTick",
    )

    // One ring pulse per completion, never on first composition and never when the list just redraws checked rows.
    val pulse = remember { Animatable(1f) }
    var wasChecked by remember { mutableStateOf(checked) }
    LaunchedEffect(checked, reduceMotion) {
        if (checked && !wasChecked && !reduceMotion) {
            pulse.snapTo(0f)
            pulse.animateTo(1f, OS11AnimationSpecs.slowTween(reduceMotion))
        }
        wasChecked = checked
    }

    val visualSize = layout.checkboxSize
    val touchSize = layout.minTouchTarget
    val strokeWidth = layout.checkboxBorderWidth
    val tickPath = remember { Path() }
    val tickSegment = remember { Path() }
    val tickMeasure = remember { PathMeasure() }

    Box(
        modifier = modifier
            .size(touchSize)
            .clickable(
                enabled = enabled && onCheckedChange != null,
                role = Role.Checkbox,
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = touchSize / 2),
                onClick = { onCheckedChange?.invoke(!checked) },
            )
            .semantics {
                role = Role.Checkbox
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(touchSize)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = visualSize.toPx() / 2f
            val stroke = strokeWidth.toPx()

            if (pulse.value < 1f) {
                drawCircle(
                    color = colors.accent.copy(alpha = PULSE_ALPHA * (1f - pulse.value)),
                    radius = radius * (1f + PULSE_GROWTH * pulse.value),
                    center = center,
                    style = Stroke(width = stroke),
                )
            }
            if (fill > 0f) {
                drawCircle(
                    color = colors.accent.copy(alpha = fill),
                    radius = radius * scale,
                    center = center,
                )
            }
            drawCircle(
                color = lerp(uncheckedRing ?: colors.checkboxBorder, colors.accent, fill),
                radius = radius - stroke / 2f,
                center = center,
                style = Stroke(width = stroke),
            )
            if (tick > 0f) {
                val diameter = radius * 2f
                val left = center.x - radius
                val top = center.y - radius
                tickPath.reset()
                tickPath.moveTo(left + diameter * TICK_START_X, top + diameter * TICK_START_Y)
                tickPath.lineTo(left + diameter * TICK_MID_X, top + diameter * TICK_MID_Y)
                tickPath.lineTo(left + diameter * TICK_END_X, top + diameter * TICK_END_Y)
                tickMeasure.setPath(tickPath, false)
                tickSegment.reset()
                tickMeasure.getSegment(0f, tickMeasure.length * tick, tickSegment, true)
                drawPath(
                    path = tickSegment,
                    color = colors.textOnAccent,
                    style = Stroke(width = stroke * TICK_STROKE_FACTOR, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}
