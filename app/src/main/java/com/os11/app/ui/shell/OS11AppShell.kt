package com.os11.app.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.os11.app.BuildConfig
import com.os11.app.service.undo.UndoManager
import com.os11.app.ui.components.OSGlassMenu
import com.os11.app.ui.components.OSIconButton
import com.os11.app.ui.components.OSIcons
import com.os11.app.ui.components.OSMenuItem
import com.os11.app.ui.components.OSSheet
import com.os11.app.ui.components.OSSnackbarHost
import com.os11.app.ui.components.PomodoroPill
import com.os11.app.ui.features.pomodoro.PomodoroViewModel
import com.os11.app.ui.navigation.LocalAddButtonHidden
import com.os11.app.ui.navigation.LocalOpenProfileMenu
import com.os11.app.ui.navigation.OS11NavHost
import com.os11.app.ui.navigation.OS11Route
import com.os11.app.ui.theme.OS11Theme
import com.os11.app.ui.theme.os11MainPaneBackground

enum class OS11Tab(val route: OS11Route, val title: String, val icon: ImageVector) {
    MyDay(OS11Route.MyDay, "My Day", OSIcons.Sun),
    Inbox(OS11Route.Inbox, "Inbox", OSIcons.Tray),
    Planned(OS11Route.Planned, "Planned", OSIcons.Calendar),
    Browse(OS11Route.Browse, "Browse", OSIcons.Bullets),
}

/**
 * OS11 Main Application Shell.
 *
 * Implements:
 * 1. Edge-to-edge layout with single-point window insets handling
 * 2. Top Bar (height 52dp) with active destination and Profile Avatar menu
 * 3. 4-Tab Bottom Bar (height 64dp) with 48dp minimum touch targets
 * 4. 56dp Quick Add Floating Action Button
 * 5. Glass-style profile menu sheet per ADR-A07
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OS11AppShell(
    modifier: Modifier = Modifier,
    undoManager: UndoManager? = null,
    quickAddLaunchText: String? = null,
    initialRoute: OS11Route? = null,
    onDismissQuickAdd: () -> Unit = {},
) {
    val navController = rememberNavController()
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val layout = OS11Theme.layout
    val type = OS11Theme.type

    var showProfileMenu by remember { mutableStateOf(false) }
    var showQuickAddSheet by remember { mutableStateOf(false) }
    val addButtonHidden = remember { mutableStateOf(false) }

    LaunchedEffect(quickAddLaunchText) {
        if (quickAddLaunchText != null) {
            showQuickAddSheet = true
        }
    }

    LaunchedEffect(initialRoute) {
        if (initialRoute != null) {
            navController.navigate(initialRoute) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val pomodoroViewModel: PomodoroViewModel = hiltViewModel()
    val pomodoroTimerState by pomodoroViewModel.rawTimerState.collectAsStateWithLifecycle()

    if (undoManager != null) {
        LaunchedEffect(undoManager) {
            undoManager.undoEvents.collect { token ->
                val result = snackbarHostState.showSnackbar(
                    message = token.actionDescription,
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    undoManager.undo(token.id)
                }
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val screenTitle = resolveScreenTitle(currentRoute)
    val isFullScreen = currentRoute?.contains("Onboarding") == true || currentRoute?.contains("FocusMode") == true
    // A screen that draws its own header (the four tabs, a project, and the list screens that follow the same look)
    // gets no shell top bar.
    val ownsHeader = HEADER_OWNERS.any { currentRoute?.contains(it) == true }
    val showTopBar = !isFullScreen && !ownsHeader
    val pillShown = !isFullScreen && pomodoroTimerState.isActive && currentRoute?.contains("Pomodoro") != true

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.surfaceBase),
    ) {
        // 1. Top Bar
        if (showTopBar) {
            OS11TopBar(
                screenTitle = screenTitle,
                onSearch = { navController.navigate(OS11Route.Search) },
                onNotifications = { navController.navigate(OS11Route.NotificationCenter) },
                onProfile = { showProfileMenu = true },
            )
        }

        // Pomodoro In-App Pill (ADR-A09)
        if (pillShown) {
            Box(modifier = if (showTopBar) Modifier else Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                PomodoroPill(
                    state = pomodoroTimerState,
                    onClick = { navController.navigate(OS11Route.Pomodoro) },
                    onTogglePause = { pomodoroViewModel.togglePlayPause() },
                    onStop = { pomodoroViewModel.resetTimer() },
                )
            }
        }

        // 2. Main Content
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(if (pillShown && !showTopBar) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)
                .os11MainPaneBackground(colors),
        ) {
            CompositionLocalProvider(
                LocalOpenProfileMenu provides { showProfileMenu = true },
                LocalAddButtonHidden provides addButtonHidden,
            ) {
                OS11NavHost(
                    navController = navController,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // FAB for Quick Add
            if (!isFullScreen && !addButtonHidden.value && !hidesAddButton(currentRoute)) {
                FloatingActionButton(
                    onClick = { showQuickAddSheet = true },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = FAB_END_MARGIN, bottom = spacing.s4)
                        .size(layout.fabSize),
                    containerColor = colors.accent,
                    contentColor = colors.textOnAccent,
                    shape = CircleShape,
                    elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                ) {
                    Icon(
                        imageVector = OSIcons.Plus,
                        contentDescription = "Quick Add",
                        modifier = Modifier.size(FAB_ICON_SIZE),
                    )
                }
            }

            // Snackbar host for Undo actions
            OSSnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = spacing.s4),
            )
        }

        // 3. Bottom Bar
        if (!isFullScreen) {
            OS11BottomNavBar(
                currentRoute = currentRoute,
                onNavigate = { route -> navController.openTab(route, currentRoute) },
            )
        }
    }

    // Profile Menu Modal Sheet
    if (showProfileMenu) {
        ProfileMenuSheet(
            onDismiss = { showProfileMenu = false },
            onNavigate = { route ->
                showProfileMenu = false
                navController.navigate(route)
            },
        )
    }

    // Quick Add Modal Sheet
    if (showQuickAddSheet) {
        com.os11.app.ui.features.quickadd.QuickAddSheet(
            initialText = quickAddLaunchText.orEmpty(),
            onDismissRequest = {
                showQuickAddSheet = false
                onDismissQuickAdd()
            },
        )
    }
}

@Composable
private fun OS11TopBar(screenTitle: String, onSearch: () -> Unit, onNotifications: () -> Unit, onProfile: () -> Unit) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val layout = OS11Theme.layout
    val type = OS11Theme.type

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .height(layout.topBarHeight)
            .background(colors.surfaceSidebar)
            .padding(horizontal = spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = screenTitle,
            style = type.subViewTitle.copy(color = colors.textPrimary),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s1),
        ) {
            OSIconButton(onClick = onSearch, contentDescription = "Search") {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = colors.textSecondary,
                )
            }
            OSIconButton(onClick = onNotifications, contentDescription = "Notification Center") {
                Icon(
                    imageVector = Icons.Outlined.Notifications,
                    contentDescription = null,
                    tint = colors.textSecondary,
                )
            }
            OSIconButton(onClick = onProfile, contentDescription = "Profile Menu") {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .border(spacing.px, colors.borderAvatar, CircleShape)
                        .background(colors.surfaceRaised),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.AccountCircle,
                        contentDescription = null,
                        tint = colors.textSecondary,
                    )
                }
            }
        }
    }
}

/** The profile menu: where Settings, Goals, Trash and the rest live. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileMenuSheet(onDismiss: () -> Unit, onNavigate: (OS11Route) -> Unit) {
    val entries = buildList {
        add("Dashboard" to OS11Route.Dashboard)
        add("Goals" to OS11Route.Goals)
        add("Pomodoro" to OS11Route.Pomodoro)
        add("Trash" to OS11Route.Trash)
        add("Tag Manager" to OS11Route.TagManager)
        add("Notification Center" to OS11Route.NotificationCenter)
        add("Settings" to OS11Route.Settings)
        add("Welcome & Onboarding" to OS11Route.Onboarding)
        // The component gallery is a developer tool; it is not shown in release or perf builds.
        if (BuildConfig.DEBUG) add("Component Gallery (Debug)" to OS11Route.Gallery)
    }
    OSSheet(onDismissRequest = onDismiss) {
        Box(modifier = Modifier.padding(OS11Theme.spacing.s4)) {
            OSGlassMenu(
                items = entries.map { (title, route) -> OSMenuItem(title = title, onClick = { onNavigate(route) }) },
            )
        }
    }
}

@Composable
private fun OS11BottomNavBar(currentRoute: String?, onNavigate: (OS11Route) -> Unit) {
    val colors = OS11Theme.colors
    val spacing = OS11Theme.spacing
    val layout = OS11Theme.layout
    val type = OS11Theme.type

    // At the default font size the bar keeps its fixed height. When the phone's font size is above default the
    // labels need more room, so the bar may grow instead of clipping them.
    val largeText = LocalDensity.current.fontScale > 1f
    val barHeight = if (largeText) {
        Modifier.heightIn(min = layout.bottomBarHeight)
    } else {
        Modifier.height(layout.bottomBarHeight)
    }
    val tabHeight = if (largeText) Modifier else Modifier.height(layout.bottomBarHeight)

    val lineColor = colors.hairline
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceBase)
            .drawBehind {
                drawLine(lineColor, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = spacing.px.toPx())
            }
            .windowInsetsPadding(WindowInsets.navigationBars)
            .then(barHeight),
        verticalAlignment = Alignment.Top,
    ) {
        OS11Tab.entries.forEach { tab ->
            val isSelected = currentRoute?.contains(tab.name) == true
            val tabColor = if (isSelected) colors.accent else colors.textSecondary
            val interactionSource = remember { MutableInteractionSource() }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .then(tabHeight)
                    .clickable(
                        role = Role.Tab,
                        interactionSource = interactionSource,
                        indication = ripple(color = colors.surfaceHover),
                        onClick = { onNavigate(tab.route) },
                    )
                    .padding(top = TAB_TOP_PADDING),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Top,
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.title,
                    tint = tabColor,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = tab.title,
                    style = type.tab.copy(color = tabColor),
                )
            }
        }
    }
}

/**
 * A tap on a bottom tab. From a tab's own list the tabs keep their place. From anywhere else (Goals, Trash, a project,
 * a settings page) the screens above My Day are dropped first, so the tab shows its list, not the screen last left on
 * it. (Dropping them inside the same navigate call left My Day unreachable: see `ShellTabNavigationTest`.)
 */
internal fun NavHostController.openTab(route: OS11Route, fromRoute: String?) {
    val startId = graph.findStartDestination().id
    if (!showsTab(fromRoute)) popBackStack(startId, inclusive = false)
    navigate(route) {
        popUpTo(startId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** True on one of the four tab lists (My Day, Inbox, Planned, Browse); false on a screen opened from one of them. */
internal fun showsTab(route: String?): Boolean = route == null || OS11Tab.entries.any { route.contains(it.name) }

private val HEADER_OWNERS = listOf(
    "Browse",
    "MyDay",
    "Inbox",
    "Planned",
    "ProjectDetail",
    "BucketList",
    "Important",
    "AllTasks",
    "Completed",
    "AreaOverview",
    "TagDetail",
    "TagManager",
    "Trash",
    "Goals",
    "Settings",
    "BatteryGuidance",
    "NotificationCenter",
    "Search",
    "GoalDetail",
    "Dashboard",
    "Pomodoro",
    "DayPlan",
)

/** Screens where the round add button would sit on content or on their own main button, so it is not drawn. */
private fun hidesAddButton(route: String?): Boolean {
    if (route == null) return false
    val settingsPage = route.contains("Settings") && !route.endsWith("Settings")
    return settingsPage || listOf("Pomodoro", "DayPlan", "Search", "GoalDetail").any { route.contains(it) }
}

private val FAB_END_MARGIN = 20.dp
private val FAB_ICON_SIZE = 28.dp
private val TAB_TOP_PADDING = 6.dp

private val SCREEN_TITLES = listOf(
    "MyDay" to "My Day",
    "Inbox" to "Inbox",
    "Planned" to "Planned",
    "Browse" to "Browse",
    "Dashboard" to "Dashboard",
    "Goals" to "Goals",
    "Pomodoro" to "Pomodoro",
    "Settings" to "Settings",
    "Gallery" to "Gallery",
    "Trash" to "Trash",
    "AreaOverview" to "Area",
    "ProjectDetail" to "Project",
    "Important" to "Important",
    "AllTasks" to "All Tasks",
    "Completed" to "Completed",
    "Search" to "Search",
    "TagDetail" to "Tag",
    "TagManager" to "Tag Manager",
    "NotificationCenter" to "Notifications",
)

private fun resolveScreenTitle(currentRoute: String?): String {
    if (currentRoute == null) return "OS11"
    return SCREEN_TITLES.firstOrNull { (key, _) -> currentRoute.contains(key) }?.second ?: "OS11"
}
