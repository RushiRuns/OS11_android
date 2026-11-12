package com.os11.app.ui.features.task

/** The units the repeat picker offers. [freq] is the RFC 5545 FREQ value the recurrence engine reads. */
enum class RecurrenceUnit(val freq: String, val singular: String, val plural: String) {
    Day("DAILY", "day", "days"),
    Week("WEEKLY", "week", "weeks"),
    Month("MONTHLY", "month", "months"),
    Year("YEARLY", "year", "years"),
}

/** "Every [interval] [unit]". */
data class RecurrenceChoice(val unit: RecurrenceUnit, val interval: Int)

/** Builds and reads the simple repeat rules the picker supports. Anything richer is left alone. */
object RecurrenceRules {
    const val MAX_INTERVAL = 99
    private const val PREFIX = "RRULE:"

    fun build(unit: RecurrenceUnit, interval: Int): String {
        val n = interval.coerceIn(1, MAX_INTERVAL)
        return if (n == 1) "FREQ=${unit.freq}" else "FREQ=${unit.freq};INTERVAL=$n"
    }

    /** The picker's choice for [rule], or null when the rule is empty or uses parts the picker cannot express. */
    fun parse(rule: String?): RecurrenceChoice? {
        val parts = rule?.trim()?.removePrefix(PREFIX)?.split(";")?.filter { it.isNotBlank() } ?: return null
        val values = parts.associate { part ->
            val pieces = part.split("=", limit = 2)
            pieces[0].uppercase() to pieces.getOrElse(1) { "" }
        }
        if (!values.keys.all { it == "FREQ" || it == "INTERVAL" }) return null
        val unit = RecurrenceUnit.entries.firstOrNull { it.freq == values["FREQ"] } ?: return null
        val interval = if ("INTERVAL" in values) values["INTERVAL"]?.toIntOrNull() ?: return null else 1
        if (interval < 1) return null
        return RecurrenceChoice(unit, interval)
    }

    fun label(rule: String?): String {
        if (rule == null) return "Does not repeat"
        val choice = parse(rule) ?: return "Custom ($rule)"
        return if (choice.interval == 1) {
            "Every ${choice.unit.singular}"
        } else {
            "Every ${choice.interval} ${choice.unit.plural}"
        }
    }
}
