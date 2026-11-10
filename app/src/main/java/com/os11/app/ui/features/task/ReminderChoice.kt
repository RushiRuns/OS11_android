package com.os11.app.ui.features.task

import com.os11.app.service.reminder.ReminderItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** What the person tapped in the reminders section of the task sheet. */
sealed interface ReminderChoice {
    data object InOneHour : ReminderChoice

    data object TomorrowMorning : ReminderChoice

    /** A date picked in the date sheet; [time] is "HH:mm" or null for the default morning time. */
    data class At(val date: String, val time: String?) : ReminderChoice
}

/** Turns a [ReminderChoice] into the UTC instant that is stored. Pure: the caller supplies "now" and the zone. */
object ReminderPresets {
    private const val DEFAULT_HOUR = 9
    private const val PATTERN = "EEE d MMM, h:mm a"

    /** Returns the instant as ISO 8601, or null when the choice is unreadable or not in the future. */
    fun resolve(choice: ReminderChoice, now: Instant, zone: ZoneId): String? {
        val instant = when (choice) {
            ReminderChoice.InOneHour -> now.plus(1, ChronoUnit.HOURS)
            ReminderChoice.TomorrowMorning -> now.atZone(zone).toLocalDate().plusDays(1)
                .atTime(DEFAULT_HOUR, 0).atZone(zone).toInstant()
            is ReminderChoice.At -> parse(choice, zone)
        }
        return instant?.takeIf { it.isAfter(now) }?.toString()
    }

    private fun parse(choice: ReminderChoice.At, zone: ZoneId): Instant? = runCatching {
        val date = LocalDate.parse(choice.date)
        val time = choice.time?.let { LocalTime.parse(it) } ?: LocalTime.of(DEFAULT_HOUR, 0)
        date.atTime(time).atZone(zone).toInstant()
    }.getOrNull()

    fun format(remindAt: String, zone: ZoneId, locale: Locale): String = runCatching {
        DateTimeFormatter.ofPattern(PATTERN, locale).format(Instant.parse(remindAt).atZone(zone))
    }.getOrDefault(remindAt)
}

fun ReminderItem.toUiModel(zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()) =
    ReminderUiModel(id = id, remindAt = remindAt, formattedRemindAt = ReminderPresets.format(remindAt, zone, locale))
