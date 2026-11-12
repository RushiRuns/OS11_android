package com.os11.app.ui.features.goals

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.os11.app.service.goal.ObjectiveItem
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSButtonVariant
import com.os11.app.ui.components.OSProgressRing
import com.os11.app.ui.theme.OS11Theme
import com.os11.domain.logic.okr.ObjectiveStatus

private const val PERCENT = 100f
private val DialSize = 84.dp

/**
 * The top of the goal page, as drawn on the "Goal details with OS11 character" board (ADR-A16, D5): the title in the
 * display face, where and how often, a large ring with the percent, how it is going and the state pill, the notes, and
 * Check in (accent when a check-in is due).
 */
@Composable
internal fun GoalHeader(goal: ObjectiveItem, areaName: String?, ringColor: Color, onCheckIn: () -> Unit) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Column(modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp)) {
        Text(
            text = goal.title,
            style = type.largeTitle.copy(color = colors.textPrimary, fontSize = 30.sp, lineHeight = 33.sp),
        )
        Text(
            text = listOfNotNull(areaName, periodText(goal), cadenceText(goal.cadence)).joinToString(" · "),
            style = type.rowMeta.copy(color = colors.textSecondary),
            modifier = Modifier.padding(top = 6.dp),
        )
        Row(
            modifier = Modifier.padding(top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BigDial(percent = goal.progress, color = ringColor)
            Column {
                Text(
                    text = statusText(goal.health),
                    style = type.bodyLarge.copy(color = healthColor(goal.health), fontWeight = FontWeight.SemiBold),
                )
                stateText(goal)?.let { StatePill(label = it, tone = stateTone(goal.state)) }
            }
        }
        goal.notes?.takeIf { it.isNotBlank() }?.let {
            Text(
                text = it,
                style = type.description.copy(color = colors.textSecondary),
                modifier = Modifier.padding(top = 14.dp),
            )
        }
        if (goal.status == ObjectiveStatus.ACTIVE && goal.keyResults.isNotEmpty()) {
            // A quiet button on the grouped page needs a card behind it, or it nearly disappears.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
                    .clip(RoundedCornerShape(OS11Theme.radius.full))
                    .background(if (goal.due.isDue) Color.Transparent else colors.surfaceCard),
            ) {
                OSButton(
                    onClick = onCheckIn,
                    variant = if (goal.due.isDue) OSButtonVariant.Primary else OSButtonVariant.Secondary,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Check in", style = type.bodyLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp)) }
            }
        }
    }
}

@Composable
private fun BigDial(percent: Int, color: Color) {
    val colors = OS11Theme.colors

    Box(modifier = Modifier.size(DialSize), contentAlignment = Alignment.Center) {
        OSProgressRing(
            progress = percent / PERCENT,
            size = DialSize,
            strokeWidth = 7.dp,
            activeColor = color,
            trackColor = colors.progressTrack,
        )
        Text(
            text = "$percent%",
            style = OS11Theme.type.largeTitle.copy(
                color = colors.textPrimary,
                fontSize = 24.sp,
                lineHeight = 26.sp,
                letterSpacing = 0.sp,
            ),
        )
    }
}
