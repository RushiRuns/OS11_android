package com.os11.app.ui.features.pomodoro

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.os11.app.service.pomodoro.PomodoroPhase
import com.os11.app.service.pomodoro.PomodoroStatus
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.theme.OS11Theme

@Composable
internal fun PomodoroControls(
    status: PomodoroStatus,
    phase: PomodoroPhase,
    onTogglePlayPause: () -> Unit,
    onReset: () -> Unit,
    onSkip: () -> Unit,
) {
    val colors = OS11Theme.colors
    val mainDescription = when (status) {
        PomodoroStatus.IDLE -> if (phase == PomodoroPhase.WORK) "Start Focus" else "Start Break"
        PomodoroStatus.RUNNING -> "Pause"
        PomodoroStatus.PAUSED -> "Resume"
        PomodoroStatus.COMPLETED -> "Next Phase"
    }
    val mainIcon = if (status == PomodoroStatus.RUNNING) OSIcons.Pause else OSIcons.Play

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundAction(OSIcons.Reset, "Reset timer", SmallAction, colors.surfaceChip, colors.textPrimary, onReset)
        RoundAction(mainIcon, mainDescription, BigAction, colors.accent, colors.textOnAccent, onTogglePlayPause)
        RoundAction(OSIcons.Skip, "Skip to next phase", SmallAction, colors.surfaceChip, colors.textPrimary, onSkip)
    }
}

private val SmallAction = 52.dp
private val BigAction = 72.dp

@Composable
private fun RoundAction(
    icon: ImageVector,
    description: String,
    size: Dp,
    container: Color,
    content: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(container)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = content, modifier = Modifier.size(size / 2.4f))
    }
}
