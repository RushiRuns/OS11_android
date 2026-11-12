package com.os11.app.ui.features.myday

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSButtonVariant
import com.os11.app.ui.components.OSSheet
import com.os11.app.ui.theme.OS11Theme

private val ListMaxHeight = 260.dp
private val BigButtonHeight = 52.dp

/** What the three buttons do. */
@Suppress("LongParameterList")
internal class FreshStartActions(
    val onKeepForToday: () -> Unit,
    val onBacklog: () -> Unit,
    val onDecideLater: () -> Unit,
)

/**
 * The midnight prompt, as drawn on the "Fresh start" board (ADR-A16, D5): a small sun and the date, the large title,
 * how many tasks from yesterday are still open and which, then keep them for today, send them back to the backlog, or
 * decide later. [titles] are the open tasks; a long list scrolls inside the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FreshStartSheet(today: String, titles: List<String>, actions: FreshStartActions) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    OSSheet(onDismissRequest = actions.onDecideLater) {
        Column(modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            Row(
                modifier = Modifier.padding(top = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(colors.sun))
                Text(MyDayFormat.freshStartDateLine(today), style = type.label.copy(color = colors.textSecondary))
            }
            Text(
                text = "Fresh start",
                style = type.largeTitle.copy(color = colors.textPrimary, fontSize = 34.sp, lineHeight = 36.sp),
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = MyDayFormat.staleCountLine(titles.size),
                style = type.description.copy(color = colors.textSecondary),
                modifier = Modifier.padding(top = 8.dp),
            )
            OpenTasks(titles)
            FreshStartButtons(count = titles.size, actions = actions)
        }
    }
}

@Composable
private fun OpenTasks(titles: List<String>) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Column(
        modifier = Modifier
            .padding(top = 18.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceGroup)
            .heightIn(max = ListMaxHeight)
            .verticalScroll(rememberScrollState()),
    ) {
        titles.forEachIndexed { index, title ->
            if (index > 0) Hairline()
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(modifier = Modifier.size(24.dp).border(1.5.dp, colors.checkboxBorder, CircleShape))
                Text(
                    text = title,
                    style = type.bodyLarge.copy(color = colors.textPrimary),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun Hairline() {
    Box(modifier = Modifier.padding(start = 54.dp).fillMaxWidth().height(1.dp).background(OS11Theme.colors.hairline))
}

@Composable
private fun FreshStartButtons(count: Int, actions: FreshStartActions) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val label = type.bodyLarge.copy(fontWeight = FontWeight.SemiBold)

    Column(modifier = Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OSButton(
            onClick = actions.onKeepForToday,
            variant = OSButtonVariant.Primary,
            modifier = Modifier.fillMaxWidth().height(BigButtonHeight),
        ) { Text(MyDayFormat.keepLabel(count), style = label) }
        OSButton(
            onClick = actions.onBacklog,
            variant = OSButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth().height(BigButtonHeight),
        ) { Text("Send back to backlog", style = label) }
    }
    Box(
        modifier = Modifier
            .padding(top = 4.dp)
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = actions.onDecideLater),
        contentAlignment = Alignment.Center,
    ) {
        Text("Decide later", style = type.bodyLarge.copy(color = colors.textSecondary, fontWeight = FontWeight.Medium))
    }
}
