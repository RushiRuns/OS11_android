package com.os11.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.os11.app.ui.theme.OS11Theme

/**
 * OS11 Chip component for tags, date filters, and status badges.
 */
@Composable
fun OSChip(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    tintColor: Color? = null,
) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val radius = OS11Theme.radius
    val layout = OS11Theme.layout
    val type = OS11Theme.type

    // A quiet pill (ADR-A16). Plain chips have no outline; selected and tinted chips carry theirs.
    val shape = RoundedCornerShape(radius.full)
    val interactionSource = remember { MutableInteractionSource() }

    val bgColor = when {
        selected -> colors.surfaceSelected
        tintColor != null -> tintColor.copy(alpha = 0.12f)
        else -> colors.surfaceChip
    }

    val borderColor = when {
        selected -> colors.accent
        tintColor != null -> tintColor.copy(alpha = 0.30f)
        else -> Color.Transparent
    }

    val textColor = when {
        selected -> colors.accentText
        tintColor != null -> tintColor
        else -> colors.textPrimary
    }

    val clickableModifier = if (onClick != null) {
        Modifier
            .defaultMinSize(minHeight = layout.minTouchTarget)
            .clickable(
                role = Role.Button,
                interactionSource = interactionSource,
                indication = ripple(color = colors.surfaceHover),
                onClick = onClick,
            )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(clickableModifier)
            .clip(shape)
            .border(spacing.px, borderColor, shape)
            .background(bgColor)
            .padding(horizontal = spacing.s3, vertical = spacing.s2),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s1),
        ) {
            if (leadingContent != null) {
                leadingContent()
            }

            // A chip is one word group: at large font sizes it moves to the next line whole, never breaks inside.
            Text(
                text = label,
                style = type.chip.copy(color = textColor),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )

            if (trailingContent != null) {
                trailingContent()
            }
        }
    }
}

/**
 * A tag as a chip: its shape (circle, square, triangle or diamond) in its color, then its name. The shape carries the
 * identity as well as the color, so color is never the only signal.
 */
@Composable
fun OSTagChip(
    label: String,
    color: Color,
    shape: OSTagShape,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    OSChip(
        label = label,
        modifier = modifier,
        onClick = onClick,
        leadingContent = {
            OSTagDot(
                color = color,
                shape = shape,
                variant = OSTagDotVariant.ProjectTree,
                contentDescriptionText = "Tag ${shape.label}",
            )
        },
    )
}
