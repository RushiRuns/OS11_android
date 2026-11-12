package com.os11.app.ui.features.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.service.task.TaskItem
import com.os11.app.ui.components.OSCheckbox
import com.os11.app.ui.components.OSChip
import com.os11.app.ui.components.OSEmptyState
import com.os11.app.ui.components.OSIconButton
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSProgressRing
import com.os11.app.ui.components.OSSearchField
import com.os11.app.ui.components.doneDescription
import com.os11.app.ui.features.quickadd.QuickAddSheet
import com.os11.app.ui.features.task.TaskInteractionHost
import com.os11.app.ui.features.task.rememberTaskInteractions
import com.os11.app.ui.navigation.OS11Route
import com.os11.app.ui.theme.OS11Theme

/**
 * Search screen implementing FTS5 prefix search, grouped results (Actions and Tasks)
 * with contextual query snippets, and device-local recent searches.
 */
@Composable
fun SearchScreen(
    onNavigateBack: () -> Unit,
    onNavigate: (OS11Route) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing

    var showQuickAddSheet by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }

    // Opening Search puts the cursor in the field, so typing starts at once (one tap fewer).
    LaunchedEffect(Unit) { searchFocus.requestFocus() }
    val interactions = rememberTaskInteractions()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = spacing.s4),
    ) {
        Spacer(modifier = Modifier.height(spacing.s2))

        // Top Search Bar with Back Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            OSIconButton(
                onClick = onNavigateBack,
                contentDescription = "Navigate back",
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = OSIcons.ChevronLeft,
                    contentDescription = null,
                    tint = colors.accentText,
                )
            }

            OSSearchField(
                query = state.query,
                onQueryChange = { viewModel.onQueryChanged(it) },
                onSearch = { /* Instant debounced search */ },
                placeholder = "Search tasks, notes, actions...",
                modifier = Modifier.weight(1f).focusRequester(searchFocus),
            )
        }

        Spacer(modifier = Modifier.height(spacing.s3))

        // Main Content Area
        Box(modifier = Modifier.weight(1f)) {
            when {
                state.query.isBlank() -> {
                    RecentSearchesView(
                        recentSearches = state.recentSearches,
                        onSelectRecent = { viewModel.onRecentSelected(it) },
                        onRemoveRecent = { viewModel.removeRecentSearch(it) },
                        onClearAll = { viewModel.clearRecentSearches() },
                        onNavigate = onNavigate,
                    )
                }
                state.isSearching && state.tasks.isEmpty() && state.actions.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        OSProgressRing(progress = 0.5f, modifier = Modifier.size(32.dp))
                    }
                }
                state.tasks.isEmpty() && state.actions.isEmpty() -> {
                    OSEmptyState(
                        title = "No results found",
                        description = "No tasks or actions matched \"${state.query}\"",
                    )
                }
                else -> {
                    SearchResultsList(
                        query = state.query,
                        actions = state.actions,
                        tasks = state.tasks,
                        onActionClick = { action ->
                            when (action.kind) {
                                SearchActionKind.CreateTask -> showQuickAddSheet = true
                                SearchActionKind.Navigate -> action.targetRoute?.let { onNavigate(it) }
                            }
                        },
                        onTaskToggle = { viewModel.toggleTaskComplete(it) },
                        onTaskClick = { interactions.openDetail(it.id) },
                    )
                }
            }
        }
    }

    if (showQuickAddSheet) {
        QuickAddSheet(
            onDismissRequest = { showQuickAddSheet = false },
        )
    }

    TaskInteractionHost(interactions = interactions)
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = OS11Theme.type.label.copy(color = OS11Theme.colors.textSecondary, fontWeight = FontWeight.Medium),
        modifier = modifier,
    )
}

/** The rounded corners of one row of a card drawn row by row: only the first and the last row are rounded. */
private fun groupShape(index: Int, count: Int): RoundedCornerShape {
    val top = if (index == 0) CardRadius else 0.dp
    val bottom = if (index == count - 1) CardRadius else 0.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
private fun Hairline(start: Dp) {
    Box(modifier = Modifier.padding(start = start).fillMaxWidth().height(1.dp).background(OS11Theme.colors.hairline))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentSearchesView(
    recentSearches: List<String>,
    onSelectRecent: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearAll: () -> Unit,
    onNavigate: (OS11Route) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Column(modifier = modifier.fillMaxSize()) {
        if (recentSearches.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel("Recent searches")
                Box(
                    modifier = Modifier
                        .heightIn(min = OS11Theme.layout.minTouchTarget)
                        .clickable(role = Role.Button, onClick = onClearAll),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Clear all",
                        style = type.panelTitle.copy(color = colors.accentText, fontWeight = FontWeight.Medium),
                    )
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(CardRadius)).background(colors.surfaceCard),
            ) {
                recentSearches.forEachIndexed { index, query ->
                    if (index > 0) Hairline(start = 50.dp)
                    RecentRow(query = query, onSelect = { onSelectRecent(query) }, onRemove = { onRemoveRecent(query) })
                }
            }
        }

        SectionLabel("Quick navigation", modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OSChip(label = "My Day", onClick = { onNavigate(OS11Route.MyDay) })
            OSChip(label = "Inbox", onClick = { onNavigate(OS11Route.Inbox) })
            OSChip(label = "Planned", onClick = { onNavigate(OS11Route.Planned) })
            OSChip(label = "Important", onClick = { onNavigate(OS11Route.Important) })
            OSChip(label = "Browse", onClick = { onNavigate(OS11Route.Browse) })
        }
    }
}

@Composable
private fun RecentRow(query: String, onSelect: () -> Unit, onRemove: () -> Unit) {
    val colors = OS11Theme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = OS11Theme.layout.minTouchTarget)
            .clickable(role = Role.Button, onClick = onSelect)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(OSIcons.Clock, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
        Text(query, style = OS11Theme.type.bodyLarge.copy(color = colors.textPrimary), modifier = Modifier.weight(1f))
        OSIconButton(onClick = onRemove, contentDescription = "Remove $query") {
            Icon(OSIcons.Close, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun SearchResultsList(
    query: String,
    actions: List<SearchActionItem>,
    tasks: List<SearchTaskSnippet>,
    onActionClick: (SearchActionItem) -> Unit,
    onTaskToggle: (TaskItem) -> Unit,
    onTaskClick: (TaskItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (actions.isNotEmpty()) {
            item { SectionLabel("Actions", Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp)) }
            itemsIndexed(actions, key = { _, action -> action.id }) { index, action ->
                SearchActionRow(
                    action = action,
                    shape = groupShape(index, actions.size),
                    showDivider = index < actions.lastIndex,
                    onClick = { onActionClick(action) },
                )
            }
        }
        if (tasks.isNotEmpty()) {
            item { SectionLabel("Tasks (${tasks.size})", Modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp)) }
            itemsIndexed(tasks, key = { _, item -> item.task.id }) { index, item ->
                SearchTaskRow(
                    taskSnippet = item,
                    query = query,
                    shape = groupShape(index, tasks.size),
                    showDivider = index < tasks.lastIndex,
                    onToggle = { onTaskToggle(item.task) },
                    onClick = { onTaskClick(item.task) },
                )
            }
        }
    }
}

@Composable
private fun SearchActionRow(
    action: SearchActionItem,
    shape: RoundedCornerShape,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Column(modifier = Modifier.fillMaxWidth().clip(shape).background(colors.surfaceCard)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(colors.accentMuted),
                contentAlignment = Alignment.Center,
            ) {
                val icon = if (action.kind == SearchActionKind.CreateTask) OSIcons.Plus else OSIcons.ArrowRight
                Icon(icon, contentDescription = null, tint = colors.accentText, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = action.title,
                    style = type.bodyLarge.copy(color = colors.textPrimary, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                action.subtitle?.let { Text(it, style = type.label.copy(color = colors.textSecondary)) }
            }
            Icon(
                OSIcons.ArrowRight,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
        if (showDivider) Hairline(start = 66.dp)
    }
}

@Composable
private fun SearchTaskRow(
    taskSnippet: SearchTaskSnippet,
    query: String,
    shape: RoundedCornerShape,
    showDivider: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val task = taskSnippet.task
    val titleStyle = type.bodyLarge.copy(color = if (task.isCompleted) colors.textTertiary else colors.textPrimary)
    val emphasis = SpanStyle(color = colors.accentText, fontWeight = FontWeight.Bold)

    Column(modifier = Modifier.fillMaxWidth().clip(shape).background(colors.surfaceCard)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OSCheckbox(
                checked = task.isCompleted,
                onCheckedChange = { onToggle() },
                contentDescription = doneDescription(task.title, task.isCompleted),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = highlighted(task.title, query, emphasis),
                    style = titleStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                taskSnippet.snippet?.let {
                    Text(
                        text = it,
                        style = type.label.copy(color = colors.textSecondary),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
                task.dueDate?.let { Text(it, style = type.label.copy(color = colors.textSecondary)) }
            }
        }
        if (showDivider) Hairline(start = 58.dp)
    }
}

private val CardRadius = 18.dp
