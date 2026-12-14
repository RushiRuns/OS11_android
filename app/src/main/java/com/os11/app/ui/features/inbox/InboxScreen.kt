package com.os11.app.ui.features.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.service.tag.TagItem
import com.os11.app.ui.components.OSDatePickerSheet
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSInlineAddRow
import com.os11.app.ui.components.OSLargeTitle
import com.os11.app.ui.components.OSPriority
import com.os11.app.ui.components.OSPriorityPickerSheet
import com.os11.app.ui.components.OSScreenActions
import com.os11.app.ui.components.TagPickerSheet
import com.os11.app.ui.features.task.ReorderableTaskList
import com.os11.app.ui.features.task.TaskBulkActionBar
import com.os11.app.ui.features.task.TaskFilterOption
import com.os11.app.ui.features.task.TaskInteractionHost
import com.os11.app.ui.features.task.TaskSortFilterSheet
import com.os11.app.ui.features.task.TaskSortOption
import com.os11.app.ui.features.task.TaskViewModel
import com.os11.app.ui.features.task.rememberTaskInteractions
import com.os11.app.ui.features.task.rememberTickedRows
import com.os11.app.ui.navigation.LocalAddButtonHidden
import com.os11.app.ui.navigation.LocalNavigateToRoute
import com.os11.app.ui.navigation.LocalOpenProfileMenu
import com.os11.app.ui.navigation.OS11Route
import com.os11.app.ui.theme.OS11Theme
import kotlinx.collections.immutable.toImmutableList
import java.time.Instant

private val ListBottomSpace = 96.dp

private enum class InboxSheet { None, SortFilter, BulkDate, BulkPriority, BulkTag }

/**
 * Inbox, as drawn on the "Inbox with OS11 character" board (ADR-A16, D5): search and the profile, the large "Inbox"
 * with how many are left to sort, the top task on a card with four ways to send it on, the other tasks, and "New task"
 * as the last row. Select and Sort are quiet buttons on the line under the title.
 *
 * Still here from before: swipe right to complete and left for the When sheet (with visible alternatives), drag to
 * reorder (the handle at the end of a row, one write on drop), multi-select with the bulk bar, date picker, TalkBack
 * actions for every gesture.
 */
@Composable
fun InboxScreen(modifier: Modifier = Modifier, viewModel: TaskViewModel = hiltViewModel()) {
    val colors = OS11Theme.colors
    val navigate = LocalNavigateToRoute.current
    val openProfileMenu = LocalOpenProfileMenu.current

    val tasks by viewModel.inboxTasks.collectAsStateWithLifecycle()
    val isInboxLoading by viewModel.isInboxLoading.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val filterOption by viewModel.filterOption.collectAsStateWithLifecycle()
    val allTags by viewModel.allTags.collectAsStateWithLifecycle()
    val isSelectionMode by viewModel.isSelectionMode.collectAsStateWithLifecycle()
    val selectedTaskIds by viewModel.selectedTaskIds.collectAsStateWithLifecycle()
    val interactions = rememberTaskInteractions(viewModel)

    var openSheet by remember { mutableStateOf(InboxSheet.None) }
    var newTaskText by remember { mutableStateOf("") }

    // The card takes the first task that has not been sent to Anytime or Someday yet (those stay in the Inbox list).
    val ticked = rememberTickedRows()
    val shown = ticked.apply(tasks)
    val triage = if (isSelectionMode) {
        null
    } else {
        shown.firstOrNull { it.bucket == null && (!it.isCompleted || it.id in ticked.ids) }
    }
    val listTasks = remember(shown, triage?.id) {
        shown.filter { it.id != triage?.id }.toImmutableList()
    }
    val toSortCount = tasks.count { it.bucket == null && !it.isCompleted }
    val now = remember { Instant.now() }

    // The bulk bar uses the corner the add button sits in, so the button steps aside while selecting.
    val addButtonHidden = LocalAddButtonHidden.current
    DisposableEffect(isSelectionMode) {
        addButtonHidden.value = isSelectionMode
        onDispose { addButtonHidden.value = false }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            OSScreenActions(onSearch = { navigate(OS11Route.Search) }, onProfile = openProfileMenu)
            OSLargeTitle(
                title = "Inbox",
                subtitle = toSortSubtitle(toSortCount),
                trailing = {
                    QuietActions(
                        isSelectionMode = isSelectionMode,
                        onToggleSelect = {
                            if (isSelectionMode) viewModel.clearSelection() else viewModel.enterSelectionMode()
                        },
                        onSort = { openSheet = InboxSheet.SortFilter },
                    )
                },
            )

            ReorderableTaskList(
                tasks = listTasks,
                onCompletedChange = { task, completed ->
                    // Its place in the whole list, which still counts the task on the card above.
                    ticked.mark(shown, task.id, completed)
                    viewModel.toggleCompleted(task.id, completed)
                },
                onClick = { task ->
                    if (isSelectionMode) viewModel.toggleSelect(task.id) else interactions.openDetail(task.id)
                },
                onLongClick = { task -> interactions.openActions(task) },
                onStarClick = { task -> viewModel.toggleStarred(task.id, task.isStarred) },
                onWhenClick = { task -> interactions.openDatePicker(task.id) },
                onReorderDrop = { _, _, task, newOrder -> viewModel.reorderTask(task.id, newOrder) },
                isSelectionMode = isSelectionMode,
                selectedTaskIds = selectedTaskIds,
                onSelectionChange = { task, _ -> viewModel.toggleSelect(task.id) },
                isLoading = isInboxLoading,
                emptyTitle = "Inbox Zero",
                emptyDescription = "Capture everything on your mind. Move items to projects when ready.",
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = ListBottomSpace),
                header = triage?.let { top ->
                    {
                        InboxTriageCard(
                            task = top,
                            capturedLabel = InboxFormat.capturedLabel(top.createdAt, now),
                            routing = InboxRouting(
                                onToday = { viewModel.scheduleForToday(top.id) },
                                onAnytime = { viewModel.moveToBucket(top.id, "anytime") },
                                onSomeday = { viewModel.moveToBucket(top.id, "someday") },
                                onProject = { interactions.openMovePicker(listOf(top.id)) },
                            ),
                            onCompletedChange = {
                                ticked.mark(shown, top.id, it)
                                viewModel.toggleCompleted(top.id, it)
                            },
                            onOpen = { interactions.openDetail(top.id) },
                            onLongClick = { interactions.openActions(top) },
                        )
                    }
                },
                footer = if (isSelectionMode) {
                    null
                } else {
                    {
                        OSInlineAddRow(
                            value = newTaskText,
                            onValueChange = { newTaskText = it },
                            placeholder = "New task",
                            addDescription = "Save task",
                            icon = OSIcons.PlusCircle,
                            accentPlaceholder = true,
                            onAdd = {
                                if (newTaskText.isNotBlank()) {
                                    viewModel.createTask(newTaskText.trim())
                                    newTaskText = ""
                                }
                            },
                        )
                    }
                },
            )
        }

        if (isSelectionMode) {
            TaskBulkActionBar(
                selectedCount = selectedTaskIds.size,
                totalCount = tasks.size,
                onSelectAllToggle = { viewModel.toggleSelectAll(tasks.map { it.id }) },
                onComplete = { viewModel.bulkComplete(true) },
                onSetDate = { openSheet = InboxSheet.BulkDate },
                onMove = { interactions.openMovePicker(selectedTaskIds.toList()) },
                onTag = { openSheet = InboxSheet.BulkTag },
                onPriority = { openSheet = InboxSheet.BulkPriority },
                onTrash = { viewModel.bulkTrash() },
                onClose = { viewModel.clearSelection() },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    TaskInteractionHost(
        interactions = interactions,
        visibleTasks = tasks,
        supportsSelection = true,
    )

    InboxSheets(
        sheet = openSheet,
        onClose = { openSheet = InboxSheet.None },
        viewModel = viewModel,
        allTags = allTags,
        sortOption = sortOption,
        filterOption = filterOption,
    )
}

/** "5 to sort" with the count in the strong colour, or "Inbox zero". */
@Composable
private fun toSortSubtitle(count: Int): AnnotatedString {
    val colors = OS11Theme.colors
    val (number, words) = InboxFormat.toSortLabel(count)
    return buildAnnotatedString {
        if (number.isNotEmpty()) {
            withStyle(SpanStyle(color = colors.textPrimary, fontWeight = FontWeight.SemiBold)) { append(number) }
        }
        append(words)
    }
}

/** Select and Sort: visible buttons for what the old header icons did. */
@Composable
private fun QuietActions(isSelectionMode: Boolean, onToggleSelect: () -> Unit, onSort: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        QuietAction(
            label = if (isSelectionMode) "Done" else "Select",
            description = if (isSelectionMode) "Exit selection mode" else "Multi-select mode",
            onClick = onToggleSelect,
        )
        QuietAction(label = "Sort", description = "Sort and filter options", onClick = onSort)
    }
}

@Composable
private fun QuietAction(label: String, description: String, onClick: () -> Unit) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Text(
        text = label,
        style = type.rowMeta.copy(color = colors.accentText, fontWeight = FontWeight.Medium),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun InboxSheets(
    sheet: InboxSheet,
    onClose: () -> Unit,
    viewModel: TaskViewModel,
    allTags: List<TagItem>,
    sortOption: TaskSortOption,
    filterOption: TaskFilterOption,
) {
    when (sheet) {
        InboxSheet.None -> Unit
        InboxSheet.BulkDate -> OSDatePickerSheet(
            onDismissRequest = onClose,
            onDateSelected = { date, time ->
                viewModel.bulkSetDueDate(date, time)
                onClose()
            },
        )
        InboxSheet.BulkPriority -> OSPriorityPickerSheet(
            selectedPriority = OSPriority.None,
            onPrioritySelected = { priority ->
                viewModel.bulkSetPriority(priority.value)
                onClose()
            },
            onDismissRequest = onClose,
        )
        InboxSheet.BulkTag -> TagPickerSheet(
            tags = allTags,
            selectedTagIds = emptySet(),
            onTagToggled = { tagId ->
                viewModel.bulkAddTag(tagId)
                onClose()
            },
            onCreateTag = { _, _ -> },
            onDismissRequest = onClose,
        )
        InboxSheet.SortFilter -> TaskSortFilterSheet(
            selectedSort = sortOption,
            selectedFilter = filterOption,
            onSortSelected = { viewModel.setSort(it) },
            onFilterSelected = { viewModel.setFilter(it) },
            onDismissRequest = onClose,
        )
    }
}
