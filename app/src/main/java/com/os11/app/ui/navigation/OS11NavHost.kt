package com.os11.app.ui.navigation

import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.os11.app.ui.features.area.AreaOverviewScreen
import com.os11.app.ui.features.browse.BrowseScreen
import com.os11.app.ui.features.dashboard.DashboardScreen
import com.os11.app.ui.features.dayplan.DayPlanScreen
import com.os11.app.ui.features.gallery.ComponentGalleryScreen
import com.os11.app.ui.features.goals.GoalDetailScreen
import com.os11.app.ui.features.goals.GoalsScreen
import com.os11.app.ui.features.inbox.InboxScreen
import com.os11.app.ui.features.myday.MyDayScreen
import com.os11.app.ui.features.planned.PlannedScreen
import com.os11.app.ui.features.pomodoro.PomodoroScreen
import com.os11.app.ui.features.project.ProjectScreen
import com.os11.app.ui.features.settings.SettingsAboutScreen
import com.os11.app.ui.features.settings.SettingsAppearanceScreen
import com.os11.app.ui.features.settings.SettingsDataScreen
import com.os11.app.ui.features.settings.SettingsModulesScreen
import com.os11.app.ui.features.settings.SettingsNotificationsScreen
import com.os11.app.ui.features.settings.SettingsPrivacyScreen
import com.os11.app.ui.features.settings.SettingsScreen
import com.os11.app.ui.features.settings.sync.SettingsSyncScreen
import com.os11.app.ui.features.smartlists.AllTasksScreen
import com.os11.app.ui.features.smartlists.CompletedScreen
import com.os11.app.ui.features.smartlists.ImportantScreen
import com.os11.app.ui.features.trash.TrashScreen
import com.os11.app.ui.theme.LocalReduceMotion
import com.os11.app.ui.theme.OS11AnimationSpecs

/**
 * Main application navigation graph with type-safe route destinations.
 */
@Composable
fun OS11NavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    startDestination: OS11Route = OS11Route.MyDay,
) {
    CompositionLocalProvider(LocalNavigateToRoute provides { route -> navController.navigate(route) }) {
        OS11NavGraph(navController = navController, modifier = modifier, startDestination = startDestination)
    }
}

@Composable
private fun OS11NavGraph(navController: NavHostController, modifier: Modifier, startDestination: OS11Route) {
    // Navigation Compose's default is a 700 ms cross-fade that keeps both screens composed and drawn at once.
    // Instead the old screen leaves immediately and the new one fades in with the token "fast" tween (instant when
    // reduced motion is on), so a tab switch feels instant and only one screen is being drawn.
    val fadeInEnter = fadeIn(animationSpec = OS11AnimationSpecs.fastTween<Float>(LocalReduceMotion.current))
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
        enterTransition = { fadeInEnter },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { fadeInEnter },
        popExitTransition = { ExitTransition.None },
    ) {
        composable<OS11Route.MyDay> {
            MyDayScreen()
        }
        composable<OS11Route.DayPlan> {
            DayPlanScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable<OS11Route.Inbox> {
            InboxScreen()
        }
        composable<OS11Route.Planned> {
            PlannedScreen()
        }
        composable<OS11Route.Browse> {
            BrowseScreen(
                onNavigate = { route -> navController.navigate(route) },
            )
        }
        composable<OS11Route.Dashboard> {
            DashboardScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable<OS11Route.Goals> {
            GoalsScreen(onOpenGoal = { goalId -> navController.navigate(OS11Route.GoalDetail(goalId)) })
        }
        composable<OS11Route.GoalDetail> {
            GoalDetailScreen(onNavigateBack = { navController.popBackStack() })
        }
        composable<OS11Route.Pomodoro> {
            PomodoroScreen(
                onNavigateToFocusMode = { navController.navigate(OS11Route.FocusMode()) },
            )
        }
        composable<OS11Route.Settings> {
            SettingsScreen(
                onNavigate = { route -> navController.navigate(route) },
            )
        }
        composable<OS11Route.SettingsAppearance> {
            SettingsAppearanceScreen(onNavigateBack = { navController.popBackStack() })
        }
        composable<OS11Route.SettingsNotifications> {
            SettingsNotificationsScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigate = { route -> navController.navigate(route) },
            )
        }
        composable<OS11Route.SettingsModules> {
            SettingsModulesScreen(onNavigateBack = { navController.popBackStack() })
        }
        composable<OS11Route.SettingsData> {
            SettingsDataScreen(onNavigateBack = { navController.popBackStack() })
        }
        composable<OS11Route.SettingsPrivacy> {
            SettingsPrivacyScreen(onNavigateBack = { navController.popBackStack() })
        }
        composable<OS11Route.SettingsAbout> {
            SettingsAboutScreen(onNavigateBack = { navController.popBackStack() })
        }
        composable<OS11Route.SettingsSync> {
            SettingsSyncScreen(onNavigateBack = { navController.popBackStack() })
        }
        composable<OS11Route.Gallery> {
            ComponentGalleryScreen()
        }
        composable<OS11Route.Trash> {
            TrashScreen(onNavigateBack = { navController.popBackStack() })
        }
        composable<OS11Route.AreaOverview> {
            AreaOverviewScreen(
                onNavigateBack = { navController.popBackStack() },
                onProjectClick = { projectId -> navController.navigate(OS11Route.ProjectDetail(projectId)) },
            )
        }
        composable<OS11Route.ProjectDetail> {
            ProjectScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable<OS11Route.Important> {
            ImportantScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable<OS11Route.AllTasks> {
            AllTasksScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable<OS11Route.Completed> {
            CompletedScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable<OS11Route.Search> {
            com.os11.app.ui.features.search.SearchScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigate = { route -> navController.navigate(route) },
            )
        }
        composable<OS11Route.TagDetail> {
            com.os11.app.ui.features.tags.TagDetailScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable<OS11Route.TagManager> {
            com.os11.app.ui.features.tags.TagManagerScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable<OS11Route.NotificationCenter> {
            com.os11.app.ui.features.notification.NotificationCenterScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable<OS11Route.BatteryGuidance> {
            com.os11.app.ui.features.settings.BatteryOptimizationGuidanceScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable<OS11Route.BucketList> {
            com.os11.app.ui.features.smartlists.BucketTasksScreen(
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable<OS11Route.Onboarding> {
            com.os11.app.ui.features.onboarding.OnboardingScreen(
                onFinished = {
                    navController.navigate(OS11Route.MyDay) {
                        popUpTo(navController.graph.id) {
                            inclusive = true
                        }
                    }
                },
            )
        }
        composable<OS11Route.FocusMode> {
            com.os11.app.ui.features.focus.FocusModeScreen(
                onExit = { navController.popBackStack() },
            )
        }
    }
}
