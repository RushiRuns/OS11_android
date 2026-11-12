package com.os11.app.ui.features.task

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSChip
import com.os11.app.ui.components.OSSheet
import com.os11.app.ui.components.OSTextField
import com.os11.app.ui.theme.OS11Theme

/** The follow-up choices, as days from today (null = no follow-up). */
private val FOLLOW_UPS = listOf(
    null to "No follow-up",
    1 to "Tomorrow",
    3 to "In 3 days",
    7 to "In a week",
)

/**
 * Asks who a task is waiting on, and when to follow up. [onConfirm] gets the trimmed name and the follow-up in days.
 * The caller closes the sheet from [onConfirm] or [onDismissRequest].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaitingOnSheet(
    taskTitle: String,
    onConfirm: (waitingOn: String, followUpInDays: Int?) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type
    val colors = OS11Theme.colors

    var name by remember { mutableStateOf("") }
    var followUpDays by remember { mutableStateOf<Int?>(null) }

    OSSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.s4, vertical = spacing.s2),
        ) {
            Text(
                text = "Waiting for",
                style = type.panelTitle.copy(color = colors.textPrimary),
            )
            Text(
                text = taskTitle,
                style = type.meta.copy(color = colors.textSecondary),
                maxLines = 1,
                modifier = Modifier.padding(bottom = spacing.s3),
            )
            OSTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "Who is this waiting on?",
            )
            Spacer(modifier = Modifier.height(spacing.s3))
            Text(text = "Follow up", style = type.sectionHeader.copy(color = colors.textSecondary))
            Spacer(modifier = Modifier.height(spacing.s2))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                FOLLOW_UPS.forEach { (days, label) ->
                    OSChip(label = label, selected = followUpDays == days, onClick = { followUpDays = days })
                }
            }
            Spacer(modifier = Modifier.height(spacing.s4))
            OSButton(
                onClick = { onConfirm(name.trim(), followUpDays) },
                enabled = name.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Start waiting")
            }
            Spacer(modifier = Modifier.height(spacing.s4))
        }
    }
}

@Preview(name = "Waiting for", showBackground = true)
@Composable
private fun WaitingOnSheetPreview() {
    OS11Theme {
        WaitingOnSheet(taskTitle = "Send the signed contract", onConfirm = { _, _ -> }, onDismissRequest = {})
    }
}
