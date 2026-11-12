package com.os11.app.ui.features.inbox

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.os11.app.ui.components.OSCheckbox
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSPriority
import com.os11.app.ui.components.doneDescription
import com.os11.app.ui.components.osPriorityMark
import com.os11.app.ui.components.osPriorityMarkColor
import com.os11.app.ui.features.task.TaskUiModel
import com.os11.app.ui.theme.OS11Theme

private val CardRadius = 18.dp
private val ChipHeight = 36.dp
private val TargetHeight = 48.dp

/** Where the top Inbox task can be sent with one tap. */
class InboxRouting(
    val onToday: () -> Unit,
    val onAnytime: () -> Unit,
    val onSomeday: () -> Unit,
    val onProject: () -> Unit,
)

/**
 * The top Inbox task as the board draws it (ADR-A16, D5): on a quiet card, its ring in the accent colour, "Captured 2h
 * ago" under the title, and the four places it can go (Today, Anytime, Someday, Project) as chips.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun InboxTriageCard(
    task: TaskUiModel,
    capturedLabel: String?,
    routing: InboxRouting,
    onCompletedChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val priority = OSPriority.fromInt(task.priority)
    val mark = osPriorityMark(priority)
    val markColor = osPriorityMarkColor(priority)
    val title = buildAnnotatedString {
        if (mark != null) withStyle(SpanStyle(color = markColor, fontWeight = FontWeight.SemiBold)) { append("$mark ") }
        append(task.title)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(CardRadius))
            .background(colors.surfaceGroup)
            .padding(top = 4.dp, bottom = 14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(role = Role.Button, onClick = onOpen, onLongClick = onLongClick)
                .padding(start = 8.dp, end = 20.dp),
            verticalAlignment = Alignment.Top,
        ) {
            OSCheckbox(
                checked = task.isCompleted,
                onCheckedChange = onCompletedChange,
                contentDescription = doneDescription(task.title, task.isCompleted),
                uncheckedRing = colors.accent,
            )
            Spacer(modifier = Modifier.width(2.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 12.dp, bottom = 10.dp),
            ) {
                Text(
                    text = title,
                    style = type.taskTitle.copy(color = colors.textPrimary),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (capturedLabel != null) {
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(text = capturedLabel, style = type.label.copy(color = colors.textSecondary), maxLines = 1)
                }
            }
        }
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 58.dp, end = 14.dp, top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            RoutingChip(label = "Today", icon = OSIcons.Sun, onClick = routing.onToday)
            RoutingChip(label = "Anytime", icon = OSIcons.Layers, onClick = routing.onAnytime)
            RoutingChip(label = "Someday", icon = OSIcons.Archive, onClick = routing.onSomeday)
            RoutingChip(label = "Project", icon = OSIcons.Folder, neutral = true, onClick = routing.onProject)
        }
    }
}

@Composable
private fun RoutingChip(label: String, icon: ImageVector, onClick: () -> Unit, neutral: Boolean = false) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val content = if (neutral) colors.textPrimary else colors.accentText

    Box(
        modifier = Modifier
            .height(TargetHeight)
            .clip(RoundedCornerShape(TargetHeight / 2))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(ChipHeight)
                .clip(RoundedCornerShape(ChipHeight / 2))
                .background(if (neutral) colors.surfaceChip else colors.accentMuted)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
            Text(
                text = label,
                style = type.rowMeta.copy(color = content, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
            )
        }
    }
}
