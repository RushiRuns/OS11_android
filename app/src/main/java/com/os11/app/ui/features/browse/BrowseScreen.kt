package com.os11.app.ui.features.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.os11.app.service.project.ProjectItem
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSProjectGlyph
import com.os11.app.ui.navigation.LocalOpenProfileMenu
import com.os11.app.ui.navigation.OS11Route
import com.os11.app.ui.theme.OS11Theme

private const val TILE_COLUMNS = 3

/** From this system text size the tiles go two across, so their names are not cut to "Import...". */
private const val LARGE_TEXT_SCALE = 1.5f
internal val PanelRadius = 18.dp
private val TileMinHeight = 78.dp
private val RoomHeaderMinHeight = 48.dp
private val ProjectRowMinHeight = 48.dp
private val GlyphSize = 22.dp
private val ListBottomSpace = 96.dp
private val ButtonMinHeight = 48.dp

/**
 * Browse, as drawn on the "Browse, areas as rooms" board (ADR-A16, D5): a search field and the profile at the top,
 * the smart lists as one panel of tiles, then each area as a room with its projects, then Tags and More. My Day,
 * Inbox and Planned are not tiles here because they are tabs.
 */
@Composable
fun BrowseScreen(
    onNavigate: (OS11Route) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: BrowseViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = OS11Theme.colors
    val openProfileMenu = LocalOpenProfileMenu.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceGroup),
    ) {
        BrowseHeader(
            onSearch = { onNavigate(OS11Route.Search) },
            onProfile = openProfileMenu,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = ListBottomSpace),
        ) {
            item(key = "smart_lists") {
                SmartListPanel(state = state, onNavigate = onNavigate)
            }
            if ("project_management" in state.enabledModules) {
                areasSection(state = state, viewModel = viewModel, onNavigate = onNavigate)
            }
            tagsSection(state = state, viewModel = viewModel, onNavigate = onNavigate)
            moreSection(state = state, onNavigate = onNavigate)
        }
    }

    BrowseCreateSheets(state = state, viewModel = viewModel)
}

@Composable
private fun BrowseHeader(onSearch: () -> Unit, onProfile: () -> Unit) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 16.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceField)
                .clickable(role = Role.Button, onClick = onSearch)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = OSIcons.Search,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp),
            )
            Text(text = "Search", style = type.bodyLarge.copy(color = colors.textSecondary))
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onProfile),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = OSIcons.Person,
                contentDescription = "Profile Menu",
                tint = colors.textSecondary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

private data class SmartTileInfo(val title: String, val count: Int, val icon: ImageVector, val route: OS11Route)

@Composable
private fun SmartListPanel(state: BrowseUiState, onNavigate: (OS11Route) -> Unit) {
    val colors = OS11Theme.colors
    val modules = state.enabledModules
    val tiles = remember(state.counts, state.allTasksCount, modules) {
        buildList {
            add(SmartTileInfo("Important", state.counts.importantCount, OSIcons.Star, OS11Route.Important))
            if ("anytime" in modules) {
                add(
                    SmartTileInfo(
                        "Anytime",
                        state.counts.anytimeCount,
                        OSIcons.Layers,
                        OS11Route.BucketList("anytime"),
                    ),
                )
            }
            if ("someday" in modules) {
                add(
                    SmartTileInfo(
                        "Someday",
                        state.counts.somedayCount,
                        OSIcons.Archive,
                        OS11Route.BucketList("someday"),
                    ),
                )
            }
            if ("waiting_for" in modules) {
                add(
                    SmartTileInfo(
                        "Waiting for",
                        state.counts.waitingForCount,
                        OSIcons.Clock,
                        OS11Route.BucketList("waiting"),
                    ),
                )
            }
            add(SmartTileInfo("All tasks", state.allTasksCount, OSIcons.Grid, OS11Route.AllTasks))
            add(SmartTileInfo("Completed", state.counts.completedCount, OSIcons.CheckCircle, OS11Route.Completed))
        }
    }

    val columns = if (LocalDensity.current.fontScale >= LARGE_TEXT_SCALE) 2 else TILE_COLUMNS

    Column(
        modifier = Modifier
            .padding(start = 16.dp, end = 16.dp, top = 8.dp)
            .clip(RoundedCornerShape(PanelRadius))
            .background(colors.hairline),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        tiles.chunked(columns).forEach { rowTiles ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                rowTiles.forEach { tile ->
                    SmartTile(
                        info = tile,
                        onClick = { onNavigate(tile.route) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
                repeat(columns - rowTiles.size) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(colors.surfaceCard),
                    )
                }
            }
        }
    }
}

@Composable
private fun SmartTile(info: SmartTileInfo, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    // Large font sizes: the tile grows with its text, and the count never breaks across lines.
    Column(
        modifier = modifier
            .heightIn(min = TileMinHeight)
            .background(colors.surfaceCard)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = info.icon,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = info.count.toString(),
                style = type.tileNumber.copy(color = colors.textPrimary),
                maxLines = 1,
                softWrap = false,
            )
        }
        Text(
            text = info.title,
            style = type.label.copy(color = colors.textSecondary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SectionHeading(title: String, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = title, style = type.sectionTitle.copy(color = colors.textPrimary))
        Row(verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

@Composable
internal fun HeadingAction(label: String, onClick: () -> Unit, description: String = label) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Box(
        modifier = Modifier
            .heightIn(min = ButtonMinHeight)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = type.panelTitle.copy(color = colors.accentText, fontWeight = FontWeight.Medium),
        )
    }
}

private fun LazyListScope.areasSection(
    state: BrowseUiState,
    viewModel: BrowseViewModel,
    onNavigate: (OS11Route) -> Unit,
) {
    item(key = "areas_header") {
        SectionHeading(title = "Areas") {
            HeadingAction(label = "+ Project", onClick = viewModel::openCreateProjectDialog)
        }
    }
    item(key = "areas_rooms") {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.areasWithProjects.forEachIndexed { index, item ->
                val palette = OS11Theme.colors.areaColors
                Room(
                    title = item.area.name,
                    openLabel = "${item.taskCount} open",
                    color = palette[index % palette.size],
                    projects = item.projects,
                    state = state,
                    onHeaderClick = { onNavigate(OS11Route.AreaOverview(item.area.id)) },
                    onProjectClick = { onNavigate(OS11Route.ProjectDetail(it)) },
                )
            }
            if (state.looseProjects.isNotEmpty()) {
                Room(
                    title = "No area",
                    openLabel = null,
                    color = OS11Theme.colors.accent,
                    projects = state.looseProjects,
                    state = state,
                    onHeaderClick = null,
                    onProjectClick = { onNavigate(OS11Route.ProjectDetail(it)) },
                )
            }
        }
    }
    item(key = "areas_add") {
        Box(modifier = Modifier.padding(start = 12.dp)) {
            HeadingAction(
                label = "+ Area",
                onClick = viewModel::openCreateAreaDialog,
                description = "New Area",
            )
        }
    }
}

@Composable
private fun Room(
    title: String,
    openLabel: String?,
    color: Color,
    projects: List<ProjectItem>,
    state: BrowseUiState,
    onHeaderClick: (() -> Unit)?,
    onProjectClick: (String) -> Unit,
) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type
    val tint = color.copy(alpha = if (colors.isDark) DARK_TINT else LIGHT_TINT)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PanelRadius))
            .background(colors.surfaceCard),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = RoomHeaderMinHeight)
                .background(if (openLabel != null) tint else Color.Transparent)
                .then(
                    if (onHeaderClick != null) {
                        Modifier.clickable(role = Role.Button, onClick = onHeaderClick)
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = type.cardTitle.copy(color = colors.textPrimary),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (openLabel != null) {
                Text(
                    text = openLabel,
                    style = type.label.copy(color = colors.textSecondary),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        projects.forEachIndexed { index, project ->
            if (index > 0) {
                Box(
                    modifier = Modifier
                        .padding(start = 50.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.hairline),
                )
            }
            ProjectRow(
                project = project,
                taskCount = state.projectTaskCounts[project.id] ?: 0,
                progress = state.projectProgress[project.id] ?: 0f,
                color = color,
                onClick = { onProjectClick(project.id) },
            )
        }
    }
}

@Composable
private fun ProjectRow(project: ProjectItem, taskCount: Int, progress: Float, color: Color, onClick: () -> Unit) {
    val colors = OS11Theme.colors
    val type = OS11Theme.type

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ProjectRowMinHeight)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OSProjectGlyph(progress = progress, color = color, size = GlyphSize)
        Text(
            text = project.name,
            style = type.bodyLarge.copy(color = colors.textPrimary),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "$taskCount",
            style = type.rowMeta.copy(color = colors.textSecondary),
            maxLines = 1,
            softWrap = false,
        )
    }
}

private const val DARK_TINT = 0.14f
private const val LIGHT_TINT = 0.10f
