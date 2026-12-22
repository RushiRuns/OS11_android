package com.os11.app.ui.features.task

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.os11.app.ui.components.OSCheckbox
import com.os11.app.ui.components.OSIconButton
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSPriority
import com.os11.app.ui.components.OSTagDot
import com.os11.app.ui.components.OSTagDotVariant
import com.os11.app.ui.components.doneDescription
import com.os11.app.ui.components.osPriorityMark
import com.os11.app.ui.components.osPriorityMarkColor
import com.os11.app.ui.components.selectDescription
import com.os11.app.ui.theme.OS11Theme
import com.os11.domain.logic.scheduling.EstimateText
import com.os11.domain.logic.scheduling.LateLevel
import com.os11.domain.logic.scheduling.Lateness

private const val MAX_TAGS_ON_ROW = 2
private const val TITLE_MAX_LINES = 2
private val INDENT_PER_LEVEL = 16.dp
private val ROW_ICON = 20.dp

/**
 * Single task row (ADR-A16: calm, the title first, the circle on the left).
 *
 * - Density-aware minimum height: 44dp (Compact), 52dp (Comfortable), 60dp (Cozy)
 * - Swipe right: Complete; swipe left: When sheet; a visible alternative for each
 * - TalkBack custom actions for the swipe gestures
 * - Multi-select mode with a selection checkbox
 * - Circle checkbox (24dp, 48dp target, draws its own tick)
 * - Priority is a mark in front of the title (`!`, `!!`, `!!!`) and only when set; there is no priority bar
 * - A star shows only on starred tasks (stars are set from the actions sheet)
 * - The second line is drawn ONLY when there is something to show: date, project or area, subtasks, notes, tags
 *   as their shape plus name
 * - A hairline starts under the title, not at the screen edge
 * - [showAreaColor] (Planned): the project or area name has a small square in its area's colour
 * - Tree indent for subtasks, optional drag handle
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TaskRow(
    task: TaskUiModel,
    onCompletedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onStarClick: () -> Unit,
    modifier: Modifier = Modifier,
    onWhenClick: (() -> Unit)? = null,
    enableSwipe: Boolean = true,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onSelectionChange: ((Boolean) -> Unit)? = null,
    dragHandleModifier: Modifier = Modifier,
    showAreaColor: Boolean = false,
) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type

    // If swipe is enabled and not in selection mode, wrap in SwipeToDismissBox
    if (enableSwipe && !isSelectionMode) {
        val dismissState = rememberSwipeToDismissBoxState(
            confirmValueChange = { dismissValue ->
                when (dismissValue) {
                    SwipeToDismissBoxValue.StartToEnd -> {
                        // Swipe right -> Complete
                        onCompletedChange(!task.isCompleted)
                        false // spring back so item remains or updates cleanly
                    }
                    SwipeToDismissBoxValue.EndToStart -> {
                        // Swipe left -> When date picker
                        onWhenClick?.invoke()
                        false // spring back
                    }
                    SwipeToDismissBoxValue.Settled -> false
                }
            },
        )

        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = true,
            enableDismissFromEndToStart = onWhenClick != null,
            backgroundContent = {
                val direction = dismissState.dismissDirection
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.surfaceSidebar)
                        .padding(horizontal = spacing.s4),
                    contentAlignment = if (direction == SwipeToDismissBoxValue.StartToEnd) {
                        Alignment.CenterStart
                    } else {
                        Alignment.CenterEnd
                    },
                ) {
                    if (direction == SwipeToDismissBoxValue.StartToEnd) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = colors.accentText,
                                modifier = Modifier.size(ROW_ICON),
                            )
                            Text(
                                text = if (task.isCompleted) "Uncomplete" else "Complete",
                                style = type.meta.copy(color = colors.accentText),
                            )
                        }
                    } else if (direction == SwipeToDismissBoxValue.EndToStart) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                        ) {
                            Text(
                                text = "When",
                                style = type.meta.copy(color = colors.accentText),
                            )
                            Icon(
                                imageVector = Icons.Outlined.DateRange,
                                contentDescription = null,
                                tint = colors.accentText,
                                modifier = Modifier.size(ROW_ICON),
                            )
                        }
                    }
                }
            },
            modifier = modifier,
        ) {
            TaskRowContent(
                task = task,
                onCompletedChange = onCompletedChange,
                onClick = onClick,
                onLongClick = onLongClick,
                onStarClick = onStarClick,
                onWhenClick = onWhenClick,
                isSelectionMode = false,
                isSelected = false,
                onSelectionChange = null,
                dragHandleModifier = dragHandleModifier,
                showAreaColor = showAreaColor,
            )
        }
    } else {
        TaskRowContent(
            task = task,
            onCompletedChange = onCompletedChange,
            onClick = {
                if (isSelectionMode) {
                    onSelectionChange?.invoke(!isSelected)
                } else {
                    onClick()
                }
            },
            onLongClick = onLongClick,
            onStarClick = onStarClick,
            onWhenClick = onWhenClick,
            isSelectionMode = isSelectionMode,
            isSelected = isSelected,
            onSelectionChange = onSelectionChange,
            dragHandleModifier = dragHandleModifier,
            showAreaColor = showAreaColor,
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TaskRowContent(
    task: TaskUiModel,
    onCompletedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onStarClick: () -> Unit,
    onWhenClick: (() -> Unit)?,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onSelectionChange: ((Boolean) -> Unit)?,
    dragHandleModifier: Modifier,
    showAreaColor: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val layout = OS11Theme.layout
    val rowMinHeight = layout.taskHeight(OS11Theme.density)

    val indentPadding = INDENT_PER_LEVEL * task.indentDepth
    val gutter = spacing.s2
    // The hairline starts under the title: indent, gutter, the checkbox's touch target and the gap after it.
    val dividerInset = indentPadding + gutter + layout.minTouchTarget + spacing.s0_5
    val dividerColor = colors.hairline
    // A comfortable row is 52dp; denser or roomier densities move the content by half the difference.
    val densityShift = ((rowMinHeight - COMFORTABLE_ROW) / 2).coerceAtLeast(0.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = rowMinHeight)
            .background(if (isSelected) colors.surfaceSelected else colors.surfaceBase)
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .drawBehind {
                drawLine(
                    color = dividerColor,
                    start = Offset(dividerInset.toPx(), size.height),
                    end = Offset(size.width, size.height),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            .padding(start = indentPadding + gutter, top = densityShift)
            .semantics {
                // TalkBack Custom Accessibility Actions for every swipe gesture
                customActions = listOfNotNull(
                    CustomAccessibilityAction(
                        label = if (task.isCompleted) "Mark task incomplete" else "Mark task complete",
                    ) {
                        onCompletedChange(!task.isCompleted)
                        true
                    },
                    if (onWhenClick != null) {
                        CustomAccessibilityAction(label = "Set date (When)") {
                            onWhenClick()
                            true
                        }
                    } else {
                        null
                    },
                    CustomAccessibilityAction(label = "More actions") {
                        onLongClick()
                        true
                    },
                )
            },
        verticalAlignment = Alignment.Top,
    ) {
        // 1. Selection checkbox or completion checkbox
        if (isSelectionMode) {
            OSCheckbox(
                checked = isSelected,
                onCheckedChange = { onSelectionChange?.invoke(it) },
                contentDescription = selectDescription(task.title, isSelected),
            )
        } else {
            OSCheckbox(
                checked = task.isCompleted,
                onCheckedChange = onCompletedChange,
                contentDescription = doneDescription(task.title, task.isCompleted),
            )
        }

        Spacer(modifier = Modifier.width(spacing.s0_5))

        // 2. Title (with the priority mark when set) and the optional second line
        val priority = OSPriority.fromInt(task.priority)
        val mark = osPriorityMark(priority)
        val markColor = osPriorityMarkColor(priority)
        val title = remember(task.title, mark, markColor, task.isCompleted) {
            buildAnnotatedString {
                if (mark != null && !task.isCompleted) {
                    withStyle(SpanStyle(color = markColor, fontWeight = FontWeight.SemiBold)) { append("$mark ") }
                }
                append(task.title)
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = TITLE_TOP_PADDING, bottom = TITLE_BOTTOM_PADDING),
        ) {
            Text(
                text = title,
                style = type.taskTitle.copy(
                    color = if (task.isCompleted) colors.textSecondary else colors.textPrimary,
                    textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                ),
                maxLines = TITLE_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
            )

            // Second line: drawn ONLY when there is something to show
            if (task.hasSecondLine) {
                Spacer(modifier = Modifier.height(spacing.s0_5))
                TaskMetadataRow(task = task, showAreaColor = showAreaColor, onWhenClick = onWhenClick)
            }
            if (!task.waitingOn.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                WaitingPill(name = task.waitingOn)
            }
        }

        // 3. A pin (star) only on pinned tasks; tapping it unpins (pinning is in the actions sheet)
        if (task.isStarred && !isSelectionMode) {
            OSIconButton(
                onClick = onStarClick,
                contentDescription = "Unpin task",
                modifier = Modifier.padding(end = spacing.s1),
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = colors.star,
                    modifier = Modifier.size(ROW_ICON),
                )
            }
        } else {
            Spacer(modifier = Modifier.width(ROW_END_GUTTER))
        }

        // 4. Optional reorder drag handle
        if (dragHandleModifier != Modifier) {
            Box(
                modifier = dragHandleModifier
                    .size(layout.minTouchTarget)
                    .padding(end = spacing.s2),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Menu,
                    contentDescription = "Reorder task",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun TaskMetadataRow(task: TaskUiModel, showAreaColor: Boolean, onWhenClick: (() -> Unit)?) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val containerLabel = task.projectName ?: task.areaName
    // On Planned the place gets its area colour as a small square instead of joining the dotted text.
    val areaSquare = if (showAreaColor && containerLabel != null) task.areaColorIndex else null
    val dateLabel = dueLabel(task)
    val line = metadataLine(
        task,
        hasDate = dateLabel != null,
        includeContainer = areaSquare == null,
        containerLabel = containerLabel,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The date opens the date picker when tapped; a late task says how late, louder the later it is
        if (dateLabel != null) {
            val dateModifier = if (onWhenClick != null) {
                Modifier.clickable(role = Role.Button, onClickLabel = "Change date", onClick = onWhenClick)
            } else {
                Modifier
            }
            Text(
                text = dateLabel.text,
                style = type.label.copy(color = dateLabel.color, fontWeight = dateLabel.weight),
                maxLines = 1,
                modifier = dateModifier,
            )
        }
        // The text gives way first when the row is narrow
        if (line.isNotEmpty()) {
            Text(
                text = line,
                style = type.label.copy(color = colors.textSecondary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        if (areaSquare != null && containerLabel != null) {
            AreaLabel(label = containerLabel, colorIndex = areaSquare, startGap = if (line.isEmpty()) 0.dp else TAG_GAP)
        }
        RowTags(task)
    }
}

/** The date part of the second line: its text and how it is drawn. */
private class DueLabel(val text: String, val color: Color, val weight: FontWeight?)

/**
 * "Tomorrow", or "3d late" for a task past its day: quiet for one day, amber for two to four, red from five. The
 * same ageing as on the desktop.
 */
@Composable
private fun dueLabel(task: TaskUiModel): DueLabel? {
    val colors = OS11Theme.colors
    val formatted = task.formattedDueDate ?: return null
    val late = Lateness.label(task.lateDays)
    return when (Lateness.level(task.lateDays)) {
        LateLevel.NONE -> DueLabel(
            text = formatted,
            color = if (task.isOverdue) colors.textOverdue else colors.textSecondary,
            weight = null,
        )
        LateLevel.ONE_DAY -> DueLabel(late ?: formatted, colors.textSecondary, null)
        LateLevel.FEW_DAYS -> DueLabel(late ?: formatted, colors.warning, FontWeight.SemiBold)
        LateLevel.LONG -> DueLabel(late ?: formatted, colors.textOverdue, FontWeight.SemiBold)
    }
}

/**
 * "2/5 · Work · Note attached · 30m": subtasks done, where the task lives, the note flag and the estimate. When the
 * date comes first it is drawn apart (it is tappable), so the line starts with the dot.
 */
@Composable
private fun metadataLine(
    task: TaskUiModel,
    hasDate: Boolean,
    includeContainer: Boolean,
    containerLabel: String?,
): AnnotatedString = buildAnnotatedString {
    var first = !hasDate
    fun part(text: String) {
        append(if (first) "" else " \u00B7 ")
        first = false
        append(text)
    }
    task.subtaskProgress?.let { part(it) }
    if (includeContainer) containerLabel?.let { part(it) }
    if (task.hasNotes) part("Note attached")
    task.estimatedMinutes?.takeIf { it > 0 }?.let { part(EstimateText.format(it)) }
}

/** A project or area name with a small square in its area's colour (Planned). */
@Composable
private fun AreaLabel(label: String, colorIndex: Int, startGap: Dp) {
    val colors = OS11Theme.colors
    val palette = colors.areaColors
    Row(
        modifier = Modifier.padding(start = startGap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AREA_SQUARE_GAP),
    ) {
        Box(
            modifier = Modifier
                .size(AREA_SQUARE)
                .clip(RoundedCornerShape(2.dp))
                .background(palette[colorIndex % palette.size]),
        )
        Text(
            text = label,
            style = OS11Theme.type.label.copy(color = colors.textSecondary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Tags: the shape in the tag's color, then its name (the first two, then "+n"). */
@Composable
private fun RowTags(task: TaskUiModel) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    task.tagDots.take(MAX_TAGS_ON_ROW).forEach { tag ->
        Row(
            modifier = Modifier.padding(start = TAG_GAP),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TAG_SHAPE_GAP),
        ) {
            OSTagDot(
                color = colors.tags.fromNameOrHex(tag.colorHex),
                shape = tag.shape,
                variant = OSTagDotVariant.ProjectTree,
                contentDescriptionText = "Tag ${tag.name}, ${tag.shape.label}",
            )
            Text(
                text = tag.name,
                style = type.label.copy(color = colors.textSecondary),
                maxLines = 1,
            )
        }
    }
    val extraTags = task.tagDots.size - MAX_TAGS_ON_ROW
    if (extraTags > 0) {
        Text(
            text = "+$extraTags",
            style = type.label.copy(color = colors.textSecondary),
            maxLines = 1,
            modifier = Modifier.padding(start = TAG_GAP),
        )
    }
}

private val COMFORTABLE_ROW = 52.dp
private val TITLE_TOP_PADDING = 12.dp
private val TITLE_BOTTOM_PADDING = 10.dp
private val ROW_END_GUTTER = 20.dp
private val TAG_GAP = 8.dp
private val TAG_SHAPE_GAP = 4.dp
private val AREA_SQUARE = 8.dp
private val AREA_SQUARE_GAP = 5.dp

/** "Waiting on Sam": a small pill with a clock, under the title (the board's Project rows). */
@Composable
private fun WaitingPill(name: String) {
    val colors = OS11Theme.colors
    Row(
        modifier = Modifier
            .heightIn(min = 22.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(colors.surfaceChip)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = OSIcons.Clock,
            contentDescription = null,
            tint = colors.textPrimary,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = "Waiting on $name",
            style = OS11Theme.type.tab.copy(color = colors.textPrimary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
