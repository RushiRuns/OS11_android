package com.os11.domain.time

import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * Timestamps are stored in UTC, but days are the user's own. These turn one into the other, by default in the device's
 * time zone. Bounds are written like stored timestamps (`2026-11-24T18:30:00.000Z`) so that they compare as text.
 */
object DayBounds {

    private val STORED = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)
    private const val DATE_LENGTH = 10

    /** The first moment of [date]. */
    fun startOf(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String =
        STORED.format(date.atStartOfDay(zone).toInstant())

    /** The last millisecond of [date]. */
    fun endOf(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String =
        STORED.format(date.plusDays(1).atStartOfDay(zone).toInstant().minusMillis(1))

    /** The day on which a stored timestamp happened. Text that is not a timestamp keeps its first ten characters. */
    fun dayOf(timestamp: String, zone: ZoneId = ZoneId.systemDefault()): String = try {
        OffsetDateTime.parse(timestamp).atZoneSameInstant(zone).toLocalDate().toString()
    } catch (_: DateTimeParseException) {
        timestamp.take(DATE_LENGTH)
    }
}
