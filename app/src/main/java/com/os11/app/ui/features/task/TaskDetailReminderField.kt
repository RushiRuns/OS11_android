package com.os11.app.ui.features.task

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.os11.app.ui.components.OSChip
import com.os11.app.ui.components.OSDatePickerSheet
import com.os11.app.ui.theme.OS11Theme

// The Reminder field of the task sheet: the reminders, a delete for each, and the quick suggestions.

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReminderField(
    reminders: List<ReminderUiModel>,
    onAddReminder: ((ReminderChoice) -> Unit)?,
    onDeleteReminder: ((String) -> Unit)?,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    FieldRow(label = "Reminder") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            reminders.forEach { reminder ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = reminder.formattedRemindAt,
                        style = type.bodyLarge.copy(color = colors.textPrimary),
                        modifier = Modifier.weight(1f),
                    )
                    if (onDeleteReminder != null) {
                        ClearButton(description = "Delete reminder", onClick = { onDeleteReminder(reminder.id) })
                    }
                }
            }
            if (reminders.isEmpty() && onAddReminder == null) {
                Text(text = "None", style = type.bodyLarge.copy(color = colors.textSecondary))
            }
            if (onAddReminder != null) {
                ReminderSuggestions(onAddReminder = onAddReminder)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderSuggestions(onAddReminder: (ReminderChoice) -> Unit) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    var showReminderPicker by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var notificationsOn by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    // Android 13+ shows no notification until the person allows it, so ask when they first add a reminder.
    var pendingChoice by remember { mutableStateOf<ReminderChoice?>(null) }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) {
        notificationsOn = NotificationManagerCompat.from(context).areNotificationsEnabled()
        // The reminder is saved either way; the hint below explains if it cannot be shown.
        pendingChoice?.let(onAddReminder)
        pendingChoice = null
    }
    val addReminder: (ReminderChoice) -> Unit = { choice ->
        if (!notificationsOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pendingChoice = choice
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onAddReminder(choice)
        }
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SuggestionPill(label = "+ In 1 hour", onClick = { addReminder(ReminderChoice.InOneHour) })
        SuggestionPill(label = "+ Tomorrow 9 AM", onClick = { addReminder(ReminderChoice.TomorrowMorning) })
        SuggestionPill(label = "+ Pick date and time", onClick = { showReminderPicker = true })
    }
    if (!notificationsOn) {
        Text(
            text = "Notifications are off for OS11, so reminders will not appear.",
            style = type.label.copy(color = colors.textSecondary),
        )
        OSChip(
            label = "Open notification settings",
            onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            },
        )
    }
    if (showReminderPicker) {
        OSDatePickerSheet(
            onDismissRequest = { showReminderPicker = false },
            onDateSelected = { date, time ->
                showReminderPicker = false
                if (date != null) addReminder(ReminderChoice.At(date, time))
            },
        )
    }
}

/** The accent-tinted pill for a quick suggestion. */
@Composable
private fun SuggestionPill(label: String, onClick: () -> Unit) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(OS11Theme.radius.full))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 30.dp)
                .clip(RoundedCornerShape(OS11Theme.radius.full))
                .background(colors.accentMuted)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = type.label.copy(color = colors.accentText, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
            )
        }
    }
}
