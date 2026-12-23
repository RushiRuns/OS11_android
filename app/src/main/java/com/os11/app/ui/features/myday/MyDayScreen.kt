package com.os11.app.ui.features.myday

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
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
import com.os11.app.ui.components.OSMoreButton
import com.os11.app.ui.components.OSScreenActions
import com.os11.app.ui.features.task.TaskInteractionHost
import com.os11.app.ui.features.task.TaskRow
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
import com.os11.domain.logic.scheduling.EstimateText

private const val SUGGESTIONS_SHOWN = 5
private val ListBottomSpace = 96.dp
private val EmptyStateHeight = 280.dp

/**
 * My Day, as drawn on the "My Day with OS11 character" board (ADR-A16, D5): search and the profile, the large
 * "Today" with the date and how many are left, the open tasks, then "Show n completed". The inline add field and the
 * suggestions sit quietly at the end of the list. Day Plan is reached from Browse > More.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyDayScreen(modifier: Modifier = Modifier, viewModel: MyDayViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = OS11Theme.colors
    val navigate = LocalNavigateToRoute.current
    val openProfileMenu = LocalOpenProfileMenu.current

    var quickAddText by rememberSaveable { mutableStateOf("") }
    var showCompleted by rememberSaveable { mutableStateOf(false) }
    var menuExpanded by rememberSaveable { mutableStateOf(false) }
    val interactions = rememberTaskInteractions()
    val selection = rememberTaskSelection(interactions)
    val ticked = rememberTickedRows()
    val split = ticked.split(state.tasks)
    val row: @Composable (TaskUiModel) -> Unit = { task ->
        TaskRow(
            task = task,
            onCompletedChange = {
                ticked.mark(state.tasks, task.id, it)
                viewModel.setCompleted(task.id, it)
            },
            onClick = { interactions.openDetail(task.id) },
            onLongClick = { selection.onLongPress(task.id) },
            isSelectionMode = selection.isActive,
            isSelected = selection.isSelected(task.id),
            onSelectionChange = { selection.toggle(task.id) },
            onStarClick = { viewModel.toggleStar(task.id) },
            onWhenClick = { interactions.openDatePicker(task.id) },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase),
    ) {
        OSScreenActions(
            onSearch = { navigate(OS11Route.Search) },
            onProfile = openProfileMenu,
            extra = {
                // "Show estimates" lives here and nowhere else: the total is for planning the day
                Box {
                    OSMoreButton(description = "My Day options", onClick = { menuExpanded = true })
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text(if (state.showEstimates) "Hide estimates" else "Show estimates") },
                            onClick = {
                                menuExpanded = false
                                viewModel.setShowEstimates(!state.showEstimates)
                            },
                        )
                    }
                }
            },
        )
        OSLargeTitle(title = "Today", subtitle = headerSubtitle(state))

        // While the first load is in flight show nothing, not the empty state.
        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize())
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = ListBottomSpace),
            ) {
                items(items = split.open, key = { it.id }, contentType = { "task_row" }) { row(it) }
                if (state.tasks.isEmpty()) {
                    item(key = "empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(EmptyStateHeight)
                                .padding(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            OSEmptyState(
                                title = "Focus on today",
                                description = "Tasks you plan for today will appear here. " +
                                    "Add from suggestions or type below.",
                            )
                        }
                    }
                }
                completedSection(split.done, showCompleted, { showCompleted = !showCompleted }, row)
                item(key = "inline_add") {
                    OSInlineAddRow(
                        value = quickAddText,
                        onValueChange = { quickAddText = it },
                        placeholder = "Add task to My Day",
                        addDescription = "Add task",
                        onAdd = {
                            if (quickAddText.isNotBlank()) {
                                viewModel.addTaskToMyDay(quickAddText.trim())
                                quickAddText = ""
                            }
                        },
                    )
                }
                suggestionRows(state = state, viewModel = viewModel)
            }
        }
        TaskSelectionBar(selection = selection, interactions = interactions, visibleTasks = state.tasks)
    }

    TaskInteractionHost(interactions = interactions, visibleTasks = state.tasks)

    if (state.showRolloverSheet) {
        FreshStartSheet(
            today = state.logicalToday,
            titles = state.uncompletedYesterdayTasks.map { it.title },
            actions = FreshStartActions(
                onKeepForToday = { viewModel.handleRollover(keepForToday = true) },
                onBacklog = { viewModel.handleRollover(keepForToday = false) },
                onDecideLater = viewModel::dismissRollover,
            ),
        )
    }
}

@Composable
private fun headerSubtitle(state: MyDayUiState): AnnotatedString? {
    val colors = OS11Theme.colors
    val date = state.logicalToday.takeIf { it.isNotEmpty() }?.let { MyDayFormat.dateLabel(it) }
    val left = MyDayFormat.leftLabel(state.totalCount, state.completedCount)
    val planned = if (state.showEstimates && state.plannedMinutes > 0) {
        "${EstimateText.format(state.plannedMinutes)} planned"
    } else {
        null
    }
    if (date == null && left == null && planned == null) return null
    return buildAnnotatedString {
        date?.let { append(it) }
        if (date != null && left != null) append(" · ")
        left?.let {
            withStyle(SpanStyle(color = colors.textPrimary, fontWeight = FontWeight.SemiBold)) { append(it) }
        }
        planned?.let {
            if (date != null || left != null) append(" · ")
            append(it)
        }
    }
}

/** A quiet line in the list ("Suggestions (3)"), with an optional chevron at the end. */
@Composable
private fun QuietRow(label: String, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = type.rowMeta.copy(color = colors.textSecondary))
        trailing?.invoke()
    }
}

private fun LazyListScope.suggestionRows(state: MyDayUiState, viewModel: MyDayViewModel) {
    if (state.suggestions.isEmpty()) return

    item(key = "suggestions_toggle") {
        QuietRow(
            label = "Suggestions (${state.suggestions.size})",
            onClick = { viewModel.toggleSuggestionsExpanded() },
            trailing = {
                Icon(
                    imageVector = OSIcons.ChevronRight,
                    contentDescription = if (state.isSuggestionsExpanded) "Collapse" else "Expand",
                    tint = OS11Theme.colors.textTertiary,
                    modifier = Modifier.size(20.dp),
                )
            },
        )
    }
    if (state.isSuggestionsExpanded) {
        items(items = state.suggestions.take(SUGGESTIONS_SHOWN), key = { "suggestion_${it.id}" }) { suggestion ->
            val colors = OS11Theme.colors
            val type = OS11Theme.type
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(start = 20.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = suggestion.title,
                    style = type.bodyLarge.copy(color = colors.textPrimary),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(role = Role.Button) { viewModel.addSuggestionToMyDay(suggestion.id) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = OSIcons.Plus,
                        contentDescription = "Add to My Day",
                        tint = colors.accentText,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}
