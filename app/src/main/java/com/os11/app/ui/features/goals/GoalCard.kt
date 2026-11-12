package com.os11.app.ui.features.goals

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.os11.app.service.goal.KeyResultItem
import com.os11.app.service.goal.ObjectiveItem
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSButtonVariant
import com.os11.app.ui.components.OSIconButton
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSProgressBar
import com.os11.app.ui.components.OSProgressRing
import com.os11.app.ui.components.countText
import com.os11.app.ui.theme.OS11Theme
import com.os11.domain.logic.okr.ObjectiveStatus

private const val PERCENT = 100f
private const val PAUSED_ALPHA = 0.78f
private const val PILL_TINT = 0.12f
private val CardRadius = 20.dp
private val DialSize = 52.dp
private val TextEndSpace = 28.dp

/** The area a goal belongs to: its name for the meta line and its place in the area palette for the colour. */
internal data class GoalArea(val name: String, val colorIndex: Int)

/** What the card's controls do. */
@Suppress("LongParameterList")
internal class GoalCardActions(val onOpen: () -> Unit, val onCheckIn: () -> Unit, val onMenu: () -> Unit)

/**
 * One goal as the "Goals with OS11 character" board draws it (ADR-A16, D5): a ring with the percent in the area's
 * colour, the title, where and how often, a pill for what needs attention, one bar per key result, and a Check in
 * button that is accent when a check-in is due. A paused or archived goal is dimmed and has no bars or button.
 */
@Composable
internal fun GoalCard(goal: ObjectiveItem, area: GoalArea?, actions: GoalCardActions, modifier: Modifier = Modifier) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val palette = colors.areaColors
    val live = goal.status == ObjectiveStatus.ACTIVE
    val dimmed = goal.status == ObjectiveStatus.PAUSED || goal.status == ObjectiveStatus.ARCHIVED
    val tone = if (dimmed) colors.textTertiary else area?.let { palette[it.colorIndex % palette.size] } ?: colors.accent
    val titleColor = if (live) colors.textPrimary else colors.textSecondary

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CardRadius))
            .background(colors.surfaceCard)
            .clickable(role = Role.Button, onClick = actions.onOpen)
            .then(if (dimmed) Modifier.alpha(PAUSED_ALPHA) else Modifier),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ProgressDial(percent = goal.progress, color = tone, dimmed = dimmed)
                Column(modifier = Modifier.weight(1f).padding(end = TextEndSpace)) {
                    Text(goal.title, style = type.cardTitle.copy(color = titleColor))
                    Text(
                        goalMeta(goal, area?.name),
                        style = type.label.copy(color = colors.textSecondary),
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    // A finished or archived goal has nothing left to flag, whatever its pace was.
                    if (live || goal.status == ObjectiveStatus.PAUSED) {
                        stateText(goal)?.let { StatePill(label = it, tone = stateTone(goal.state)) }
                    }
                }
            }
            if (live && goal.keyResults.isNotEmpty()) {
                KeyResultBars(goal.keyResults, tone)
                CheckInButton(due = goal.due.isDue, onClick = actions.onCheckIn)
            }
        }
        OSIconButton(
            onClick = actions.onMenu,
            contentDescription = "Goal options",
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp),
        ) {
            Icon(OSIcons.More, contentDescription = null, tint = colors.textSecondary)
        }
    }
}

@Composable
private fun ProgressDial(percent: Int, color: Color, dimmed: Boolean) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Box(modifier = Modifier.size(DialSize), contentAlignment = Alignment.Center) {
        OSProgressRing(
            progress = percent / PERCENT,
            size = DialSize,
            strokeWidth = 5.dp,
            activeColor = color,
            trackColor = colors.progressTrack,
        )
        Text(
            text = "$percent%",
            style = type.largeTitle.copy(
                color = if (dimmed) colors.textSecondary else colors.textPrimary,
                fontSize = 15.sp,
                lineHeight = 18.sp,
                letterSpacing = 0.sp,
            ),
        )
    }
}

@Composable
internal fun StatePill(label: String, tone: StateTone) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val text = when (tone) {
        StateTone.Warning -> colors.priorityMarkHigh
        StateTone.Danger -> colors.textOverdue
        StateTone.Quiet -> colors.textSecondary
    }
    val fill = if (tone == StateTone.Quiet) colors.surfaceChip else text.copy(alpha = PILL_TINT)

    Row(
        modifier = Modifier
            .padding(top = 6.dp)
            .height(22.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(fill)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(text))
        Text(label, style = type.tab.copy(color = text, fontWeight = FontWeight.SemiBold))
    }
}

/** One bar per key result, side by side, each filled to that key result's progress. */
@Composable
private fun KeyResultBars(keyResults: List<KeyResultItem>, color: Color) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            keyResults.forEach { keyResult ->
                OSProgressBar(
                    progress = keyResult.progress / PERCENT,
                    modifier = Modifier.weight(1f),
                    activeColor = color,
                    trackColor = colors.progressTrack,
                )
            }
        }
        Text(
            countText(keyResults.size, "key result"),
            style = type.label.copy(color = colors.textSecondary),
        )
    }
}

@Composable
private fun CheckInButton(due: Boolean, onClick: () -> Unit) {
    OSButton(
        onClick = onClick,
        variant = if (due) OSButtonVariant.Primary else OSButtonVariant.Secondary,
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
    ) { Text("Check in", style = OS11Theme.type.bodyLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp)) }
}
