package com.os11.app.ui.features.goals

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.os11.app.service.goal.ObjectiveItem
import com.os11.app.ui.theme.OS11Theme
import com.os11.domain.logic.okr.KeyResultStatus
import com.os11.domain.logic.okr.ObjectiveCadence
import com.os11.domain.logic.okr.ObjectiveListState
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Text for goals. The wording follows the desktop's goals screens. */
internal fun shortDate(iso: String): String = runCatching {
    LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
}.getOrDefault(iso)

internal fun periodText(goal: ObjectiveItem): String =
    goal.quarterLabel ?: "${shortDate(goal.periodStart)} to ${shortDate(goal.periodEnd)}"

internal fun cadenceText(cadence: ObjectiveCadence): String = when (cadence) {
    ObjectiveCadence.DAILY -> "Check in daily"
    ObjectiveCadence.WEEKLY -> "Check in weekly"
    ObjectiveCadence.BIWEEKLY -> "Check in every 2 weeks"
    ObjectiveCadence.MONTHLY -> "Check in monthly"
}

internal fun cadenceChoiceText(cadence: ObjectiveCadence): String = when (cadence) {
    ObjectiveCadence.DAILY -> "Daily"
    ObjectiveCadence.WEEKLY -> "Weekly"
    ObjectiveCadence.BIWEEKLY -> "Every 2 weeks"
    ObjectiveCadence.MONTHLY -> "Monthly"
}

internal fun statusText(status: KeyResultStatus?): String = when (status) {
    KeyResultStatus.ON_TRACK -> "On track"
    KeyResultStatus.AT_RISK -> "At risk"
    KeyResultStatus.OFF_TRACK -> "Off track"
    null -> "No check-in yet"
}

/** The one reason a goal row is highlighted, or null when there is nothing to flag. */
internal fun stateText(goal: ObjectiveItem): String? = when (goal.state) {
    ObjectiveListState.PAUSED -> "Paused"
    ObjectiveListState.ENDED -> "Period ended"
    ObjectiveListState.OVERDUE -> "Overdue by ${maxOf(1, goal.due.daysOverdue)}d"
    ObjectiveListState.DUE -> "Check-in due"
    ObjectiveListState.OFF_TRACK -> "Off track"
    ObjectiveListState.AT_RISK -> "At risk"
    ObjectiveListState.BEHIND_PACE -> "Behind pace"
    null -> null
}

@Composable
internal fun stateColor(state: ObjectiveListState?): Color {
    val colors = OS11Theme.colors
    return when (state) {
        ObjectiveListState.OVERDUE, ObjectiveListState.OFF_TRACK -> colors.danger
        ObjectiveListState.DUE, ObjectiveListState.AT_RISK, ObjectiveListState.BEHIND_PACE -> colors.warning
        else -> colors.textSecondary
    }
}

@Composable
internal fun healthColor(status: KeyResultStatus?): Color {
    val colors = OS11Theme.colors
    return when (status) {
        KeyResultStatus.ON_TRACK -> colors.success
        KeyResultStatus.AT_RISK -> colors.warning
        KeyResultStatus.OFF_TRACK -> colors.danger
        null -> colors.textTertiary
    }
}

/** 40 for 40.0, 2.5 for 2.5. */
internal fun formatNumber(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else "%.2f".format(Locale.US, value).trimEnd('0').trimEnd('.')

internal fun parseNumber(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()
