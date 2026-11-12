package com.os11.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val DefaultGlyphSize = 22.dp
private val GlyphStroke = 2.dp
private val GlyphCorner = 6.dp

/**
 * A project's progress as a rounded square that fills from the bottom (ADR-A16). It is a square on purpose: a task
 * is a circle, a project is never mistaken for one. [progress] is 0f to 1f, [color] the project's or its area's color.
 */
@Composable
fun OSProjectGlyph(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = DefaultGlyphSize,
    strokeWidth: Dp = GlyphStroke,
    cornerRadius: Dp = GlyphCorner,
) {
    val clamped = progress.coerceIn(0f, 1f)
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "Project ${(clamped * PERCENT).roundToInt()} percent done" },
    ) {
        val stroke = strokeWidth.toPx()
        val corner = cornerRadius.toPx()
        val outerRadius = CornerRadius(corner, corner)

        // The fill: the inside of the square, clipped to its lower part.
        val square = Path().apply {
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = 0f,
                    top = 0f,
                    right = this@Canvas.size.width,
                    bottom = this@Canvas.size.height,
                    cornerRadius = outerRadius,
                ),
            )
        }
        val fillTop = this.size.height * (1f - clamped)
        val lower = Path().apply {
            addRect(
                androidx.compose.ui.geometry.Rect(
                    offset = Offset(0f, fillTop),
                    size = Size(this@Canvas.size.width, this@Canvas.size.height - fillTop),
                ),
            )
        }
        val filled = Path()
        filled.op(square, lower, PathOperation.Intersect)
        drawPath(filled, color)

        drawRoundRect(
            color = color,
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(this.size.width - stroke, this.size.height - stroke),
            cornerRadius = outerRadius,
            style = Stroke(width = stroke),
        )
    }
}

private const val PERCENT = 100
