package com.os11.domain.time

import java.time.Instant
import java.time.ZoneId

/**
 * Clock abstraction for testable time across pure domain and services.
 */
interface Clock {
    fun wallMs(): Long
    fun nowInstant(): Instant = Instant.ofEpochMilli(wallMs())
    fun nowIso(): String = nowInstant().toString()

    /**
     * The calendar date in [zone], by default the device's time zone, with the day changing at midnight. A recurring
     * task counts its next date from this, as the computer does (SYNC.md, "Recurring tasks").
     */
    fun localDate(zone: ZoneId = ZoneId.systemDefault()): String = nowInstant().atZone(zone).toLocalDate().toString()

    /**
     * The date the user would call today: the date on the clock in [zone] (by default the device's), or the day before
     * while that clock has not reached [dayStartsAt] (`HH:mm`) yet. Pass the `day_starts_at` setting where it is known.
     */
    fun today(dayStartsAt: String = DEFAULT_DAY_STARTS_AT, zone: ZoneId = ZoneId.systemDefault()): String {
        val parts = dayStartsAt.split(":")
        val hours = parts.getOrNull(0)?.toLongOrNull() ?: 0L
        val minutes = parts.getOrNull(1)?.toLongOrNull() ?: 0L
        val sinceDayStart = nowInstant().atZone(zone).toLocalDateTime().minusMinutes(hours * MINUTES_PER_HOUR + minutes)
        return sinceDayStart.toLocalDate().toString()
    }

    companion object {
        /** The default of the `day_starts_at` setting, here and on the computer. */
        const val DEFAULT_DAY_STARTS_AT = "00:00"
        private const val MINUTES_PER_HOUR = 60
    }
}

/**
 * Production clock backed by System.currentTimeMillis().
 */
class SystemClock : Clock {
    override fun wallMs(): Long = System.currentTimeMillis()
}

/**
 * Controllable clock for unit and property testing.
 */
class TestClock(private var currentMs: Long = 0L) : Clock {
    override fun wallMs(): Long = currentMs

    fun advanceBy(deltaMs: Long) {
        currentMs += deltaMs
    }

    fun set(millis: Long) {
        currentMs = millis
    }
}
