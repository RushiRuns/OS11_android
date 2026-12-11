package com.os11.app.ui.features.task

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.os11.app.service.attachment.AttachmentItem
import com.os11.app.service.goal.KeyResultOption
import com.os11.app.service.note.NoteSanitizer
import com.os11.app.service.tag.TagItem
import com.os11.app.ui.components.OSCheckbox
import com.os11.app.ui.components.OSDatePickerSheet
import com.os11.app.ui.components.OSInlineAddRow
import com.os11.app.ui.components.OSPriority
import com.os11.app.ui.components.OSSheet
import com.os11.app.ui.components.TagPickerSheet
import com.os11.app.ui.components.doneDescription
import com.os11.app.ui.components.note.NoteEditor
import com.os11.app.ui.components.rememberDebouncedDraft
import com.os11.app.ui.theme.OS11Theme
import java.time.LocalDate

internal val SheetGutter = 20.dp
private val MinTarget = 48.dp
private val NoteStart = 58.dp
private const val SHEET_MAX_HEIGHT_FRACTION = 0.86f
private const val TITLE_LINE_FACTOR = 1.2f

/**
 * Task details sheet, as drawn on the "Task details, with OS11 character" board (ADR-A16, D5): where the task lives
 * and Done on top, the title in the display face, notes as a line under it, then one field per row (When, Reminder,
 * Repeat, Priority, Tags, Goal), then the subtasks. Every field keeps the control it had before.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskDetailSheet(
    title: String,
    notes: String?,
    dueDate: String?,
    dueTime: String?,
    priority: Int,
    isCompleted: Boolean,
    subtasks: List<TaskUiModel>,
    tags: List<TagItem> = emptyList(),
    allTags: List<TagItem> = emptyList(),
    onTitleChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onDueDateChange: (String?) -> Unit,
    onPriorityChange: (Int) -> Unit,
    onCompletedChange: (Boolean) -> Unit,
    onAddSubtask: (String) -> Unit,
    onSubtaskCompletedChange: (String, Boolean) -> Unit,
    onAddTag: ((String) -> Unit)? = null,
    onRemoveTag: ((String) -> Unit)? = null,
    onCreateTag: ((String, String?) -> Unit)? = null,
    recurrenceRule: String? = null,
    onRecurrenceRuleChange: ((String?) -> Unit)? = null,
    onRepeatWithTimeChange: ((String, String?) -> Unit)? = null,
    keyResultOptions: List<KeyResultOption> = emptyList(),
    keyResultId: String? = null,
    keyResultLabel: String? = null,
    onKeyResultChange: ((String?) -> Unit)? = null,
    reminders: List<ReminderUiModel> = emptyList(),
    onAddReminder: ((ReminderChoice) -> Unit)? = null,
    onDeleteReminder: ((String) -> Unit)? = null,
    attachments: List<AttachmentItem> = emptyList(),
    onAddFileAttachment: ((android.net.Uri) -> Unit)? = null,
    onAddLinkAttachment: ((url: String, title: String?) -> Unit)? = null,
    onOpenAttachment: ((AttachmentItem) -> Unit)? = null,
    onDeleteAttachment: ((String) -> Unit)? = null,
    breadcrumb: SheetBreadcrumb? = null,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = remember { LocalDate.now() }
    // The board leaves a strip of the page above the sheet, so a tall task never runs under the status bar.
    val maxContentHeight = (LocalConfiguration.current.screenHeightDp * SHEET_MAX_HEIGHT_FRACTION).dp

    // Local drafts, deliberately not keyed on the incoming values: the saved value echoes back through the
    // ViewModel, and re-keying on it reset the field mid-typing (lost and reordered characters). Edits are
    // saved after a short pause, and immediately when the sheet closes (see rememberDebouncedDraft).
    var currentTitle by remember { mutableStateOf(title) }
    val initialNotes = remember { notes ?: "" }
    val titleDraft = rememberDebouncedDraft<String>(onSave = onTitleChange)
    val notesDraft = rememberDebouncedDraft<String> { plain -> onNotesChange(NoteSanitizer.fromPlainText(plain)) }
    var currentPriority by remember(priority) { mutableIntStateOf(priority) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTagPicker by remember { mutableStateOf(false) }
    var showAddLinkDialog by remember { mutableStateOf(false) }
    var showPriorityChoices by remember { mutableStateOf(false) }
    var isAttachmentsExpanded by remember(attachments.isNotEmpty()) { mutableStateOf(attachments.isNotEmpty()) }
    var newSubtaskTitle by remember { mutableStateOf("") }

    val filePickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { onAddFileAttachment?.invoke(it) }
    }

    OSSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxContentHeight)
                .verticalScroll(rememberScrollState()),
        ) {
            SheetTopRow(breadcrumb = breadcrumb, onDone = onDismissRequest)

            TitleBlock(
                isCompleted = isCompleted,
                title = currentTitle,
                onCompletedChange = onCompletedChange,
                onTitleChange = {
                    currentTitle = it
                    titleDraft.update(it)
                },
            )

            NoteEditor(
                initialText = initialNotes,
                onTextChanged = { notesDraft.update(it) },
                placeholder = "Add notes",
                plain = true,
                modifier = Modifier.padding(start = NoteStart, end = SheetGutter, top = 8.dp, bottom = 16.dp),
            )

            Hairline(modifier = Modifier.padding(horizontal = SheetGutter))

            WhenField(
                dueDate = dueDate,
                dueTime = dueTime,
                today = today,
                onSetDateClick = { showDatePicker = true },
                onClearDueDate = { onDueDateChange(null) },
            )

            ReminderField(
                reminders = reminders,
                onAddReminder = onAddReminder,
                onDeleteReminder = onDeleteReminder,
            )

            RepeatField(
                recurrenceRule = recurrenceRule,
                hasDueDate = dueDate != null,
                onRecurrenceRuleChange = onRecurrenceRuleChange,
                dueTime = dueTime,
                onRepeatWithTimeChange = onRepeatWithTimeChange,
            )

            PriorityField(
                priority = OSPriority.fromInt(currentPriority),
                choicesShown = showPriorityChoices,
                onToggleChoices = { showPriorityChoices = !showPriorityChoices },
                onPriorityChange = { chosen ->
                    currentPriority = chosen.value
                    onPriorityChange(chosen.value)
                    showPriorityChoices = false
                },
            )

            TagsField(tags = tags, onAddTagClick = { showTagPicker = true })

            // Goal row: only when there is a goal to pick, or the task is already on one (so it can be cleared)
            if (onKeyResultChange != null && (keyResultOptions.isNotEmpty() || keyResultId != null)) {
                GoalField(
                    options = keyResultOptions,
                    currentKeyResultId = keyResultId,
                    currentLabel = keyResultLabel,
                    onChange = onKeyResultChange,
                )
            }

            SubtasksBlock(
                subtasks = subtasks,
                newSubtaskTitle = newSubtaskTitle,
                onNewSubtaskTitleChange = { newSubtaskTitle = it },
                onAddSubtask = {
                    if (newSubtaskTitle.isNotBlank()) {
                        onAddSubtask(newSubtaskTitle.trim())
                        newSubtaskTitle = ""
                    }
                },
                onSubtaskCompletedChange = onSubtaskCompletedChange,
            )

            AttachmentStrip(
                attachments = attachments,
                isExpanded = isAttachmentsExpanded,
                onToggleExpand = { isAttachmentsExpanded = !isAttachmentsExpanded },
                onAddFileClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                onAddLinkClick = { showAddLinkDialog = true },
                onOpenAttachment = { item -> onOpenAttachment?.invoke(item) },
                onDeleteAttachment = { id -> onDeleteAttachment?.invoke(id) },
                modifier = Modifier.padding(horizontal = SheetGutter, vertical = 8.dp),
            )

            Box(modifier = Modifier.height(24.dp))
        }
    }

    if (showDatePicker) {
        OSDatePickerSheet(
            onDismissRequest = { showDatePicker = false },
            onDateSelected = { selectedDate ->
                showDatePicker = false
                onDueDateChange(selectedDate)
            },
        )
    }

    if (showTagPicker) {
        TagPickerSheet(
            tags = allTags,
            selectedTagIds = tags.map { it.id }.toSet(),
            onTagToggled = { tagId ->
                if (tags.any { it.id == tagId }) {
                    onRemoveTag?.invoke(tagId)
                } else {
                    onAddTag?.invoke(tagId)
                }
            },
            onCreateTag = { name, parentId ->
                onCreateTag?.invoke(name, parentId)
            },
            onDismissRequest = { showTagPicker = false },
        )
    }

    if (showAddLinkDialog) {
        AddLinkSheet(
            onDismissRequest = { showAddLinkDialog = false },
            onAddLink = { url, title ->
                onAddLinkAttachment?.invoke(url, title)
            },
        )
    }
}

@Composable
private fun Hairline(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(OS11Theme.spacing.px)
            .background(OS11Theme.colors.hairline),
    )
}

/** Where the task lives (area / project) on the left, Done on the right. */
@Composable
private fun SheetTopRow(breadcrumb: SheetBreadcrumb?, onDone: () -> Unit) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(start = SheetGutter, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (breadcrumb == null) {
                Text(text = "Inbox", style = type.label.copy(color = colors.textSecondary))
            } else {
                val areaColor = breadcrumb.areaIndex?.let { colors.areaColors[it % colors.areaColors.size] }
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(areaColor ?: colors.textTertiary),
                )
                breadcrumb.area?.let {
                    Text(text = it, style = type.label.copy(color = colors.textSecondary), maxLines = 1)
                }
                if (breadcrumb.area != null && breadcrumb.project != null) {
                    Text(text = "/", style = type.label.copy(color = colors.textSecondary))
                }
                breadcrumb.project?.let {
                    Text(
                        text = it,
                        style = type.label.copy(color = colors.textPrimary, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onDone)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Done",
                style = type.bodyLarge.copy(color = colors.accentText, fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

@Composable
private fun TitleBlock(
    isCompleted: Boolean,
    title: String,
    onCompletedChange: (Boolean) -> Unit,
    onTitleChange: (String) -> Unit,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val style = type.sheetTitle.copy(color = colors.textPrimary)
    val lineHeight = if (style.lineHeight.isSpecified) style.lineHeight else style.fontSize * TITLE_LINE_FACTOR
    val lineGap = ((MinTarget - with(LocalDensity.current) { lineHeight.toDp() }) / 2).coerceAtLeast(0.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = SheetGutter),
        verticalAlignment = Alignment.Top,
    ) {
        OSCheckbox(
            checked = isCompleted,
            onCheckedChange = onCompletedChange,
            contentDescription = if (isCompleted) "Mark not done" else "Mark done",
        )
        BasicTextField(
            value = title,
            onValueChange = onTitleChange,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = MinTarget)
                .padding(start = 2.dp),
            textStyle = style,
            cursorBrush = SolidColor(colors.accent),
            decorationBox = { inner ->
                // The field is 48dp tall; the first line sits level with the ring.
                Box(modifier = Modifier.padding(vertical = lineGap)) {
                    if (title.isEmpty()) {
                        Text(text = "Task title", style = style.copy(color = colors.textTertiary))
                    }
                    inner()
                }
            },
        )
    }
}

@Composable
private fun SubtasksBlock(
    subtasks: List<TaskUiModel>,
    newSubtaskTitle: String,
    onNewSubtaskTitleChange: (String) -> Unit,
    onAddSubtask: () -> Unit,
    onSubtaskCompletedChange: (String, Boolean) -> Unit,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = SheetGutter, end = SheetGutter, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LabelPill(text = "Subtasks")
        Text(text = "${subtasks.size}", style = type.label.copy(color = colors.textSecondary))
    }

    subtasks.forEach { subtask ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MinTarget)
                .padding(start = 8.dp, end = SheetGutter),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OSCheckbox(
                checked = subtask.isCompleted,
                onCheckedChange = { onSubtaskCompletedChange(subtask.id, it) },
                contentDescription = doneDescription(subtask.title, subtask.isCompleted),
            )
            Text(
                text = subtask.title,
                style = type.bodyLarge.copy(
                    color = if (subtask.isCompleted) colors.textTertiary else colors.textPrimary,
                    textDecoration = if (subtask.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                ),
            )
        }
    }

    // Inline add: a plus in the ring's place, the field after it; Done on the keyboard adds.
    OSInlineAddRow(
        value = newSubtaskTitle,
        onValueChange = onNewSubtaskTitleChange,
        placeholder = "Add subtask",
        addDescription = "Add subtask",
        onAdd = onAddSubtask,
    )
}

/** The small grey label pill ("Subtasks") that opens a block under the field list. */
@Composable
internal fun LabelPill(text: String) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Box(
        modifier = Modifier
            .heightIn(min = 26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(colors.surfaceChip)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = type.label.copy(color = colors.textPrimary, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
        )
    }
}
