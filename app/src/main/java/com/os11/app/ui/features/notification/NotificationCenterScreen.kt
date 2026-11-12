package com.os11.app.ui.features.notification

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.service.notification.NotificationItem
import com.os11.app.ui.components.OSEmptyState
import com.os11.app.ui.components.OSIconButton
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSListHeader
import com.os11.app.ui.theme.OS11Theme

private val CardRadius = 18.dp

/**
 * Notification Center, as drawn on the "Notification Center with OS11 character" board (ADR-A16, D5): the My Day header
 * with how many are new and "Mark all read" / "Clear all" at the end of that line, then one grouped card of rows. A
 * new one has an accent dot, a bold title and a tinted icon for its kind; every row can be dismissed.
 */
@Composable
fun NotificationCenterScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    onTaskClick: (String) -> Unit = {},
    viewModel: NotificationCenterViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = OS11Theme.colors

    Column(modifier = modifier.fillMaxSize().background(colors.surfaceGroup)) {
        OSListHeader(
            title = "Notifications",
            subtitle = summaryLine(state.unreadCount, state.notifications.size, colors.textPrimary),
            onBack = onNavigateBack,
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (state.unreadCount > 0) {
                        TextAction("Mark all read", colors.accentText, "Mark all as read", viewModel::markAllAsRead)
                    }
                    if (state.notifications.isNotEmpty()) {
                        TextAction("Clear all", colors.textSecondary, "Clear all notifications", viewModel::clearAll)
                    }
                }
            },
        )

        if (state.notifications.isEmpty() && !state.isLoading) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                OSEmptyState(
                    title = "No notifications",
                    description = "You're all caught up! Reminders and alerts will appear here.",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            ) {
                itemsIndexed(items = state.notifications, key = { _, item -> item.id }) { index, item ->
                    NotificationRow(
                        item = item,
                        shape = groupShape(index, state.notifications.size),
                        showDivider = index < state.notifications.lastIndex,
                        onClick = {
                            if (!item.isRead) viewModel.markAsRead(item.id)
                            item.taskId?.let { onTaskClick(it) }
                        },
                        onDismiss = { viewModel.deleteNotification(item.id) },
                    )
                }
            }
        }
    }
}

/** "3 new" (bold), "All read", or nothing when there are no notifications. */
private fun summaryLine(unread: Int, total: Int, emphasis: Color): AnnotatedString? = when {
    unread > 0 -> buildAnnotatedString {
        withStyle(SpanStyle(color = emphasis, fontWeight = FontWeight.SemiBold)) { append("$unread new") }
    }
    total > 0 -> AnnotatedString("All read")
    else -> null
}

/** The rounded corners of one row of a card that is drawn row by row: only the first and last are rounded. */
private fun groupShape(index: Int, count: Int): RoundedCornerShape {
    val top = if (index == 0) CardRadius else 0.dp
    val bottom = if (index == count - 1) CardRadius else 0.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
private fun TextAction(label: String, color: Color, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = OS11Theme.layout.minTouchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = OS11Theme.type.panelTitle.copy(color = color, fontWeight = FontWeight.Medium))
    }
}

@Composable
private fun NotificationRow(
    item: NotificationItem,
    shape: RoundedCornerShape,
    showDivider: Boolean,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val kind = kindOf(item.type)
    val tone = toneOf(kind)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceCard)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "${item.title}: ${item.body}" },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 22.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tone.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = iconOf(kind),
                    contentDescription = null,
                    tint = tone,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = type.bodyLarge.copy(
                        color = colors.textPrimary,
                        fontWeight = if (item.isRead) FontWeight.Medium else FontWeight.SemiBold,
                    ),
                )
                Text(
                    text = item.body,
                    style = type.rowMeta.copy(color = colors.textSecondary),
                    modifier = Modifier.padding(top = 1.dp),
                )
                Text(
                    text = item.createdAt.take(DATE_TIME_LENGTH).replace("T", " "),
                    style = type.tab.copy(color = colors.textSecondary),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            OSIconButton(onClick = onDismiss, contentDescription = "Dismiss notification") {
                Icon(
                    OSIcons.Close,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (!item.isRead) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 7.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(colors.accent),
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 72.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.hairline),
            )
        }
    }
}

private const val DATE_TIME_LENGTH = 16

/** What a notification is about, which picks its icon and its tint. */
private enum class Kind { Reminder, Timer, Goal, Person, Other }

private fun kindOf(type: String): Kind = when (type.lowercase()) {
    "due", "reminder" -> Kind.Reminder
    "pomodoro" -> Kind.Timer
    "goal" -> Kind.Goal
    "collaboration", "follow_up" -> Kind.Person
    else -> Kind.Other
}

private fun iconOf(kind: Kind): ImageVector = when (kind) {
    Kind.Reminder -> OSIcons.Calendar
    Kind.Timer -> OSIcons.Clock
    Kind.Goal -> OSIcons.Target
    Kind.Person -> OSIcons.Person
    Kind.Other -> OSIcons.Info
}

@Composable
private fun toneOf(kind: Kind): Color {
    val colors = OS11Theme.colors
    val palette = colors.areaColors
    return when (kind) {
        Kind.Reminder, Kind.Person -> colors.accentText
        Kind.Timer -> colors.priorityMarkHigh
        Kind.Goal -> palette[0]
        Kind.Other -> palette[2 % palette.size]
    }
}
