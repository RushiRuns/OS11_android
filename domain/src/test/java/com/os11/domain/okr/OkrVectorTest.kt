package com.os11.domain.okr

import com.os11.domain.logic.okr.KeyResultKind
import com.os11.domain.logic.okr.KeyResultStatus
import com.os11.domain.logic.okr.ObjectiveCadence
import com.os11.domain.logic.okr.ObjectiveStatus
import com.os11.domain.logic.okr.OkrCheckIn
import com.os11.domain.logic.okr.OkrDates
import com.os11.domain.logic.okr.OkrKeyResult
import com.os11.domain.logic.okr.OkrObjective
import com.os11.domain.logic.okr.OkrProgress
import com.os11.domain.logic.okr.OkrStatus
import com.os11.domain.logic.okr.OkrValidation
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@Serializable
private data class Vectors(
    val metricProgress: List<MetricCase>,
    val objectiveProgress: List<ObjectiveProgressCase>,
    val addMonthsClamped: List<AddMonthsCase>,
    val addDays: List<AddDaysCase>,
    val period: List<PeriodCase>,
    val quarterRange: List<QuarterRangeCase>,
    val currentQuarter: List<CurrentQuarterCase>,
    val pace: List<PaceCase>,
    val nextCheckIn: List<NextCheckInCase>,
    val due: List<DueCase>,
    val listState: List<ListStateCase>,
    val validation: List<ValidationCase>,
)

@Serializable
private data class MetricCase(
    val id: String,
    val start: Double,
    val target: Double,
    val current: Double,
    val expected: Int,
)

@Serializable
private data class ObjectiveProgressCase(val id: String, val values: List<Int>, val expected: Int)

@Serializable
private data class AddMonthsCase(val id: String, val date: String, val months: Int, val expected: String)

@Serializable
private data class AddDaysCase(val id: String, val date: String, val days: Int, val expected: String)

@Serializable
private data class PeriodCase(val id: String, val start: String, val end: String, val days: Int, val weeks: Int)

@Serializable
private data class QuarterRangeCase(
    val id: String,
    val year: Int,
    val quarter: Int,
    val fyStartMonth: Int,
    val start: String,
    val end: String,
)

@Serializable
private data class CurrentQuarterCase(
    val id: String,
    val date: String,
    val fyStartMonth: Int,
    val year: Int,
    val quarter: Int,
    val label: String,
    val start: String,
    val end: String,
)

@Serializable
private data class PaceCase(
    val id: String,
    val periodStart: String,
    val periodEnd: String,
    val progress: Int,
    val today: String,
    val behind: Boolean,
    val expected: Int? = null,
)

@Serializable
private data class NextCheckInCase(
    val id: String,
    val last: String?,
    val periodStart: String,
    val cadence: String,
    val expected: String,
)

@Serializable
private data class DueCase(
    val id: String,
    val status: String,
    val cadence: String,
    val periodStart: String,
    val keyResults: Int,
    val lastCheckIn: String?,
    val today: String,
    val isDue: Boolean,
    val isOverdue: Boolean,
    val daysOverdue: Int,
    val dueDate: String,
)

@Serializable
private data class ListStateCase(
    val id: String,
    val status: String,
    val health: String?,
    val behind: Boolean,
    val isDue: Boolean,
    val isOverdue: Boolean,
    val today: String,
    val periodEnd: String,
    val expected: String?,
)

@Serializable
private data class ValidationCase(
    val id: String,
    val target: String,
    val title: String,
    val start: String? = null,
    val end: String? = null,
    val kind: String? = null,
    val startValue: Double = 0.0,
    val targetValue: Double = 0.0,
    val expected: String?,
)

/** Runs `vectors/okr_vectors.json`, the cases shared with the desktop's `okr-domain.test.ts`. */
private val JSON = Json { ignoreUnknownKeys = true }

class OkrVectorTest {
    private val vectors: Vectors = run {
        val stream = javaClass.classLoader?.getResourceAsStream("vectors/okr_vectors.json")
            ?: error("vectors/okr_vectors.json not found")
        JSON.decodeFromString(stream.bufferedReader().use { it.readText() })
    }

    @Test
    fun `metric progress vectors`() {
        assertTrue(vectors.metricProgress.size >= 10)
        for (c in vectors.metricProgress) {
            assertEquals(c.id, c.expected, OkrProgress.metricProgress(c.start, c.target, c.current))
        }
    }

    @Test
    fun `objective progress vectors`() {
        for (c in vectors.objectiveProgress) {
            val ids = c.values.indices.map { "kr$it" }
            val byId = ids.zip(c.values).toMap()
            assertEquals(c.id, c.expected, OkrProgress.objectiveProgress(ids, byId))
        }
    }

    @Test
    fun `date vectors`() {
        for (c in vectors.addMonthsClamped) assertEquals(c.id, c.expected, OkrDates.addMonthsClamped(c.date, c.months))
        for (c in vectors.addDays) assertEquals(c.id, c.expected, OkrDates.addDays(c.date, c.days))
        for (c in vectors.period) {
            assertEquals("${c.id} days", c.days, OkrDates.daysInPeriod(c.start, c.end))
            assertEquals("${c.id} weeks", c.weeks, OkrDates.weeksInPeriod(c.start, c.end))
        }
    }

    @Test
    fun `quarter vectors`() {
        for (c in vectors.quarterRange) {
            assertEquals(c.id, c.start to c.end, OkrDates.quarterRange(c.year, c.quarter, c.fyStartMonth))
        }
        for (c in vectors.currentQuarter) {
            val q = OkrDates.quarterOf(c.date, c.fyStartMonth)
            assertEquals("${c.id} year", c.year, q.year)
            assertEquals("${c.id} quarter", c.quarter, q.quarter)
            assertEquals("${c.id} label", c.label, q.label)
            assertEquals("${c.id} start", c.start, q.start)
            assertEquals("${c.id} end", c.end, q.end)
        }
    }

    @Test
    fun `pace vectors`() {
        for (c in vectors.pace) {
            val objective = objective(ObjectiveStatus.ACTIVE, c.periodStart, c.periodEnd)
            val pace = OkrStatus.paceState(objective, c.progress, c.today)
            assertEquals(c.id, c.behind, pace.isBehindPace)
            c.expected?.let { assertEquals("${c.id} expected progress", it, pace.expectedProgress) }
        }
    }

    @Test
    fun `next check-in vectors`() {
        for (c in vectors.nextCheckIn) {
            val cadence = ObjectiveCadence.fromValue(c.cadence)!!
            assertEquals(c.id, c.expected, OkrStatus.nextCheckInDate(c.last, c.periodStart, cadence))
        }
    }

    @Test
    fun `due vectors`() {
        for (c in vectors.due) {
            val objective = OkrObjective(
                id = "obj",
                status = ObjectiveStatus.fromValue(c.status)!!,
                periodStart = c.periodStart,
                periodEnd = "2026-12-31",
                cadence = ObjectiveCadence.fromValue(c.cadence)!!,
            )
            val krs = (1..c.keyResults).map { OkrKeyResult("kr$it", "obj", KeyResultKind.METRIC) }
            val checkIns = c.lastCheckIn?.let { last -> krs.map { OkrCheckIn(it.id, last) } }.orEmpty()
            val due = OkrStatus.dueInfo(objective, krs, checkIns, c.today)
            assertEquals("${c.id} isDue", c.isDue, due.isDue)
            assertEquals("${c.id} isOverdue", c.isOverdue, due.isOverdue)
            assertEquals("${c.id} daysOverdue", c.daysOverdue, due.daysOverdue)
            assertEquals("${c.id} dueDate", c.dueDate, due.dueDate)
        }
    }

    @Test
    fun `list state precedence vectors`() {
        for (c in vectors.listState) {
            val objective = objective(ObjectiveStatus.fromValue(c.status)!!, "2026-10-01", c.periodEnd)
            val due = com.os11.domain.logic.okr.DueResult(c.isDue, c.isOverdue, "", if (c.isOverdue) 2 else 0)
            val state = OkrStatus.objectiveListState(
                objective,
                KeyResultStatus.fromValue(c.health),
                c.behind,
                due,
                c.today,
            )
            assertEquals(c.id, c.expected, state?.name)
        }
    }

    @Test
    fun `validation vectors`() {
        for (c in vectors.validation) {
            val error = when (c.target) {
                "objective" -> OkrValidation.validateObjective(c.title, c.start, c.end)
                else -> OkrValidation.validateKeyResult(
                    c.title,
                    KeyResultKind.fromValue(c.kind)!!,
                    c.startValue,
                    c.targetValue,
                )
            }
            if (c.expected == null) assertNull(c.id, error) else assertEquals(c.id, c.expected, error?.name)
        }
    }

    private fun objective(status: ObjectiveStatus, start: String, end: String) =
        OkrObjective("obj", status, start, end, ObjectiveCadence.WEEKLY)
}
