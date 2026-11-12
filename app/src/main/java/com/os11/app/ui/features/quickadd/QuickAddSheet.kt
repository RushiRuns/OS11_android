package com.os11.app.ui.features.quickadd

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.view.Gravity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.ui.components.OSDatePickerSheet
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.theme.OS11Theme

private const val SCRIM_DIM = 0.2f
private val PanelRadius = 28.dp

/**
 * Add Task, as drawn on the "Adding a task with OS11 character" board (ADR-A16, D5, D6): a panel docked above the
 * keyboard, no title and no close button. The new row has the accent ring and the words the parser understood are
 * coloured as they are typed; what it found shows as small pills under the row; above the keyboard one bar holds
 * @ Area, / Project, # Tag, the date, the priority and the microphone. The keyboard's Done key (or the round button)
 * saves the task and leaves the row empty for the next one; Done at the top closes the panel.
 */
@Composable
fun QuickAddSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    initialText: String = "",
    defaultAreaId: String? = null,
    defaultProjectId: String? = null,
    viewModel: QuickAddViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = OS11Theme.colors
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var showDatePicker by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf(TextFieldValue(state.text)) }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) viewModel.onVoiceResult(spoken)
        }
    }

    LaunchedEffect(initialText) {
        if (initialText.isNotBlank()) viewModel.onTextChanged(initialText)
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    // Text that changes from outside the field (a suggestion, a chip, a removed pill, the voice result, a saved task)
    // puts the cursor at its end.
    LaunchedEffect(state.text) {
        if (field.text != state.text) field = TextFieldValue(state.text, selection = TextRange(state.text.length))
    }

    val save = { viewModel.submitTask(defaultAreaId, defaultProjectId) }
    val highlight = remember(state.parseResult, colors, state.projectAreaIndex, state.tagColors) {
        TokenHighlight(state.parseResult.matchedTokens, colors, state.projectAreaIndex, state.tagColors)
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setGravity(Gravity.BOTTOM)
            window?.setDimAmount(SCRIM_DIM)
        }

        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = PanelRadius, topEnd = PanelRadius))
                .background(colors.surfaceBase),
        ) {
            DoneRow(onDone = {
                keyboardController?.hide()
                onDismissRequest()
            })
            EntryRow(
                value = field,
                onValueChange = {
                    field = it
                    viewModel.onTextChanged(it.text)
                },
                highlight = highlight,
                canSave = state.text.isNotBlank() && !state.isSubmitting,
                onSave = { save() },
                focusRequester = focusRequester,
            )
            PreviewPills(
                state = state,
                onRemoveToken = viewModel::removeToken,
                modifier = Modifier.padding(start = 58.dp, end = 20.dp, top = 8.dp),
            )
            StatusLine(state = state)
            AddTaskChipBar(
                suggestions = state.suggestions,
                onSuggestion = viewModel::applySuggestion,
                onSign = { sign -> viewModel.onTextChanged(QuickAddFormat.append(state.text, sign)) },
                onDate = { showDatePicker = true },
                onPriority = { word -> viewModel.onTextChanged(QuickAddFormat.append(state.text, word)) },
                onVoice = { launchVoiceInput(speechLauncher) },
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }

    if (showDatePicker) {
        OSDatePickerSheet(
            onDismissRequest = { showDatePicker = false },
            onDateSelected = { date, time ->
                showDatePicker = false
                if (date != null) {
                    viewModel.onTextChanged(QuickAddFormat.append(state.text, QuickAddFormat.dateInsertion(date, time)))
                }
            },
        )
    }
}

@Composable
private fun DoneRow(onDone: () -> Unit) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 8.dp, top = 4.dp),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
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

/** The new row: the accent ring, the text with the understood words coloured, and the round save button. */
@Composable
private fun EntryRow(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    highlight: TokenHighlight,
    canSave: Boolean,
    onSave: () -> Unit,
    focusRequester: FocusRequester,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val style = type.taskTitle.copy(color = colors.textPrimary)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 11.dp, bottom = 2.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        NewTaskRing(modifier = Modifier.padding(top = 1.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester),
            textStyle = style,
            cursorBrush = SolidColor(colors.accent),
            minLines = 1,
            maxLines = 4,
            visualTransformation = highlight,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSave() }),
            decorationBox = { inner ->
                if (value.text.isEmpty()) {
                    Text(
                        text = "New task, @area, /project, #tag, dates",
                        style = style.copy(color = colors.textSecondary),
                        maxLines = 1,
                    )
                }
                inner()
            },
        )
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (canSave) colors.accent else colors.surfaceChip)
                .then(if (canSave) Modifier.clickable(role = Role.Button, onClick = onSave) else Modifier)
                .semantics { contentDescription = "Save and add another" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = OSIcons.Return,
                contentDescription = null,
                tint = if (canSave) colors.textOnAccent else colors.textDisabled,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** "Added "Call Dana"" after a save, or what went wrong; nothing otherwise. */
@Composable
private fun StatusLine(state: QuickAddUiState) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val message = state.errorMessage ?: state.lastAddedTitle?.let { "Added \"$it\"" }
    if (message == null) return

    Text(
        text = message,
        style = type.label.copy(color = if (state.errorMessage != null) colors.danger else colors.textSecondary),
        maxLines = 1,
        modifier = Modifier.padding(start = 58.dp, end = 20.dp, top = 8.dp),
    )
}

private fun launchVoiceInput(launcher: ActivityResultLauncher<Intent>) {
    try {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak task details...")
        }
        launcher.launch(intent)
    } catch (_: ActivityNotFoundException) {
        // Fallback gracefully on devices without speech recognizer
    }
}
