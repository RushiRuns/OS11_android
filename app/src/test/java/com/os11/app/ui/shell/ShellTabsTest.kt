package com.os11.app.ui.shell

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellTabsTest {
    private val prefix = "com.os11.app.ui.navigation.OS11Route."

    @Test
    fun `the four tab lists show a tab`() {
        listOf("MyDay", "Inbox", "Planned", "Browse").forEach { assertTrue(showsTab(prefix + it)) }
    }

    @Test
    fun `screens opened from a tab do not`() {
        listOf("Goals", "Trash", "Settings", "SettingsAppearance", "Dashboard", "Important", "ProjectDetail/abc")
            .forEach { assertFalse(showsTab(prefix + it)) }
    }

    @Test
    fun `no route yet counts as a tab so the first tap behaves as before`() {
        assertTrue(showsTab(null))
    }
}
