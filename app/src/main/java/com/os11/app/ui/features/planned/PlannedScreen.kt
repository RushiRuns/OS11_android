package com.os11.app.ui.features.planned

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.os11.app.ui.components.OSEmptyState
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSInlineAddRow
import com.os11.app.ui.components.OSLargeTitle
import com.os11.app.ui.components.OSScreenActions
import com.os11.app.ui.components.calendar.WeekDayStrip
import com.os11.app.ui.features.task.TaskInteractionHost
import com.os11.app.ui.features.task.TaskRow
import com.os11.app.ui.features.task.TaskSelection
import com.os11.app.ui.features.task.TaskSelectionBar
import com.os11.app.ui.features.task.TaskUiModel
import com.os11.app.ui.features.task.completedSection
import com.os11.app.ui.features.task.rememberTaskInteractions
import com.os11.app.ui.features.task.rememberTaskSelection
import com.os11.app.ui.features.task.rememberTickedRows
import com.os11.app.ui.navigation.LocalNavigateToRoute
import com.os11.app.ui.navigation.LocalOpenProfileMenu
import com.os11.app.ui.navigation.OS11Route
import com.os11.app.ui.theme.OS11Theme
import kotlinx.collections.immutable.toImmutableList
import java.time.LocalDate

private val ListBottomSpace = 96.dp
private val EmptyStateHeight = 240.dp

/** What a Planned row can do; bundled so the section builder stays small. */
private class PlannedRowActions(
    val onCompletedChange: (String, Boolean) -> Unit,
    val onSelect: (TaskUiModel) -> Unit,
    val selection: TaskSelection,
    val onToggleStar: (String) -> Unit,
    val onWhen: (String) -> Unit,
)

/**
 * Planned, as drawn on the "Planned with OS11 character" board (ADR-A16, D5): search and the profile, the large
 * "Planned" with how many tasks this week, the week as seven days with marks under them, then Overdue, Today,
 * Tomorrow and Upcoming each under a coloured label. Rows show their area's colour. Moving between weeks and
 * "Show All" are quiet controls on the line under the title; adding a task is the last row.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlannedScreen(modifier: Modifier = Modifier, viewModel: PlannedViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = OS11Theme.colors
    val navigate = LocalNavigateToRoute.current
    val openProfileMenu = LocalOpenProfileMenu.current

    val interactions = rememberTaskInteractions()
    val selection = rememberTaskSelection(interactions)
    var quickAddText by remember { mutableStateOf("") }
    val today = remember { LocalDate.now() }
    val activeDate = state.selectedDate ?: today
    var showCompleted by rememberSaveable { mutableStateOf(false) }

    val ticked = rememberTickedRows()
    val overdue = ticked.split(state.overdueTasks, "overdue")
    val dueToday = ticked.split(state.todayTasks, "today")
    val dueTomorrow = ticked.split(state.tomorrowTasks, "tomorrow")
    val upcoming = ticked.split(state.upcomingTasks, "upcoming")
    val picked = ticked.split(state.filteredTasks, "picked")
    // The sections show what is still open; what is finished waits together at the end of the list.
    val openState = state.copy(
        overdueTasks = overdue.open.toImmutableList(),
        todayTasks = dueToday.open.toImmutableList(),
        tomorrowTasks = dueTomorrow.open.toImmutableList(),
        upcomingTasks = upcoming.open.toImmutableList(),
        filteredTasks = picked.open.toImmutableList(),
    )
    val done = if (state.selectedDate != null) {
        picked.done
    } else {
        overdue.done + dueToday.done + dueTomorrow.done + upcoming.done
    }
    val onCompletedChange = { id: String, completed: Boolean ->
        val sections = if (state.selectedDate != null) {
            listOf("picked" to openState.filteredTasks)
        } else {
            listOf(
                "overdue" to openState.overdueTasks,
                "today" to openState.todayTasks,
                "tomorrow" to openState.tomorrowTasks,
                "upcoming" to openState.upcomingTasks,
            )
        }
        val section = sections.firstOrNull { (_, tasks) -> tasks.any { it.id == id } }
        ticked.mark(section?.second.orEmpty(), id, completed, section?.first.orEmpty())
        viewModel.setCompleted(id, completed)
    }

    val actions = PlannedRowActions(
        onCompletedChange = onCompletedChange,
        onSelect = { interactions.openDetail(it.id) },
        selection = selection,
        onToggleStar = { viewModel.toggleStar(it) },
        onWhen = interactions::openDatePicker,
    )

    val visibleTasks = if (state.selectedDate != null) {
        state.filteredTasks
    } else {
        state.overdueTasks + state.todayTasks + state.tomorrowTasks + state.upcomingTasks
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase),
    ) {
        OSScreenActions(onSearch = { navigate(OS11Route.Search) }, onProfile = openProfileMenu)
        OSLargeTitle(
            title = "Planned",
            subtitle = weekSubtitle(state.weekTaskCount, state.referenceDate, today),
            trailing = {
                WeekControls(
                    showAll = state.selectedDate != null,
                    onShowAll = { viewModel.onDateSelected(null) },
                    onPrevious = { viewModel.onWeekOffsetChange(-1) },
                    onNext = { viewModel.onWeekOffsetChange(1) },
                )
            },
        )
        WeekDayStrip(
            referenceDate = state.referenceDate,
            selectedDate = state.selectedDate,
            markers = state.dayMarkers,
            onDateSelected = viewModel::onDateSelected,
        )

        // While the first load is in flight show nothing, not "Nothing scheduled".
        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize())
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = ListBottomSpace),
            ) {
                plannedContent(state = openState, today = today, actions = actions)
                completedSection(done, showCompleted, { showCompleted = !showCompleted }) { PlannedRow(it, actions) }
                item(key = "inline_add") {
                    OSInlineAddRow(
                        value = quickAddText,
                        onValueChange = { quickAddText = it },
                        placeholder = "New task for ${PlannedLogic.dayLabel(activeDate)}",
                        addDescription = "Add planned task",
                        icon = OSIcons.PlusCircle,
                        accentPlaceholder = true,
                        onAdd = {
                            if (quickAddText.isNotBlank()) {
                                viewModel.addTaskWithDate(quickAddText.trim(), activeDate.toString())
                                quickAddText = ""
                            }
                        },
                    )
                }
            }
        }
        TaskSelectionBar(selection = selection, interactions = interactions, visibleTasks = visibleTasks)
    }

    TaskInteractionHost(interactions = interactions, visibleTasks = visibleTasks)
}

@Composable
private fun weekSubtitle(count: Int, referenceDate: LocalDate, today: LocalDate): AnnotatedString {
    val colors = OS11Theme.colors
    val label = PlannedLogic.weekLabel(count, referenceDate, today)
    val number = count.toString()
    return buildAnnotatedString {
        if (label.startsWith(number)) {
            withStyle(SpanStyle(color = colors.textPrimary, fontWeight = FontWeight.SemiBold)) { append(number) }
            append(label.removePrefix(number))
        } else {
            append(label)
        }
    }
}

/** Show All (when a day is picked) and the two week arrows: visible buttons for what the old header had. */
@Composable
private fun WeekControls(showAll: Boolean, onShowAll: () -> Unit, onPrevious: () -> Unit, onNext: () -> Unit) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Row(verticalAlignment = Alignment.CenterVertically) {
        if (showAll) {
            Text(
                text = "Show All",
                style = type.rowMeta.copy(color = colors.accentText, fontWeight = FontWeight.Medium),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onShowAll)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
        WeekArrow(icon = OSIcons.ChevronLeft, description = "Previous week", onClick = onPrevious)
        WeekArrow(icon = OSIcons.ChevronRight, description = "Next week", onClick = onNext)
    }
}

@Composable
private fun WeekArrow(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = 48.dp, height = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = OS11Theme.colors.textSecondary,
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun LazyListScope.plannedContent(state: PlannedUiState, today: LocalDate, actions: PlannedRowActions) {
    if (state.selectedDate != null) {
        val picked = state.selectedDate
        if (state.filteredTasks.isEmpty()) {
            emptyState(title = "No tasks for this day")
        } else {
            sectionHeader(
                key = "picked",
                title = PlannedLogic.dayLabel(picked),
                trailing = state.filteredTasks.size.toString(),
                style = HeaderStyle.Quiet,
            )
            sectionRows(state.filteredTasks, actions)
        }
        return
    }
    val none = state.overdueTasks.isEmpty() && state.todayTasks.isEmpty() &&
        state.tomorrowTasks.isEmpty() && state.upcomingTasks.isEmpty()
    if (none) emptyState(title = "Nothing scheduled")
    if (state.overdueTasks.isNotEmpty()) {
        sectionHeader("overdue", "Overdue", state.overdueTasks.size.toString(), HeaderStyle.Overdue)
        sectionRows(state.overdueTasks, actions)
    }
    if (state.todayTasks.isNotEmpty()) {
        sectionHeader("today", "Today", PlannedLogic.dayLabel(today), HeaderStyle.Today)
        sectionRows(state.todayTasks, actions)
    }
    if (state.tomorrowTasks.isNotEmpty()) {
        sectionHeader("tomorrow", "Tomorrow", PlannedLogic.dayLabel(today.plusDays(1)), HeaderStyle.Quiet)
        sectionRows(state.tomorrowTasks, actions)
    }
    if (state.upcomingTasks.isNotEmpty()) {
        sectionHeader("upcoming", "Upcoming", state.upcomingTasks.size.toString(), HeaderStyle.Quiet)
        sectionRows(state.upcomingTasks, actions)
    }
}

private fun LazyListScope.emptyState(title: String) {
    item(key = "empty") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = EmptyStateHeight)
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            OSEmptyState(
                title = title,
                description = "Upcoming tasks with due dates will appear organized by date.",
            )
        }
    }
}

private enum class HeaderStyle { Overdue, Today, Quiet }

private fun LazyListScope.sectionHeader(key: String, title: String, trailing: String, style: HeaderStyle) {
    item(key = "header_$key", contentType = "section_header") {
        SectionHeader(title = title, trailing = trailing, style = style)
    }
}

private fun LazyListScope.sectionRows(tasks: List<TaskUiModel>, actions: PlannedRowActions) {
    items(
        items = tasks,
        key = { it.id },
        contentType = { "task_row" },
    ) { task ->
        PlannedRow(task, actions)
    }
}

@Composable
private fun PlannedRow(task: TaskUiModel, actions: PlannedRowActions) {
    TaskRow(
        task = task,
        onCompletedChange = { actions.onCompletedChange(task.id, it) },
        onClick = { actions.onSelect(task) },
        onLongClick = { actions.selection.onLongPress(task.id) },
        onStarClick = { actions.onToggleStar(task.id) },
        onWhenClick = { actions.onWhen(task.id) },
        isSelectionMode = actions.selection.isActive,
        isSelected = actions.selection.isSelected(task.id),
        onSelectionChange = { actions.selection.toggle(task.id) },
        showAreaColor = true,
    )
}

/** A coloured label on the left (Overdue red, Today in the accent) and a quiet count or date on the right. */
@Composable
private fun SectionHeader(title: String, trailing: String, style: HeaderStyle) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val tint = if (colors.isDark) DARK_TINT else LIGHT_TINT
    val (background, content) = when (style) {
        HeaderStyle.Overdue -> colors.textOverdue.copy(alpha = tint) to colors.textOverdue
        HeaderStyle.Today -> colors.accentMuted to colors.accentText
        HeaderStyle.Quiet -> colors.surfaceChip to colors.textPrimary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 26.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(background)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = title,
                style = type.label.copy(color = content, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
            )
        }
        Text(text = trailing, style = type.label.copy(color = colors.textSecondary), maxLines = 1)
    }
}

private const val DARK_TINT = 0.16f
private const val LIGHT_TINT = 0.10f
