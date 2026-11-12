package com.os11.app.ui.features.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSButtonVariant
import com.os11.app.ui.components.OSCheckbox
import com.os11.app.ui.components.OSChip
import com.os11.app.ui.components.OSDatePickerSheet
import com.os11.app.ui.components.OSEmptyState
import com.os11.app.ui.components.OSGlassMenu
import com.os11.app.ui.components.OSIconButton
import com.os11.app.ui.components.OSMenuItem
import com.os11.app.ui.components.OSPriority
import com.os11.app.ui.components.OSPriorityBar
import com.os11.app.ui.components.OSProgressBar
import com.os11.app.ui.components.OSProgressRing
import com.os11.app.ui.components.OSProjectGlyph
import com.os11.app.ui.components.OSSearchField
import com.os11.app.ui.components.OSSegmented
import com.os11.app.ui.components.OSSheet
import com.os11.app.ui.components.OSSnackbarHost
import com.os11.app.ui.components.OSSwitch
import com.os11.app.ui.components.OSTagChip
import com.os11.app.ui.components.OSTagDot
import com.os11.app.ui.components.OSTagDotVariant
import com.os11.app.ui.components.OSTagShape
import com.os11.app.ui.components.OSTextField
import com.os11.app.ui.components.OSTimeList
import com.os11.app.ui.components.osPriorityMark
import com.os11.app.ui.components.osPriorityMarkColor
import com.os11.app.ui.features.task.TagDotUiModel
import com.os11.app.ui.features.task.TaskRow
import com.os11.app.ui.features.task.TaskUiModel
import com.os11.app.ui.theme.OS11Density
import com.os11.app.ui.theme.OS11Theme
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch

/**
 * Debug-only Component Gallery screen.
 *
 * Renders every base component across every state for visual and accessibility audit.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ComponentGalleryScreen(modifier: Modifier = Modifier) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type

    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Interactive states
    var checkboxChecked by remember { mutableStateOf(false) }
    var switchChecked by remember { mutableStateOf(false) }
    var textValue by remember { mutableStateOf("") }
    var searchValue by remember { mutableStateOf("") }
    var selectedDensity by remember { mutableStateOf(OS11Density.Comfortable) }
    var selectedTime by remember { mutableStateOf("09:00") }

    // Dialog / Sheet states
    var showSheet by remember { mutableStateOf(false) }
    var showGlassMenu by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = spacing.s4, vertical = spacing.s6),
            verticalArrangement = Arrangement.spacedBy(spacing.s6),
        ) {
            // Header
            Column(verticalArrangement = Arrangement.spacedBy(spacing.s1)) {
                Text(
                    text = "Component Gallery",
                    style = type.viewTitle.copy(color = colors.textPrimary),
                )
                Text(
                    text = "Visual review for all design system primitives",
                    style = type.meta.copy(color = colors.textSecondary),
                )
            }

            // 1. Buttons
            GallerySection(title = "Buttons & Icon Buttons") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    OSButton(onClick = {}, variant = OSButtonVariant.Primary) {
                        Text("Primary")
                    }
                    OSButton(onClick = {}, variant = OSButtonVariant.Secondary) {
                        Text("Secondary")
                    }
                    OSButton(onClick = {}, variant = OSButtonVariant.Danger) {
                        Text("Danger")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    OSButton(onClick = {}, enabled = false) {
                        Text("Disabled")
                    }
                    OSIconButton(onClick = {}, contentDescription = "Add") {
                        Icon(Icons.Default.Add, contentDescription = null, tint = colors.accent)
                    }
                }
            }

            // 2. Checkboxes
            GallerySection(title = "Checkboxes (Spring Animation & 48dp Hit Area)") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s4),
                ) {
                    OSCheckbox(
                        checked = checkboxChecked,
                        onCheckedChange = { checkboxChecked = it },
                    )
                    Text(
                        text = if (checkboxChecked) "Completed (Spring fired)" else "Pending",
                        style = type.body.copy(color = colors.textPrimary),
                    )
                }
            }

            // 3. Inputs
            GallerySection(title = "Text Fields & Search Fields") {
                OSTextField(
                    value = textValue,
                    onValueChange = { textValue = it },
                    placeholder = "Type task title...",
                    modifier = Modifier.fillMaxWidth(),
                )
                OSSearchField(
                    query = searchValue,
                    onQueryChange = { searchValue = it },
                    onSearch = {},
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // 4. Priorities & Tags
            GallerySection(title = "Priority Left Borders & Tag Dots") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.height(32.dp)) {
                        OSPriorityBar(priority = OSPriority.Low)
                    }
                    Box(modifier = Modifier.height(32.dp)) {
                        OSPriorityBar(priority = OSPriority.Medium)
                    }
                    Box(modifier = Modifier.height(32.dp)) {
                        OSPriorityBar(priority = OSPriority.High)
                    }
                    Box(modifier = Modifier.height(32.dp)) {
                        OSPriorityBar(priority = OSPriority.Critical)
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    OSTagDot(
                        color = colors.tags.blue,
                        shape = com.os11.app.ui.components.OSTagShape.Circle,
                        variant = OSTagDotVariant.TaskRow,
                    )
                    OSTagDot(
                        color = colors.tags.green,
                        shape = com.os11.app.ui.components.OSTagShape.Square,
                        variant = OSTagDotVariant.TaskRow,
                    )
                    OSTagDot(
                        color = colors.tags.yellow,
                        shape = com.os11.app.ui.components.OSTagShape.Triangle,
                        variant = OSTagDotVariant.TaskRow,
                    )
                    OSTagDot(
                        color = colors.tags.red,
                        shape = com.os11.app.ui.components.OSTagShape.Diamond,
                        variant = OSTagDotVariant.TaskRow,
                    )
                }
            }

            // 5. Chips
            GallerySection(title = "Chips & Filters") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    OSChip(label = "Normal", onClick = {})
                    OSChip(label = "Selected", selected = true, onClick = {})
                    OSChip(label = "Overdue", tintColor = colors.danger, onClick = {})
                    OSChip(label = "Star", tintColor = colors.star, onClick = {})
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    OSTagChip(label = "billing", color = colors.tags.blue, shape = OSTagShape.Circle, onClick = {})
                    OSTagChip(label = "planning", color = colors.tags.purple, shape = OSTagShape.Diamond, onClick = {})
                    OSTagChip(label = "errands", color = colors.tags.orange, shape = OSTagShape.Triangle, onClick = {})
                    OSTagChip(label = "health", color = colors.tags.green, shape = OSTagShape.Square, onClick = {})
                }
            }

            // 5b. Priority marks and project glyphs
            GallerySection(title = "Priority marks & project glyphs") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s6),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(
                        OSPriority.Low,
                        OSPriority.Medium,
                        OSPriority.High,
                        OSPriority.Critical,
                    ).forEach { priority ->
                        val mark = osPriorityMark(priority)
                        Text(
                            text = if (mark != null) "$mark ${priority.label}" else "no mark (${priority.label})",
                            style = type.body.copy(
                                color = if (mark != null) osPriorityMarkColor(priority) else colors.textSecondary,
                            ),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s6),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OSProjectGlyph(progress = 0f, color = colors.tags.blue)
                    OSProjectGlyph(progress = 0.37f, color = colors.tags.purple)
                    OSProjectGlyph(progress = 0.6f, color = colors.tags.orange)
                    OSProjectGlyph(progress = 1f, color = colors.tags.green)
                }
            }

            // 5c. Task rows in every state
            GallerySection(title = "Task rows") {
                Column(modifier = Modifier.fillMaxWidth().background(colors.surfaceBase)) {
                    galleryTasks().forEach { task ->
                        TaskRow(
                            task = task,
                            onCompletedChange = {},
                            onClick = {},
                            onLongClick = {},
                            onStarClick = {},
                            enableSwipe = false,
                        )
                    }
                }
            }

            // 6. Switches & Segmented
            GallerySection(title = "Switches & Segmented") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s4),
                ) {
                    OSSwitch(
                        checked = switchChecked,
                        onCheckedChange = { switchChecked = it },
                    )
                    Text(
                        text = if (switchChecked) "Switch ON" else "Switch OFF",
                        style = type.body.copy(color = colors.textPrimary),
                    )
                }

                OSSegmented(
                    options = listOf(OS11Density.Compact, OS11Density.Comfortable, OS11Density.Cozy),
                    selectedOption = selectedDensity,
                    onOptionSelected = { selectedDensity = it },
                    labelProvider = { it.name },
                )
            }

            // 7. Progress
            GallerySection(title = "Progress Ring & Bar (Direct Canvas)") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s6),
                ) {
                    OSProgressRing(progress = 0.25f)
                    OSProgressRing(progress = 0.70f)
                    OSProgressRing(progress = 1.0f)
                }
                OSProgressBar(progress = 0.65f)
            }

            // 8. Triggers for Sheets, Menus & Snackbar
            GallerySection(title = "Sheets, Glass Menus & Undo Snackbar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    OSButton(
                        onClick = { showSheet = true },
                        variant = OSButtonVariant.Secondary,
                    ) {
                        Text("Show Sheet")
                    }
                    OSButton(
                        onClick = { showDatePicker = true },
                        variant = OSButtonVariant.Secondary,
                    ) {
                        Text("Set When")
                    }
                    OSButton(
                        onClick = {
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    message = "Task completed",
                                    actionLabel = "Undo",
                                )
                            }
                        },
                        variant = OSButtonVariant.Primary,
                    ) {
                        Text("Undo")
                    }
                }

                if (showGlassMenu) {
                    OSGlassMenu(
                        items = listOf(
                            OSMenuItem(title = "Dashboard", onClick = { showGlassMenu = false }),
                            OSMenuItem(title = "Settings", onClick = { showGlassMenu = false }),
                        ),
                    )
                } else {
                    OSButton(
                        onClick = { showGlassMenu = true },
                        variant = OSButtonVariant.Ghost,
                    ) {
                        Text("Toggle Glass Menu")
                    }
                }
            }

            // 9. Time List
            GallerySection(title = "15-Minute Time Interval Selector") {
                OSTimeList(
                    selectedTime = selectedTime,
                    onTimeSelected = { selectedTime = it },
                )
            }

            // 10. Empty State
            GallerySection(title = "Empty State") {
                OSEmptyState(
                    title = "Nothing to show",
                    description = "This is a preview of the shared empty state component.",
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = colors.accent,
                        )
                    },
                )
            }

            // 11. Task Row at Densities
            GallerySection(title = "Task Row (Density variants: 44dp, 52dp, 60dp)") {
                com.os11.app.ui.features.task.TaskRow(
                    task = com.os11.app.ui.features.task.TaskUiModel(
                        id = "gallery-1",
                        title = "Sample task with due date & project",
                        dueDate = "Tomorrow",
                        formattedDueDate = "Tomorrow",
                        projectName = "Launch OS11",
                        priority = 3,
                        subtaskProgress = "2/5",
                        hasNotes = true,
                    ),
                    onCompletedChange = {},
                    onClick = {},
                    onLongClick = {},
                    onStarClick = {},
                )
            }

            // 12. Note Editor
            GallerySection(title = "Note Editor") {
                com.os11.app.ui.components.note.NoteEditor(
                    initialText = "<h2>Sprint Notes</h2><p>Sanitized with Jsoup on save " +
                        "per <strong>ADR-A11</strong>.</p>",
                    onTextChanged = {},
                )
            }
        }

        // Active Sheet Modals
        if (showSheet) {
            OSSheet(onDismissRequest = { showSheet = false }) {
                Column(modifier = Modifier.padding(spacing.s4)) {
                    Text(
                        text = "OSSheet Preview",
                        style = type.panelTitle.copy(color = colors.textPrimary),
                    )
                    Spacer(modifier = Modifier.height(spacing.s2))
                    Text(
                        text = "Modal sheet with 12dp top corners, custom drag handle, and token colors.",
                        style = type.body.copy(color = colors.textSecondary),
                    )
                }
            }
        }

        if (showDatePicker) {
            OSDatePickerSheet(
                onDismissRequest = { showDatePicker = false },
                onDateSelected = {},
            )
        }

        // Snackbar host on top
        OSSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun GallerySection(title: String, content: @Composable () -> Unit) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = title.uppercase(),
            style = type.sectionLabel.copy(color = colors.textTertiary),
        )
        content()
    }
}

/** Sample rows for the gallery: plain, second line, overdue and high priority, busy, starred, completed. */
private fun galleryTasks(): List<TaskUiModel> {
    val billing = TagDotUiModel(id = "t1", name = "billing", colorHex = "blue", shape = OSTagShape.Circle)
    val planning = TagDotUiModel(id = "t2", name = "planning", colorHex = "purple", shape = OSTagShape.Diamond)
    val errands = TagDotUiModel(id = "t3", name = "errands", colorHex = "orange", shape = OSTagShape.Triangle)
    return listOf(
        TaskUiModel(id = "g1", title = "Buy printer paper"),
        TaskUiModel(
            id = "g2",
            title = "Send invoice to Dana",
            formattedDueDate = "Today, 15:30",
            projectName = "Acme",
            tagDots = persistentListOf(billing),
        ),
        TaskUiModel(
            id = "g3",
            title = "Review launch plan",
            priority = 3,
            formattedDueDate = "Yesterday",
            isOverdue = true,
            projectName = "Launch plan",
            tagDots = persistentListOf(planning),
        ),
        TaskUiModel(
            id = "g4",
            title = "Plan Q1 goals with the whole team and write it up properly",
            priority = 4,
            subtaskProgress = "2/5",
            hasNotes = true,
            areaName = "Personal",
            tagDots = persistentListOf(planning, errands, billing),
        ),
        TaskUiModel(id = "g5", title = "Call the bank", priority = 2, isStarred = true),
        TaskUiModel(id = "g6", title = "Book dentist", isCompleted = true),
    )
}
