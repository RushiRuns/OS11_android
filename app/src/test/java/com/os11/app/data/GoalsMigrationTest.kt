@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.app.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.OS11DatabaseCallback
import com.os11.app.data.db.migrations.ALL_MIGRATIONS
import com.os11.app.data.db.migrations.MIGRATION_3_4
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

private typealias Table = List<List<String?>>

/**
 * Migration 3 -> 4 (ADR-A17): old single-number goals become objectives with key results, tasks and projects gain
 * `key_result_id`. The database is built from the exported schema `3.json`, so it is a version 3 install, and the
 * result is checked against `4.json`, so a migrated database has exactly the structure of a new one.
 */
@RunWith(RobolectricTestRunner::class)
class GoalsMigrationTest {
    private lateinit var context: Context
    private var helper: SupportSQLiteOpenHelper? = null
    private var room: OS11Database? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB)
    }

    @After
    fun tearDown() {
        room?.close()
        helper?.close()
        context.deleteDatabase(DB)
    }

    // --- conversion of the old goals ---

    @Test
    fun every_old_goal_becomes_an_objective_with_a_progress_key_result() {
        createVersion3 { populate(it) }
        val db = migrate()

        val objectives = db.table(
            "SELECT id, title, notes, period_kind, period_start, period_end, cadence, status, completed_at FROM objectives ORDER BY id",
        )
        assertEquals(
            listOf(
                listOf("g1", "Run 500 km", "Spring training", "custom", "2026-10-01", "2026-12-31", "weekly", "active", null),
                // reached its target: completed, stamped with its last update; no target date: three months on
                listOf(
                    "g2", "Read 10 books", null, "custom", "2026-09-15", "2026-12-14", "weekly", "completed",
                    "2026-10-02T08:00:00.000Z",
                ),
                // target date before the start is ignored
                listOf("g3", "Backwards date", null, "custom", "2026-10-10", "2027-01-09", "weekly", "active", null),
                listOf("g4", "No target", null, "custom", "2026-10-11", "2027-01-10", "weekly", "active", null),
            ),
            objectives,
        )

        val krs = db.table(
            "SELECT id, objective_id, title, kind, start_value, target_value, current_value, status FROM key_results WHERE kind = 'metric' ORDER BY id",
        )
        assertEquals(
            listOf(
                listOf("g1-progress", "g1", "Progress", "metric", "0.0", "500.0", "120.0", null),
                listOf("g2-progress", "g2", "Progress", "metric", "0.0", "10.0", "10.0", null),
                listOf("g3-progress", "g3", "Progress", "metric", "0.0", "100.0", "0.0", null),
                // a target of 0 would break "start must differ from target": it becomes 100
                listOf("g4-progress", "g4", "Progress", "metric", "0.0", "100.0", "0.0", null),
            ),
            krs,
        )
    }

    @Test
    fun linked_tasks_and_projects_attach_to_a_work_key_result_and_the_oldest_goal_wins() {
        createVersion3 { populate(it) }
        val db = migrate()

        assertEquals(
            listOf(listOf("g1-work", "g1"), listOf("g2-work", "g2")),
            db.table("SELECT id, objective_id FROM key_results WHERE kind = 'work' ORDER BY id"),
        )
        // t1 was linked to g1 and to g2; g2 is the older goal.
        assertEquals("g2-work", db.one("SELECT key_result_id FROM tasks WHERE id = 't1'"))
        assertNull(db.one("SELECT key_result_id FROM tasks WHERE id = 't2'"))
        assertEquals("g1-work", db.one("SELECT key_result_id FROM projects WHERE id = 'p1'"))
        // a link to something that no longer exists is simply dropped
        assertEquals("2", db.one("SELECT COUNT(*) FROM tasks"))
    }

    @Test
    fun a_link_to_a_subtask_is_moved_up_to_its_top_level_task_so_it_shows_and_counts() {
        createVersion3 { db ->
            seedBase(db)
            val s = "2026-10-01T09:00:00.000Z"
            for ((id, parent) in listOf("sub" to "t2", "subsub" to "sub")) {
                db.execSQL(
                    "INSERT INTO tasks (id, title, workspace_id, parent_task_id, created_at, updated_at) " +
                        "VALUES ('$id', 'Task $id', 'ws_default', '$parent', '$s', '$s')",
                )
            }
            db.execSQL(
                "INSERT INTO goals (id, title, goal_type, target_value, current_value, created_at, updated_at) " +
                    "VALUES ('g1', 'Goal', 'target', 100, 0, '$s', '$s')",
            )
            db.execSQL("INSERT INTO goal_links VALUES ('g1', 'task', 'subsub')") // two levels down
            db.execSQL("INSERT INTO goal_links VALUES ('g1', 'task', 't1')") // already top level
        }
        val db = migrate()

        assertEquals("g1-work", db.one("SELECT key_result_id FROM tasks WHERE id = 't2'"))
        assertEquals("g1-work", db.one("SELECT key_result_id FROM tasks WHERE id = 't1'"))
        assertNull("the subtasks themselves are not linked", db.one("SELECT key_result_id FROM tasks WHERE id = 'sub'"))
        assertNull(db.one("SELECT key_result_id FROM tasks WHERE id = 'subsub'"))
    }

    @Test
    fun the_old_tables_and_their_sync_rows_are_gone_and_other_sync_rows_stay() {
        createVersion3 { populate(it) }
        val db = migrate()

        assertEquals(
            emptyList<List<String?>>(),
            db.table("SELECT name FROM sqlite_master WHERE type = 'table' AND name IN ('goals', 'goal_links')"),
        )
        assertEquals("0", db.one("SELECT COUNT(*) FROM sync_queue WHERE entity = 'goals'"))
        assertEquals("0", db.one("SELECT COUNT(*) FROM sync_field_clock WHERE entity = 'goals'"))
        assertEquals("0", db.one("SELECT COUNT(*) FROM sync_tombstone WHERE entity = 'goals'"))
        assertEquals("1", db.one("SELECT COUNT(*) FROM sync_queue WHERE entity = 'tasks'"))
        assertEquals("1", db.one("SELECT COUNT(*) FROM sync_field_clock WHERE entity = 'tasks'"))
    }

    @Test
    fun a_database_without_goals_just_gets_the_new_empty_tables() {
        createVersion3 { seedBase(it) }
        val db = migrate()

        assertEquals("0", db.one("SELECT COUNT(*) FROM objectives"))
        assertEquals("0", db.one("SELECT COUNT(*) FROM key_results"))
        assertEquals("2", db.one("SELECT COUNT(*) FROM tasks"))
    }

    // --- structure ---

    @Test
    fun the_migrated_structure_is_exactly_what_room_expects_for_version_4() {
        createVersion3 { populate(it) }
        val db = migrate()
        val schema = schema(4)

        for (entity in schema.getValue("entities").jsonArray.map { it.jsonObject }) {
            val table = entity.getValue("tableName").jsonPrimitive.content

            val actual = db.table("PRAGMA table_info($table)")
                .associate { it[1]!! to Triple(it[3] == "1", it[4]?.trim('\''), it[5]!!.toInt() > 0) }
            val expectedFields = entity.getValue("fields").jsonArray.map { it.jsonObject }
            val keys = entity.getValue("primaryKey").jsonObject.getValue("columnNames").jsonArray
                .map { it.jsonPrimitive.content }.toSet()
            assertEquals("$table columns", expectedFields.map { f -> col(f) }.toSet(), actual.keys)
            for (f in expectedFields) {
                val name = col(f)
                val (notNull, default, isKey) = actual.getValue(name)
                assertEquals("$table.$name not null", f["notNull"]?.jsonPrimitive?.boolean == true, notNull || isKey)
                assertEquals("$table.$name default", f["defaultValue"]?.jsonPrimitive?.content?.trim('\''), default)
                assertEquals("$table.$name primary key", name in keys, isKey)
            }

            val actualFks = db.table("PRAGMA foreign_key_list($table)").map {
                listOf(it[2], it[3], it[4], it[6], it[5])
            }.toSet()
            val expectedFks = entity["foreignKeys"]?.jsonArray.orEmpty().map { it.jsonObject }.map { fk ->
                listOf(
                    fk.getValue("table").jsonPrimitive.content,
                    fk.getValue("columns").jsonArray[0].jsonPrimitive.content,
                    fk.getValue("referencedColumns").jsonArray[0].jsonPrimitive.content,
                    fk.getValue("onDelete").jsonPrimitive.content,
                    fk.getValue("onUpdate").jsonPrimitive.content,
                )
            }.toSet()
            assertEquals("$table foreign keys", expectedFks, actualFks)
        }

        // Indexes Room declares, plus the three partial ones that exist only in a real database.
        val declared = schema.getValue("entities").jsonArray.flatMap { it.jsonObject["indices"]?.jsonArray.orEmpty() }
            .map { it.jsonObject.getValue("name").jsonPrimitive.content }.toSet()
        val actualIndexes = db.table("SELECT name FROM sqlite_master WHERE type = 'index' AND sql IS NOT NULL")
            .map { it[0]!! }.toSet()
        assertEquals(declared, actualIndexes)
    }

    @Test
    fun running_the_migration_twice_changes_nothing() {
        // Room retries an interrupted migration on the next launch.
        createVersion3 { populate(it) }
        val db = migrate()
        val once = dump(db)

        MIGRATION_3_4.migrate(db)

        assertEquals(once, dump(db))
    }

    @Test
    fun with_foreign_keys_enforced_no_row_is_lost_or_orphaned() {
        createVersion3 { populate(it) }
        val db = openPlain()
        db.setForeignKeyConstraintsEnabled(true)
        db.beginTransaction()
        try {
            MIGRATION_3_4.migrate(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        assertEquals(emptyList<List<String?>>(), db.table("PRAGMA foreign_key_check"))
        assertEquals("2", db.one("SELECT COUNT(*) FROM tasks"))
        assertEquals("1", db.one("SELECT COUNT(*) FROM projects"))
        assertEquals("4", db.one("SELECT COUNT(*) FROM objectives"))
    }

    @Test
    fun opening_through_room_upgrades_a_version_3_database_to_the_current_version() {
        createVersion3 { populate(it) }
        val built = Room.databaseBuilder(context, OS11Database::class.java, DB)
            .addCallback(OS11DatabaseCallback())
            .allowMainThreadQueries()
            .also { b -> ALL_MIGRATIONS.forEach { b.addMigrations(it) } }
            .build()
        room = built
        val db = built.openHelper.writableDatabase

        assertEquals("6", db.one("PRAGMA user_version"))
        assertEquals("4", db.one("SELECT COUNT(*) FROM objectives"))
        // the DAO reads what the migration wrote
        assertEquals(4, kotlinx.coroutines.runBlocking { built.okrDao().getObjectives().size })
        assertEquals(8 - 2, kotlinx.coroutines.runBlocking { built.okrDao().getKeyResults().size })
    }

    // --- fixture ---

    private fun seedBase(db: SQLiteDatabase) {
        val s = "2026-10-01T09:00:00.000Z"
        db.execSQL(
            "INSERT INTO workspaces (id, name, created_at, updated_at) VALUES ('ws_default', 'Personal', '$s', '$s')",
        )
        db.execSQL(
            "INSERT INTO areas (id, workspace_id, name, sort_order, is_default, created_at, updated_at) " +
                "VALUES ('area_default', 'ws_default', 'Personal', 0, 1, '$s', '$s')",
        )
        db.execSQL(
            "INSERT INTO projects (id, workspace_id, name, created_at, updated_at) VALUES ('p1', 'ws_default', 'P1', '$s', '$s')",
        )
        for (id in listOf("t1", "t2")) {
            db.execSQL(
                "INSERT INTO tasks (id, title, workspace_id, created_at, updated_at) VALUES ('$id', 'Task $id', 'ws_default', '$s', '$s')",
            )
        }
    }

    private fun populate(db: SQLiteDatabase) {
        seedBase(db)
        fun goal(
            id: String,
            title: String,
            desc: String?,
            date: String?,
            target: Double,
            current: Double,
            created: String,
            updated: String,
        ) = db.execSQL(
            "INSERT INTO goals (id, title, description, goal_type, target_date, target_value, current_value, " +
                "streak_count, last_progress_at, created_at, updated_at) VALUES (?, ?, ?, 'target', ?, ?, ?, 3, NULL, ?, ?)",
            arrayOf(id, title, desc, date, target, current, created, updated),
        )
        goal(
            "g1",
            "Run 500 km",
            "Spring training",
            "2026-12-31",
            500.0,
            120.0,
            "2026-10-01T09:00:00.000Z",
            "2026-10-05T10:00:00.000Z",
        )
        goal("g2", "Read 10 books", null, null, 10.0, 10.0, "2026-09-15T08:00:00.000Z", "2026-10-02T08:00:00.000Z")
        goal(
            "g3",
            "Backwards date",
            null,
            "2026-01-01",
            100.0,
            0.0,
            "2026-10-10T08:00:00.000Z",
            "2026-10-10T08:00:00.000Z",
        )
        goal("g4", "No target", null, null, 0.0, 0.0, "2026-10-11T08:00:00.000Z", "2026-10-11T08:00:00.000Z")
        for ((g, type, resource) in listOf(
            Triple("g1", "task", "t1"),
            Triple("g1", "project", "p1"),
            Triple("g2", "task", "t1"),
            Triple("g2", "task", "ghost-task"),
        )) {
            db.execSQL(
                "INSERT INTO goal_links (goal_id, resource_type, resource_id) VALUES ('$g', '$type', '$resource')",
            )
        }
        val s = "2026-10-05T10:00:00.000Z"
        db.execSQL(
            "INSERT INTO sync_queue (id, operation, entity, entity_id, payload, created_at) VALUES ('q1', 'upsert', 'goals', 'g1', '{}', '$s')",
        )
        db.execSQL(
            "INSERT INTO sync_queue (id, operation, entity, entity_id, payload, created_at) VALUES ('q2', 'upsert', 'tasks', 't1', '{}', '$s')",
        )
        db.execSQL("INSERT INTO sync_field_clock (entity, entity_id, field, hlc) VALUES ('goals', 'g1', 'title', 'h1')")
        db.execSQL("INSERT INTO sync_field_clock (entity, entity_id, field, hlc) VALUES ('tasks', 't1', 'title', 'h2')")
        db.execSQL(
            "INSERT INTO sync_tombstone (entity, entity_id, hlc, deleted_at) VALUES ('goals', 'old', 'h3', '$s')",
        )
    }

    /** A real version 3 database: the tables, indexes and setup queries of `3.json`, plus the partial indexes. */
    private fun createVersion3(populate: (SQLiteDatabase) -> Unit) {
        val schema = schema(3)
        val file = context.getDatabasePath(DB)
        file.parentFile?.mkdirs()
        val raw = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            raw.setForeignKeyConstraintsEnabled(true)
            for (entity in schema.getValue("entities").jsonArray.map { it.jsonObject }) {
                val table = entity.getValue("tableName").jsonPrimitive.content
                raw.execSQL(entity.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                for (index in entity["indices"]?.jsonArray.orEmpty()) {
                    raw.execSQL(
                        index.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table),
                    )
                }
            }
            schema.getValue("setupQueries").jsonArray.forEach { raw.execSQL(it.jsonPrimitive.content) }
            OS11DatabaseCallback.INDEX_STATEMENTS.forEach { statement ->
                runCatching { raw.execSQL(statement) }.onFailure { raw.execSQL(statement.substringBefore("WHERE")) }
            }
            populate(raw)
            raw.version = 3
        } finally {
            raw.close()
        }
    }

    private fun schema(version: Int): JsonObject {
        val relative = "schemas/com.os11.app.data.db.OS11Database/$version.json"
        val file = File(relative).takeIf { it.exists() } ?: File("app/$relative")
        assertTrue("Schema $version.json must exist", file.exists())
        return Json.parseToJsonElement(file.readText()).jsonObject.getValue("database").jsonObject
    }

    private fun col(field: JsonObject) = field.getValue("columnName").jsonPrimitive.content

    private fun openPlain(): SupportSQLiteDatabase {
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(DB)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(3) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                },
            )
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(configuration).also { helper = it }.writableDatabase
    }

    private fun migrate(): SupportSQLiteDatabase = openPlain().also { MIGRATION_3_4.migrate(it) }

    private fun Cursor.toTable(): Table = use {
        buildList {
            while (moveToNext()) add(List(columnCount) { i -> if (isNull(i)) null else getString(i) })
        }
    }

    private fun SupportSQLiteDatabase.table(sql: String): Table = query(sql).toTable()

    private fun SupportSQLiteDatabase.one(sql: String): String? = table(sql).single().single()

    private fun dump(db: SupportSQLiteDatabase): Map<String, Table> {
        val tables = db.table(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name <> 'android_metadata' ORDER BY name",
        ).map {
            it[0]!!
        }
        return tables.associateWith { db.table("SELECT * FROM $it") }
    }

    private companion object {
        const val DB = "goals-migration.db"
    }
}
