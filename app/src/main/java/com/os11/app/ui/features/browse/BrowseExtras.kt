package com.os11.app.ui.features.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.os11.app.service.tag.TagItem
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSTagDot
import com.os11.app.ui.components.OSTagDotVariant
import com.os11.app.ui.components.OSTagShape
import com.os11.app.ui.navigation.OS11Route
import com.os11.app.ui.theme.OS11Theme

private val ProjectRowMinHeight = 48.dp

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.tagsSection(
    state: BrowseUiState,
    viewModel: BrowseViewModel,
    onNavigate: (OS11Route) -> Unit,
) {
    item(key = "tags_header") {
        SectionHeading(title = "Tags") {
            HeadingAction(label = "Manage", onClick = { onNavigate(OS11Route.TagManager) })
            HeadingAction(label = "+ Tag", onClick = viewModel::openCreateTagDialog, description = "New Tag")
        }
    }
    item(key = "tags_content") {
        val colors = OS11Theme.colors
        val type = OS11Theme.type
        if (state.tags.isEmpty()) {
            Text(
                text = "No tags created yet",
                style = type.label.copy(color = colors.textSecondary),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        } else {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.tags.forEach { tag ->
                    BrowseTagPill(
                        tag = tag,
                        onClick = { onNavigate(OS11Route.TagDetail(tag.id, tag.name)) },
                    )
                }
            }
        }
    }
}

private data class MoreRow(val title: String, val route: OS11Route)

internal fun LazyListScope.moreSection(state: BrowseUiState, onNavigate: (OS11Route) -> Unit) {
    val modules = state.enabledModules
    val rows = buildList {
        if ("dashboard" in modules) add(MoreRow("Dashboard", OS11Route.Dashboard))
        if ("agenda" in modules) add(MoreRow("Day Plan", OS11Route.DayPlan))
        if ("goals_habits" in modules) add(MoreRow("Goals", OS11Route.Goals))
        if ("pomodoro" in modules) add(MoreRow("Pomodoro", OS11Route.Pomodoro))
    }
    if (rows.isEmpty()) return

    item(key = "more_header") { SectionHeading(title = "More") }
    item(key = "more_rows") {
        val colors = OS11Theme.colors
        val type = OS11Theme.type
        Column(
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, top = 8.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(PanelRadius))
                .background(colors.surfaceCard),
        ) {
            rows.forEachIndexed { index, row ->
                if (index > 0) {
                    Box(
                        modifier = Modifier
                            .padding(start = 16.dp)
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.hairline),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = ProjectRowMinHeight)
                        .clickable(role = Role.Button, onClick = { onNavigate(row.route) })
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = row.title,
                        style = type.bodyLarge.copy(color = colors.textPrimary),
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = OSIcons.ChevronRight,
                        contentDescription = null,
                        tint = colors.textTertiary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowseTagPill(tag: TagItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Row(
        modifier = modifier
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(OS11Theme.radius.full))
            .background(colors.surfaceChip)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OSTagDot(
            color = colors.tags.fromNameOrHex(tag.color),
            shape = OSTagShape.fromTag(tag.name),
            variant = OSTagDotVariant.PillDot,
            contentDescriptionText = "Tag ${tag.name}",
        )
        Text(
            text = tag.name,
            style = type.chip.copy(color = colors.textPrimary, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        )
        Text(
            text = "${tag.taskCount}",
            style = type.label.copy(color = colors.textSecondary),
        )
    }
}
