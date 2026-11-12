package com.os11.app.ui.features.goals

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.os11.app.service.goal.ObjectiveItem
import com.os11.domain.logic.okr.ObjectiveListState
import com.os11.domain.logic.okr.ObjectiveStatus
import com.os11.domain.logic.okr.OkrDates

/** Text and tones for the Goals list, kept out of the composables so they can be tested. */
/** How loudly a goal's state pill speaks: a warning, a danger, or quietly. */
internal enum class StateTone { Warning, Danger, Quiet }

internal fun stateTone(state: ObjectiveListState?): StateTone = when (state) {
    ObjectiveListState.OVERDUE, ObjectiveListState.OFF_TRACK -> StateTone.Danger
    ObjectiveListState.DUE, ObjectiveListState.AT_RISK, ObjectiveListState.BEHIND_PACE -> StateTone.Warning
    ObjectiveListState.PAUSED, ObjectiveListState.ENDED, null -> StateTone.Quiet
}

/**
 * The quiet line under "Goals": "Q4 2026 · 2 active · 1 paused". The quarter is left out when [today] cannot be read,
 * and the active count carries [emphasis].
 */
internal fun goalsSubtitle(today: String, goals: List<ObjectiveItem>, emphasis: SpanStyle): AnnotatedString {
    val quarter = runCatching { OkrDates.quarterOf(today).label }.getOrNull()
    val active = goals.count { it.status == ObjectiveStatus.ACTIVE }
    val paused = goals.count { it.status == ObjectiveStatus.PAUSED }
    return buildAnnotatedString {
        if (quarter != null) append("$quarter · ")
        if (active == 0) {
            append("No active goals")
        } else {
            withStyle(emphasis) { append("$active active") }
        }
        if (paused > 0) append(" · $paused paused")
    }
}

/** "Work · Q4 2026 · Weekly": where a goal sits, for how long, and how often it is checked in. */
internal fun goalMeta(goal: ObjectiveItem, areaName: String?): String =
    listOfNotNull(areaName, periodText(goal), cadenceChoiceText(goal.cadence)).joinToString(" · ")
