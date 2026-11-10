package com.os11.app.ui.features.task

import com.os11.app.service.reminder.ReminderItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Turns the reminder buttons in the task sheet into a stored UTC instant, and a stored instant into a label. */
class ReminderChoiceTest {

    private val kolkata = ZoneId.of("Asia/Kolkata")

    // 2026-11-10 12:00 in Kolkata is 06:30 UTC.
    private val now = Instant.parse("2026-11-10T06:30:00Z")

    @Test
    fun `in one hour is exactly an hour from now`() {
        val result = ReminderPresets.resolve(ReminderChoice.InOneHour, now, kolkata)

        assertEquals("2026-11-10T07:30:00Z", result)
    }

    @Test
    fun `tomorrow morning is 9 AM tomorrow in the local zone`() {
        val result = ReminderPresets.resolve(ReminderChoice.TomorrowMorning, now, kolkata)

        // 2026-11-11 09:00 in Kolkata is 03:30 UTC.
        assertEquals("2026-11-11T03:30:00Z", result)
    }

    @Test
    fun `tomorrow morning uses the local date, not the UTC date`() {
        // 2026-11-10 23:30 in Kolkata is 18:00 UTC on the same day; a late-night "tomorrow" must still be the 11th.
        val lateNight = Instant.parse("2026-11-10T18:00:00Z")

        val result = ReminderPresets.resolve(ReminderChoice.TomorrowMorning, lateNight, kolkata)

        assertEquals("2026-11-11T03:30:00Z", result)
    }

    @Test
    fun `a picked date and time is read in the local zone`() {
        val result = ReminderPresets.resolve(ReminderChoice.At("2026-11-12", "15:15"), now, kolkata)

        // 15:15 in Kolkata is 09:45 UTC.
        assertEquals("2026-11-12T09:45:00Z", result)
    }

    @Test
    fun `a picked date without a time defaults to 9 AM`() {
        val result = ReminderPresets.resolve(ReminderChoice.At("2026-11-12", null), now, kolkata)

        assertEquals("2026-11-12T03:30:00Z", result)
    }

    @Test
    fun `a time that has already passed is rejected`() {
        val result = ReminderPresets.resolve(ReminderChoice.At("2026-11-10", "09:00"), now, kolkata)

        assertNull(result)
    }

    @Test
    fun `exactly now is rejected`() {
        val result = ReminderPresets.resolve(ReminderChoice.At("2026-11-10", "12:00"), now, kolkata)

        assertNull(result)
    }

    @Test
    fun `an unreadable date is rejected`() {
        assertNull(ReminderPresets.resolve(ReminderChoice.At("not-a-date", "10:00"), now, kolkata))
        assertNull(ReminderPresets.resolve(ReminderChoice.At("2026-11-12", "not-a-time"), now, kolkata))
    }

    @Test
    fun `a stored reminder shows its local date and time`() {
        val item = ReminderItem(id = "r1", taskId = "t1", remindAt = "2026-11-12T09:45:00Z")

        val model = item.toUiModel(kolkata, Locale.US)

        assertEquals("r1", model.id)
        assertEquals("2026-11-12T09:45:00Z", model.remindAt)
        assertEquals("Thu 12 Nov, 3:15 PM", model.formattedRemindAt)
    }

    @Test
    fun `a stored reminder with an unreadable time falls back to the raw text`() {
        val item = ReminderItem(id = "r2", taskId = "t1", remindAt = "garbage")

        assertEquals("garbage", item.toUiModel(kolkata, Locale.US).formattedRemindAt)
    }
}
