package com.os11.app.ui.features.project

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.os11.app.service.project.ProjectItem
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSProjectGlyph
import com.os11.app.ui.theme.OS11Theme

private val CardRadius = 22.dp
private val GlyphSize = 32.dp
private val BarHeight = 6.dp
private const val DARK_TINT = 0.15f
private const val LIGHT_TINT = 0.11f
private const val TITLE_SIZE = 34f

private val ProjectStatuses = listOf("active", "on_hold", "completed", "archived")

/** "On hold" for "on_hold". */
internal fun statusLabel(status: String): String = status.replace('_', ' ').replaceFirstChar { it.uppercase() }

/**
 * The project's card at the top of the list, as the board draws it (ADR-A16, D5): tinted by the area's colour, the
 * area's name, the progress glyph beside the title in the display face, the description, and a progress bar with
 * "3 of 8". The status chip sits at the end of the first line; tapping it changes the status.
 */
@Composable
fun ProjectHeaderCard(
    project: ProjectItem?,
    areaName: String?,
    areaColorIndex: Int?,
    completed: Int,
    total: Int,
    onStatusChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val palette = colors.areaColors
    val accent = areaColorIndex?.let { palette[it % palette.size] } ?: colors.accent
    val progress = if (total > 0) completed.toFloat() / total else 0f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(CardRadius))
            .background(accent.copy(alpha = if (colors.isDark) DARK_TINT else LIGHT_TINT))
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (areaName != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(accent))
                    Text(text = areaName, style = type.label.copy(color = colors.textSecondary), maxLines = 1)
                }
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }
            project?.let { StatusChip(status = it.status, onStatusChange = onStatusChange) }
        }
        Row(
            modifier = Modifier.padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OSProjectGlyph(
                progress = progress,
                color = accent,
                size = GlyphSize,
                strokeWidth = 3.dp,
                cornerRadius = 10.dp,
            )
            Text(
                text = project?.name ?: "Project",
                style = type.largeTitle.copy(
                    color = colors.textPrimary,
                    fontSize = TITLE_SIZE.sp,
                    lineHeight = (
                        TITLE_SIZE *
                            1.1f
                        ).sp,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        project?.description?.takeIf { it.isNotBlank() }?.let { description ->
            Text(
                text = description,
                style = type.rowMeta.copy(color = colors.textSecondary),
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        if (total > 0) {
            Row(
                modifier = Modifier.padding(top = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ProgressBar(progress = progress, color = accent, modifier = Modifier.weight(1f))
                Text(
                    text = "$completed of $total",
                    style = type.label.copy(color = colors.textPrimary, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ProgressBar(progress: Float, color: Color, modifier: Modifier = Modifier) {
    val colors = OS11Theme.colors
    Box(
        modifier = modifier
            .height(BarHeight)
            .clip(RoundedCornerShape(BarHeight / 2))
            .background(colors.progressTrack),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(BarHeight)
                .clip(RoundedCornerShape(BarHeight / 2))
                .background(color),
        )
    }
}

/** The status as a small pill (like the board's "Waiting on" pill); tapping opens the four statuses. */
@Composable
private fun StatusChip(status: String, onStatusChange: (String) -> Unit) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    var expanded by remember { mutableStateOf(false) }

    Box {
        Row(
            modifier = Modifier
                .heightIn(min = 24.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceChip)
                .clickable(role = Role.Button) { expanded = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = statusLabel(status),
                style = type.tab.copy(color = colors.textPrimary),
                maxLines = 1,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ProjectStatuses.forEach { option ->
                DropdownMenuItem(
                    text = { Text(statusLabel(option)) },
                    leadingIcon = if (option == status) {
                        {
                            Icon(
                                OSIcons.CheckCircle,
                                contentDescription = "Current status",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onStatusChange(option)
                    },
                )
            }
        }
    }
}

/** A slim title for the Board, Timeline and Calendar views, which have no card: the name and "3 of 8". */
@Composable
fun ProjectCompactTitle(project: ProjectItem?, completed: Int, total: Int, modifier: Modifier = Modifier) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = project?.name ?: "Project",
            style = type.sectionTitle.copy(color = colors.textPrimary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (total > 0) {
            Text(text = "$completed of $total", style = type.label.copy(color = colors.textSecondary), maxLines = 1)
        }
    }
}
