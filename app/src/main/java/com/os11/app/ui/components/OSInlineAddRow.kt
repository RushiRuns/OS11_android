package com.os11.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.os11.app.ui.theme.OS11Theme

/**
 * The quiet "add" row at the end of a list (ADR-A16, D5): a plus in the place of the task circle, then a field. The
 * keyboard's Done key and the plus both add. Used for subtasks in the task sheet and for My Day.
 */
@Composable
fun OSInlineAddRow(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    addDescription: String,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = OSIcons.Plus,
    accentPlaceholder: Boolean = false,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val style = type.bodyLarge.copy(color = colors.textPrimary)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(48.dp)
                .height(24.dp)
                .clickable(role = Role.Button, onClick = onAdd)
                .semantics { contentDescription = addDescription },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.accentText,
                modifier = Modifier.size(22.dp),
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            textStyle = style,
            singleLine = true,
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onAdd() }),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = if (accentPlaceholder) {
                            style.copy(color = colors.accentText, fontWeight = FontWeight.Medium)
                        } else {
                            style.copy(color = colors.textSecondary)
                        },
                    )
                }
                inner()
            },
        )
    }
}
