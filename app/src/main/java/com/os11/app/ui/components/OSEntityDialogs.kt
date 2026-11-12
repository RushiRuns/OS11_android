package com.os11.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.os11.app.ui.theme.OS11Theme

/** The colors offered for an area or project, as stored hex strings. */
val OS_ENTITY_COLORS: List<String> = listOf(
    "#FF6B6B",
    "#FF8800",
    "#FFC857",
    "#4CD964",
    "#1B88FF",
    "#7B61FF",
    "#FF5CAA",
    "#8E8E93",
)

private const val MAX_ICON_LENGTH = 4

/**
 * Edits the name, icon and color of an area or a project. [onConfirm] gets the trimmed name, the icon text (null when
 * empty) and the chosen color (null for none). The dialog closes itself after [onConfirm].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OSEditEntityDialog(
    title: String,
    initialName: String,
    initialIcon: String?,
    initialColor: String?,
    onConfirm: (name: String, icon: String?, color: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type

    var name by remember { mutableStateOf(initialName) }
    var icon by remember { mutableStateOf(initialIcon.orEmpty()) }
    var color by remember { mutableStateOf(initialColor) }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(OS11Theme.radius.sheet))
                .background(colors.surfaceRaised)
                .padding(spacing.s5),
        ) {
            Text(text = title, style = type.panelTitle.copy(color = colors.textPrimary))
            Spacer(modifier = Modifier.height(spacing.s3))
            OSTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "Name",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(spacing.s2))
            OSTextField(
                value = icon,
                onValueChange = { icon = it.take(MAX_ICON_LENGTH) },
                placeholder = "Icon (an emoji, optional)",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(spacing.s3))
            Text(text = "Color", style = type.sectionHeader.copy(color = colors.textSecondary))
            Spacer(modifier = Modifier.height(spacing.s2))
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                OS_ENTITY_COLORS.forEach { hex ->
                    ColorSwatch(
                        hex = hex,
                        selected = color == hex,
                        onClick = { color = if (color == hex) null else hex },
                    )
                }
            }
            Spacer(modifier = Modifier.height(spacing.s4))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                OSButton(
                    onClick = onDismiss,
                    variant = OSButtonVariant.Secondary,
                    modifier = Modifier.weight(1f),
                ) { Text("Cancel") }
                OSButton(
                    onClick = {
                        onConfirm(name.trim(), icon.trim().ifEmpty { null }, color)
                        onDismiss()
                    },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Save")
                }
            }
        }
    }
}

@Composable
private fun ColorSwatch(hex: String, selected: Boolean, onClick: () -> Unit) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing

    Box(
        modifier = Modifier
            .size(spacing.s8)
            .clip(CircleShape)
            .background(colors.tags.fromNameOrHex(hex))
            .border(
                width = if (selected) spacing.s0_5 else spacing.px,
                color = if (selected) colors.textPrimary else colors.borderSubtle,
                shape = CircleShape,
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = if (selected) "Color $hex, selected" else "Color $hex" },
    )
}

/** Asks before something is deleted. The caller says what will happen in [message]; Undo is offered afterwards. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OSConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(OS11Theme.radius.sheet))
                .background(colors.surfaceRaised)
                .padding(spacing.s5),
        ) {
            Text(text = title, style = type.panelTitle.copy(color = colors.textPrimary))
            Spacer(modifier = Modifier.height(spacing.s2))
            Text(text = message, style = type.body.copy(color = colors.textSecondary))
            Spacer(modifier = Modifier.height(spacing.s4))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OSButton(
                    onClick = onDismiss,
                    variant = OSButtonVariant.Secondary,
                    modifier = Modifier.weight(1f),
                ) { Text("Cancel") }
                OSButton(
                    onClick = {
                        onConfirm()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(confirmLabel)
                }
            }
        }
    }
}

@Preview(name = "Edit area", showBackground = true)
@Composable
private fun OSEditEntityDialogPreview() {
    OS11Theme {
        OSEditEntityDialog(
            title = "Edit area",
            initialName = "Work",
            initialIcon = "💼",
            initialColor = "#1B88FF",
            onConfirm = { _, _, _ -> },
            onDismiss = {},
        )
    }
}

@Preview(name = "Confirm delete", showBackground = true)
@Composable
private fun OSConfirmDialogPreview() {
    OS11Theme {
        OSConfirmDialog(
            title = "Delete project?",
            message = "Its 12 tasks go to Trash. You can undo this right after.",
            confirmLabel = "Delete",
            onConfirm = {},
            onDismiss = {},
        )
    }
}
