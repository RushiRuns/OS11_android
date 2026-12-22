package com.os11.domain.logic.scheduling

/**
 * How a task's estimate is written and read: 45 -> "45m", 60 -> "1h", 90 -> "1h 30m", and the other way round for
 * what a person types ("45", "1h 30m", "1.5h", "1:30"). Matches the desktop app (`estimate.ts`).
 */
object EstimateText {
    private const val MINUTES_PER_HOUR = 60
    private const val HOURS_PER_DAY = 24
    private const val QUARTER_HOUR = 15
    private const val HALF_HOUR = 30
    private const val THREE_QUARTERS = 45

    /** The longest estimate accepted: 24 hours. */
    const val MAX_MINUTES = HOURS_PER_DAY * MINUTES_PER_HOUR

    /** The quick choices, in minutes. */
    val PRESETS: List<Int> = listOf(
        QUARTER_HOUR,
        HALF_HOUR,
        THREE_QUARTERS,
        MINUTES_PER_HOUR,
        MINUTES_PER_HOUR + HALF_HOUR,
        2 * MINUTES_PER_HOUR,
    )

    /** "45m", "1h", "1h 30m"; an empty text for no estimate. */
    fun format(minutes: Int?): String {
        if (minutes == null || minutes <= 0) return ""
        val hours = minutes / MINUTES_PER_HOUR
        val rest = minutes % MINUTES_PER_HOUR
        return when {
            hours == 0 -> "${rest}m"
            rest == 0 -> "${hours}h"
            else -> "${hours}h ${rest}m"
        }
    }

    private val CLOCK = Regex("""^(\d{1,2}):(\d{2})$""")
    private val BARE = Regex("""^(\d+(?:[.,]\d+)?)$""")
    private val PARTS = Regex(
        """^(?:(\d+(?:[.,]\d+)?)\s*(?:h|hr|hrs|hour|hours))?""" +
            """\s*(?:(\d+(?:[.,]\d+)?)\s*(?:m|min|mins|minute|minutes))?$""",
    )

    /** A number written with a dot or a comma ("1,5"); nothing at all counts as 0. */
    private fun amount(text: String): Double = if (text.isEmpty()) 0.0 else text.replace(',', '.').toDouble()

    private fun readClock(source: String): Double? = CLOCK.matchEntire(source)?.let {
        it.groupValues[1].toDouble() * MINUTES_PER_HOUR + it.groupValues[2].toDouble()
    }

    private fun readBare(source: String): Double? = BARE.matchEntire(source)?.let { amount(it.groupValues[1]) }

    private fun readParts(source: String): Double? {
        val match = PARTS.matchEntire(source)
        val hours = match?.groupValues?.get(1).orEmpty()
        val mins = match?.groupValues?.get(2).orEmpty()
        return if (hours.isEmpty() && mins.isEmpty()) null else amount(hours) * MINUTES_PER_HOUR + amount(mins)
    }

    /**
     * Minutes for what was typed, or null for an empty or unreadable text, zero, or more than a day. A bare number is
     * minutes. The caller tells "no estimate" (a blank text) from "not understood" by checking the text itself.
     */
    fun parse(text: String): Int? {
        val source = text.trim().lowercase()
        val minutes = readClock(source) ?: readBare(source) ?: readParts(source) ?: return null
        val whole = Math.round(minutes)
        return if (whole in 1..MAX_MINUTES.toLong()) whole.toInt() else null
    }

    /** The estimates added up; a task without one counts for nothing. */
    fun sum(estimates: Iterable<Int?>): Int = estimates.sumOf { if (it != null && it > 0) it else 0 }
}
