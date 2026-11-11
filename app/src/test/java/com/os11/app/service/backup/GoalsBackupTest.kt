@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.app.service.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.db.DatabaseInitializer
import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.KeyResultEntity
import com.os11.app.data.db.entities.KrCheckInEntity
import com.os11.app.data.db.entities.KrHabitLogEntity
import com.os11.app.data.db.entities.ObjectiveEntity
import com.os11.app.data.db.entities.ProjectEntity
import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.sync.TrackedWriter
import com.os11.domain.id.DefaultIdGenerator
import com.os11.domain.id.DeterministicIds
import com.os11.domain.logic.sync.DefaultHlcClock
import com.os11.domain.result.AppResult
import com.os11.domain.time.TestClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Goals in the JSON backup, the owner's safety net: they must survive export and import, and an older backup (made
 * before database version 4) must still import, with its single-number goals turned into objectives.
 */
@RunWith(RobolectricTestRunner::class)
class GoalsBackupTest {
    private lateinit var source: OS11Database
    private lateinit var target: OS11Database
    private lateinit var exporter: BackupService
    private lateinit var importer: BackupService
    private val clock = TestClock(1_790_000_000_000L)
    private val workspace = DeterministicIds.defaultWorkspaceId()

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        source = OS11Database.buildInMemory(context)
        target = OS11Database.buildInMemory(context)
        val ids = DefaultIdGenerator()
        DatabaseInitializer.seedDefaults(source, clock)
        DatabaseInitializer.seedDefaults(target, clock)
        exporter =
            BackupService(
                source,
                TrackedWriter(source, DefaultHlcClock(clock, "d1"), clock, ids),
                clock,
                ids,
                Dispatchers.Unconfined,
            )
        importer =
            BackupService(
                target,
                TrackedWriter(target, DefaultHlcClock(clock, "d2"), clock, ids),
                clock,
                ids,
                Dispatchers.Unconfined,
            )
    }

    @After
    fun tearDown() {
        source.close()
        target.close()
    }

    private fun task(id: String, kr: String? = null) = TaskEntity(
        id = id,
        title = "Task $id",
        workspaceId = workspace,
        keyResultId = kr,
        createdAt = clock.nowIso(),
        updatedAt = clock.nowIso(),
    )

    @Test
    fun goals_key_results_history_and_links_survive_export_and_import() = runBlocking {
        val now = clock.nowIso()
        val dao = source.okrDao()
        dao.upsertObjective(
            ObjectiveEntity("o1", "Launch", "why", null, "quarter", "2026-10-01", "2026-12-31", "biweekly", "active", null, now, now),
        )
        dao.upsertKeyResult(
            KeyResultEntity("m1", "o1", "Revenue", "metric", "$", 0.0, 100.0, 40.0, "at_risk", 1000.0, now, now),
        )
        dao.upsertKeyResult(
            KeyResultEntity("w1", "o1", "Redesign", "work", sortOrder = 2000.0, createdAt = now, updatedAt = now),
        )
        dao.upsertKeyResult(
            KeyResultEntity(
                "h1",
                "o1",
                "Run",
                "habit",
                targetValue = 3.0,
                sortOrder = 3000.0,
                createdAt = now,
                updatedAt = now,
            ),
        )
        dao.insertCheckIn(KrCheckInEntity("c1", "m1", "2026-10-05", 40.0, "at_risk", "slow", now))
        dao.insertHabitLog(KrHabitLogEntity("h1", "2026-10-05", now))
        source.taskDao().upsert(task("t1"))
        source.projectDao().upsert(
            ProjectEntity(id = "p1", workspaceId = workspace, name = "P1", createdAt = now, updatedAt = now),
        )
        dao.setTaskKeyResult("t1", "w1")
        dao.setProjectKeyResult("p1", "w1")

        val json = (exporter.exportToJson() as AppResult.Ok).value
        assertTrue(
            "export uses the desktop's names",
            json.contains("\"keyResults\"") && json.contains("\"krCheckIns\""),
        )
        val result = importer.importFromJson(json)
        assertTrue(result.isOk)

        val out = target.okrDao()
        val objective = out.getObjective("o1")!!
        assertEquals("Launch", objective.title)
        assertEquals("biweekly", objective.cadence)
        assertEquals("quarter", objective.periodKind)
        assertEquals(3, out.getKeyResultsFor("o1").size)
        val metric = out.getKeyResult("m1")!!
        assertEquals(40.0, metric.currentValue, 0.0)
        assertEquals("at_risk", metric.status)
        assertEquals("slow", out.getCheckInsOf("m1").single().note)
        assertEquals("2026-10-05", out.getHabitLogsOf("h1").single().logDate)
        assertEquals("w1", target.taskDao().getById("t1")!!.keyResultId)
        assertEquals("w1", target.projectDao().getById("p1")!!.keyResultId)
    }

    @Test
    fun a_backup_from_before_goals_existed_still_imports() = runBlocking {
        val result = importer.importFromJson("""{"version":1,"tasks":[{"id":"t1","title":"Old task"}]}""")

        assertTrue(result.isOk)
        assertNotNull(target.taskDao().getById("t1"))
        assertTrue(target.okrDao().getObjectives().isEmpty())
    }

    @Test
    fun an_old_single_number_goal_becomes_an_objective_with_a_progress_key_result_and_its_links() = runBlocking {
        val legacy = """
            {"version":1,"source":"os11_android",
             "tasks":[{"id":"t1","title":"Linked task"}],
             "projects":[{"id":"p1","name":"Linked project"}],
             "goals":[
               {"id":"g1","title":"Run 500 km","description":"Spring","goal_type":"target","target_date":"2026-12-31",
                "target_value":500.0,"current_value":120.0,"streak_count":3,
                "created_at":"2026-10-01T09:00:00.000Z","updated_at":"2026-10-05T10:00:00.000Z"},
               {"id":"g2","title":"Done already","target_value":10.0,"current_value":10.0,
                "created_at":"2026-09-15T08:00:00.000Z","updated_at":"2026-10-02T08:00:00.000Z"}],
             "goal_links":[
               {"goal_id":"g1","resource_type":"task","resource_id":"t1"},
               {"goal_id":"g1","entity_type":"project","entity_id":"p1"},
               {"goal_id":"g1","resource_type":"task","resource_id":"not-in-the-file"}]}
        """.trimIndent()

        val result = importer.importFromJson(legacy)

        assertTrue((result as? AppResult.Err)?.error?.userMessage().orEmpty(), result.isOk)
        val dao = target.okrDao()
        val g1 = dao.getObjective("g1")!!
        assertEquals("Spring", g1.notes)
        assertEquals("2026-10-01", g1.periodStart)
        assertEquals("2026-12-31", g1.periodEnd)
        assertEquals("active", g1.status)
        val progress = dao.getKeyResult("g1-progress")!!
        assertEquals(500.0, progress.targetValue, 0.0)
        assertEquals(120.0, progress.currentValue, 0.0)
        assertEquals("completed", dao.getObjective("g2")!!.status)
        assertEquals("g1-work", target.taskDao().getById("t1")!!.keyResultId)
        assertEquals("g1-work", target.projectDao().getById("p1")!!.keyResultId)
        assertNotNull(dao.getKeyResult("g1-work"))
        assertNull("a goal with no links gets no work key result", dao.getKeyResult("g2-work"))
    }

    @Test
    fun an_old_link_to_a_subtask_counts_through_its_top_level_task_and_the_oldest_goal_wins() = runBlocking {
        val legacy = """
            {"version":1,
             "tasks":[{"id":"parent","title":"Parent"},{"id":"child","title":"Child","parent_task_id":"parent"},
                      {"id":"shared","title":"Shared"}],
             "goals":[
               {"id":"newer","title":"Newer","created_at":"2026-10-10T08:00:00.000Z"},
               {"id":"older","title":"Older","created_at":"2026-09-01T08:00:00.000Z"}],
             "goal_links":[
               {"goal_id":"newer","resource_type":"task","resource_id":"shared"},
               {"goal_id":"older","resource_type":"task","resource_id":"shared"},
               {"goal_id":"older","resource_type":"task","resource_id":"child"}]}
        """.trimIndent()

        assertTrue(importer.importFromJson(legacy).isOk)

        assertEquals("older-work", target.taskDao().getById("parent")!!.keyResultId)
        assertNull("the subtask itself is not linked", target.taskDao().getById("child")!!.keyResultId)
        assertEquals("older-work", target.taskDao().getById("shared")!!.keyResultId)
    }

    @Test
    fun a_task_that_points_at_a_key_result_missing_from_the_file_is_imported_unlinked() = runBlocking {
        val json = """{"version":1,"tasks":[{"id":"t1","title":"Orphan link","key_result_id":"nope"}]}"""

        assertTrue(importer.importFromJson(json).isOk)

        assertNull(target.taskDao().getById("t1")!!.keyResultId)
    }
}
