package com.os11.app.ui.features.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.os11.app.ui.components.OSButton
import com.os11.app.ui.components.OSButtonVariant
import com.os11.app.ui.components.OSChip
import com.os11.app.ui.components.OSSheet
import com.os11.app.ui.components.OSTextField
import com.os11.app.ui.theme.OS11Theme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BrowseCreateSheets(state: BrowseUiState, viewModel: BrowseViewModel) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val type = OS11Theme.type

    var newAreaName by remember { mutableStateOf("") }
    var newProjectName by remember { mutableStateOf("") }
    var newProjectAreaId by remember { mutableStateOf<String?>(null) }
    var newTagName by remember { mutableStateOf("") }
    var newTagColor by remember { mutableStateOf<String?>("blue") }

    if (state.showCreateAreaDialog) {
        OSSheet(onDismissRequest = viewModel::closeCreateAreaDialog) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.s4),
            ) {
                Text(
                    text = "New Area",
                    style = type.subViewTitle.copy(color = colors.textPrimary),
                )
                Spacer(modifier = Modifier.height(spacing.s3))
                OSTextField(
                    value = newAreaName,
                    onValueChange = { newAreaName = it },
                    placeholder = "Area name...",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(spacing.s4))
                OSButton(
                    onClick = {
                        if (newAreaName.isNotBlank()) {
                            viewModel.createArea(newAreaName.trim())
                            newAreaName = ""
                        }
                    },
                    variant = OSButtonVariant.Primary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Create Area")
                }
            }
        }
    }

    if (state.showCreateProjectDialog) {
        OSSheet(onDismissRequest = viewModel::closeCreateProjectDialog) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.s4),
            ) {
                Text(
                    text = "New Project",
                    style = type.subViewTitle.copy(color = colors.textPrimary),
                )
                Spacer(modifier = Modifier.height(spacing.s3))
                OSTextField(
                    value = newProjectName,
                    onValueChange = { newProjectName = it },
                    placeholder = "Project name...",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(spacing.s3))
                Text(
                    text = "Assign to Area (optional):",
                    style = type.meta.copy(color = colors.textSecondary),
                )
                Spacer(modifier = Modifier.height(spacing.s1))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    OSChip(
                        label = "None",
                        selected = newProjectAreaId == null,
                        onClick = { newProjectAreaId = null },
                    )
                    state.areasWithProjects.forEach { areaItem ->
                        OSChip(
                            label = areaItem.area.name,
                            selected = newProjectAreaId == areaItem.area.id,
                            onClick = { newProjectAreaId = areaItem.area.id },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(spacing.s4))
                OSButton(
                    onClick = {
                        if (newProjectName.isNotBlank()) {
                            viewModel.createProject(newProjectName.trim(), newProjectAreaId)
                            newProjectName = ""
                            newProjectAreaId = null
                        }
                    },
                    variant = OSButtonVariant.Primary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Create Project")
                }
            }
        }
    }

    if (state.showCreateTagDialog) {
        OSSheet(onDismissRequest = viewModel::closeCreateTagDialog) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.s4),
            ) {
                Text(
                    text = "New Tag",
                    style = type.subViewTitle.copy(color = colors.textPrimary),
                )
                Spacer(modifier = Modifier.height(spacing.s3))
                OSTextField(
                    value = newTagName,
                    onValueChange = { newTagName = it },
                    placeholder = "Tag name (e.g. work/client)...",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(spacing.s3))
                Text(
                    text = "Tag Color",
                    style = type.meta.copy(color = colors.textSecondary),
                )
                Spacer(modifier = Modifier.height(spacing.s2))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    verticalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    colors.tags.allNames.forEach { colorName ->
                        val isSelected = newTagColor == colorName
                        val col = colors.tags.fromNameOrHex(colorName)
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(col)
                                .border(
                                    width = if (isSelected) 2.dp else 0.dp,
                                    color = if (isSelected) colors.textPrimary else Color.Transparent,
                                    shape = CircleShape,
                                )
                                .clickable { newTagColor = colorName },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(spacing.s4))
                OSButton(
                    onClick = {
                        if (newTagName.isNotBlank()) {
                            viewModel.createTag(newTagName.trim(), newTagColor)
                            newTagName = ""
                            newTagColor = "blue"
                        }
                    },
                    variant = OSButtonVariant.Primary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Create Tag")
                }
            }
        }
    }
}
