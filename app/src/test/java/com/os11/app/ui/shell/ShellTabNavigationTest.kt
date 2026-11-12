package com.os11.app.ui.shell

import android.content.Context
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.test.core.app.ApplicationProvider
import com.os11.app.ui.navigation.OS11Route
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The bottom tabs against a real NavController: every tab stays reachable, and a tab tapped from a screen that is not a
 * tab list shows its list. The first version of this rule dropped the screens inside the same navigate call and left
 * My Day unreachable after "Goals, Inbox, My Day" (found on the phone, 2026-11-12).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShellTabNavigationTest {
    private fun controller(): NavHostController {
        val nav = NavHostController(ApplicationProvider.getApplicationContext<Context>())
        nav.navigatorProvider.addNavigator(ComposeNavigator())
        nav.graph = nav.createGraph(startDestination = OS11Route.MyDay) {
            composable<OS11Route.MyDay> {}
            composable<OS11Route.Inbox> {}
            composable<OS11Route.Planned> {}
            composable<OS11Route.Browse> {}
            composable<OS11Route.Goals> {}
        }
        return nav
    }

    private fun NavHostController.top(): String =
        currentDestination?.route.orEmpty().substringAfterLast('.').substringBefore('?')

    private fun NavHostController.tab(route: OS11Route) = openTab(route, currentDestination?.route)

    @Test
    fun `from a screen opened on a tab, another tab and then My Day both open`() {
        val nav = controller()
        nav.navigate(OS11Route.Goals)
        nav.tab(OS11Route.Inbox)
        assertEquals("Inbox", nav.top())
        nav.tab(OS11Route.MyDay)
        assertEquals("MyDay", nav.top())
    }

    @Test
    fun `from Goals, Browse and then My Day both open`() {
        val nav = controller()
        nav.navigate(OS11Route.Goals)
        nav.tab(OS11Route.Browse)
        assertEquals("Browse", nav.top())
        nav.tab(OS11Route.MyDay)
        assertEquals("MyDay", nav.top())
    }

    @Test
    fun `a tab tapped from a screen opened on it shows its list, not that screen`() {
        val nav = controller()
        nav.tab(OS11Route.Browse)
        nav.navigate(OS11Route.Goals)
        nav.tab(OS11Route.Browse)
        assertEquals("Browse", nav.top())
    }

    @Test
    fun `a tab visited before a detour shows its list afterwards`() {
        val nav = controller()
        nav.tab(OS11Route.Browse)
        nav.navigate(OS11Route.Goals)
        nav.tab(OS11Route.Inbox)
        nav.tab(OS11Route.Browse)
        assertEquals("Browse", nav.top())
        nav.tab(OS11Route.MyDay)
        assertEquals("MyDay", nav.top())
    }

    @Test
    fun `tabs tapped one after another all open and back leaves to My Day`() {
        val nav = controller()
        listOf(OS11Route.Inbox, OS11Route.Planned, OS11Route.Browse).forEach {
            nav.tab(it)
            assertEquals(it::class.simpleName, nav.top())
        }
        nav.tab(OS11Route.Browse)
        nav.popBackStack()
        assertEquals("MyDay", nav.top())
    }

    @Test
    fun `My Day from a detour opened on another tab`() {
        val nav = controller()
        nav.tab(OS11Route.Inbox)
        nav.navigate(OS11Route.Goals)
        nav.tab(OS11Route.MyDay)
        assertEquals("MyDay", nav.top())
        nav.tab(OS11Route.Inbox)
        nav.tab(OS11Route.MyDay)
        assertEquals("MyDay", nav.top())
    }
}
