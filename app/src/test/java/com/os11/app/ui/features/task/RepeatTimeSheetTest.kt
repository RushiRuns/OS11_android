package com.os11.app.ui.features.task

import android.Manifest
import android.app.NotificationManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import com.os11.app.TestActivity
import com.os11.app.ui.theme.OS11Theme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The time row of the Repeat sheet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], packageName = "com.os11.app")
class RepeatTimeSheetTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<TestActivity>()

    private val rules = mutableListOf<String?>()
    private val timed = mutableListOf<Pair<String, String?>>()

    private fun show(rule: String?, time: String?) {
        composeTestRule.setContent {
            OS11Theme {
                RecurrencePickerSheet(
                    currentRule = rule,
                    onSelect = { rules += it },
                    onDismissRequest = {},
                    currentTime = time,
                    onSelectWithTime = { newRule, newTime -> timed += newRule to newTime },
                )
            }
        }
    }

    private fun click(text: String) {
        composeTestRule.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test
    fun `a time picked first is saved with the rule chosen after it`() {
        show(rule = null, time = null)

        click("Add time")
        click("Set time")
        composeTestRule.onNodeWithText("Now choose how often it repeats.").assertExists()
        click("Every day")

        assertEquals(listOf<Pair<String, String?>>("FREQ=DAILY" to "09:00"), timed)
        assertEquals(emptyList<String?>(), rules)
    }

    @Test
    fun `setting a time asks to allow notifications when they are off`() {
        val activity = composeTestRule.activity
        shadowOf(activity.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        show(rule = null, time = null)

        click("Add time")
        click("Set time")
        composeTestRule.waitForIdle()

        assertEquals(
            listOf(Manifest.permission.POST_NOTIFICATIONS),
            shadowOf(activity).lastRequestedPermission?.requestedPermissions?.toList(),
        )
    }

    @Test
    fun `clearing the time of a repeating task saves at once`() {
        show(rule = "FREQ=DAILY", time = "19:00")

        composeTestRule.onNodeWithContentDescription("Clear repeat time")
            .performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf<Pair<String, String?>>("FREQ=DAILY" to null), timed)
    }
}
