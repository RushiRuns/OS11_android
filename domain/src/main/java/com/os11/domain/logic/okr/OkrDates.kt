package com.os11.domain.logic.okr

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Date helpers for goals. All dates are `YYYY-MM-DD` strings; none of these read the system clock. */
object OkrDates {
    /** Month the financial year starts in. January means calendar quarters, as on the desktop. */
    const val FY_START_MONTH = 1

    private const val DAYS_PER_WEEK = 7
    private const val MONTHS_PER_QUARTER = 3
    private const val MONTHS_PER_YEAR = 12

    fun parse(date: String): LocalDate = LocalDate.parse(date)

    fun addDays(date: String, days: Int): String = parse(date).plusDays(days.toLong()).toString()

    /** Adds months and clamps to the end of the month: 31 January plus one month is 28 (or 29) February. */
    fun addMonthsClamped(date: String, months: Int): String = parse(date).plusMonths(months.toLong()).toString()

    /** Number of days from [start] to [end], counting both ends. */
    fun daysInPeriod(start: String, end: String): Int = (ChronoUnit.DAYS.between(parse(start), parse(end)) + 1).toInt()

    fun weeksInPeriod(start: String, end: String): Int =
        maxOf(1, (daysInPeriod(start, end) + DAYS_PER_WEEK - 1) / DAYS_PER_WEEK)

    /** First and last day of quarter [quarter] (1 to 4) of financial year [year]. */
    fun quarterRange(year: Int, quarter: Int, fyStartMonth: Int = FY_START_MONTH): Pair<String, String> {
        val monthsIn = fyStartMonth - 1 + (quarter - 1) * MONTHS_PER_QUARTER
        val startMonthIndex = monthsIn % MONTHS_PER_YEAR
        val actualYear = year + monthsIn / MONTHS_PER_YEAR
        val start = LocalDate.of(actualYear, startMonthIndex + 1, 1)
        val end = start.plusMonths(MONTHS_PER_QUARTER.toLong()).minusDays(1)
        return start.toString() to end.toString()
    }

    /** The quarter that contains [date]. */
    fun quarterOf(date: String, fyStartMonth: Int = FY_START_MONTH): QuarterInfo {
        val d = parse(date)
        val adjustedMonth = (d.monthValue - fyStartMonth + MONTHS_PER_YEAR) % MONTHS_PER_YEAR
        val quarter = adjustedMonth / MONTHS_PER_QUARTER + 1
        val fyYear = if (fyStartMonth > 1 && d.monthValue < fyStartMonth) d.year - 1 else d.year
        val (start, end) = quarterRange(fyYear, quarter, fyStartMonth)
        return QuarterInfo(year = fyYear, quarter = quarter, label = "Q$quarter $fyYear", start = start, end = end)
    }

    /** Whole days from [from] to [to]; negative when [to] is earlier. */
    fun daysBetween(from: String, to: String): Int = ChronoUnit.DAYS.between(parse(from), parse(to)).toInt()
}
