package com.os11.app.ui.features.task

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSButtonVariant
import com.os11.app.ui.components.OSChip
import com.os11.app.ui.components.OSSheet
import com.os11.app.ui.components.OSTextField
import com.os11.app.ui.theme.OS11Theme
import com.os11.domain.logic.scheduling.EstimateText

/**
 * Sets how long a task should take: a few quick choices, or any time typed ("45", "1h 30m", "1.5h"). [onConfirm] gets
 * the minutes, or null to take the estimate away. The caller closes the sheet from [onConfirm] or [onDismissRequest].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EstimateSheet(
    taskTitle: String,
    currentMinutes: Int?,
    onConfirm: (minutes: Int?) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors

    var text by remember { mutableStateOf(EstimateText.format(currentMinutes)) }
    val typed = EstimateText.parse(text)
    // Nothing typed is fine (it clears the estimate); text that cannot be read is not
    val unreadable = text.isNotBlank() && typed == null

    OSSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.s4, vertical = spacing.s2),
        ) {
            Text(
                text = "Estimate",
                style = type.panelTitle.copy(color = colors.textPrimary),
            )
            Text(
                text = taskTitle,
                style = type.meta.copy(color = colors.textSecondary),
                maxLines = 1,
                modifier = Modifier.padding(bottom = spacing.s3),
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                verticalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                EstimateText.PRESETS.forEach { minutes ->
                    OSChip(
                        label = EstimateText.format(minutes),
                        selected = typed == minutes,
                        onClick = { onConfirm(minutes) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(spacing.s3))
            OSTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "Or type a time, like 1h 30m",
                isError = unreadable,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (!unreadable) onConfirm(typed) }),
            )
            if (unreadable) {
                Text(
                    text = "Try 45, 1h or 1h 30m (up to 24 hours)",
                    style = type.meta.copy(color = colors.textOverdue),
                    modifier = Modifier.padding(top = spacing.s1),
                )
            }
            Spacer(modifier = Modifier.height(spacing.s4))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                if (currentMinutes != null) {
                    OSButton(
                        onClick = { onConfirm(null) },
                        variant = OSButtonVariant.Secondary,
                    ) {
                        Text("No estimate")
                    }
                }
                OSButton(
                    onClick = { onConfirm(typed) },
                    enabled = !unreadable,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (typed == null) "Clear estimate" else "Set ${EstimateText.format(typed)}")
                }
            }
            Spacer(modifier = Modifier.height(spacing.s4))
        }
    }
}
