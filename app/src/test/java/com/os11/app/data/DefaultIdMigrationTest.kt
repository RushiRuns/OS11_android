package com.os11.app.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.os11.app.data.db.DatabaseInitializer
import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.OS11DatabaseCallback
import com.os11.app.data.db.migrations.ALL_MIGRATIONS
import com.os11.app.data.db.migrations.LEGACY_DEFAULT_AREA_ID
import com.os11.app.data.db.migrations.LEGACY_DEFAULT_WORKSPACE_ID
import com.os11.app.data.db.migrations.MIGRATION_2_3
import com.os11.app.data.db.migrations.defaultIdMigrationStatements
import com.os11.domain.id.DeterministicIds
import com.os11.domain.logic.sync.Hlc
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

private typealias Rows = List<List<String?>>

/**
 * Migration 2 -> 3 (ADR-A15 decision 1): the default workspace and area change from the UUIDv5 values Android used
 * to the desktop's `ws_default` / `area_default`.
 *
 * The test database is built from the exported schema `2.json`, so it has exactly the tables, indices and
 * foreign keys a version 2 install has, plus the FTS triggers that `OS11DatabaseCallback.onCreate` adds. It is then
 * filled the way a real phone is: a renamed default area, several areas and projects, subtasks, trashed and done
 * tasks, reminders, sync outbox rows, field clocks, history. After the migration every row of every table must be
 * the old row with only the two ids replaced, nothing may be lost, and no table may still contain a legacy id.
 *
 * Not covered here: Robolectric's host SQLite has no FTS5 (the fixture prints "FTS5 triggers present: false"), so the
 * search-index triggers that fire on every task UPDATE are missing from this test. They are checked on a phone, with
 * the real bundled SQLite and the real driver path, on the perf copy (IMPROVEMENT_PLAN task P4.1).
 */
@RunWith(RobolectricTestRunner::class)
class DefaultIdMigrationTest {

    private lateinit var context: Context
    private var room: OS11Database? = null
    private var plainHelper: SupportSQLiteOpenHelper? = null
    private var ftsAvailable = false

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB_NAME)
    }

    @After
    fun tearDown() {
        room?.close()
        plainHelper?.close()
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun legacy_constants_are_the_ids_that_versions_1_and_2_generated() {
        assertEquals(
            DeterministicIds.uuidv5(DeterministicIds.OS11_NAMESPACE, "workspace:default").toString(),
            LEGACY_DEFAULT_WORKSPACE_ID,
        )
        assertEquals(
            DeterministicIds.uuidv5(DeterministicIds.OS11_NAMESPACE, "area:default").toString(),
            LEGACY_DEFAULT_AREA_ID,
        )
    }

    @Test
    fun a_fresh_install_gets_the_desktop_default_ids_and_no_legacy_rows() {
        val db = openThroughRoom()

        assertEquals(listOf(listOf(NEW_WS)), db.rows("SELECT id FROM workspaces"))
        assertEquals(listOf(listOf(NEW_AREA)), db.rows("SELECT id FROM areas"))
        assertEquals(listOf(listOf("6")), db.rows("PRAGMA user_version"))
        assertNoLegacyIds(db.asQuery())
        // A new database must end up exactly like a migrated one, partial indexes included.
        val expected =
            declaredIndexNames(CURRENT_SCHEMA) +
                if (hostSupportsPartialIndexes()) OS11DatabaseCallback.PARTIAL_INDEX_NAMES else emptyList()
        assertEquals(expected, explicitIndexNames(db.asQuery()))
    }

    @Test
    fun migrating_a_realistic_database_through_room_to_the_current_schema_changes_only_the_two_ids() {
        createVersion2Database { populateLegacyUser(it) }
        val before = readOnly { dumpAll(it.asQuery()) }
        // Sanity check of the fixture itself: it really is a version 2 database full of legacy ids.
        assertTrue(legacyOccurrences(before).isNotEmpty())

        val db = openThroughRoom()
        val after = dumpAll(db.asQuery(), roomTables())

        assertEquals(listOf(listOf("6")), db.rows("PRAGMA user_version"))
        assertNoLegacyIds(db.asQuery())
        assertNoForeignKeyViolations(db.asQuery())
        // The strong claim: every table, every cell is the old value with the two ids swapped. Nothing else moved.
        // That includes updated_at (a sync-visible change would be wrong), row counts and the Home area's edits.
        // Version 3 -> 4 adds columns and tables, so the comparison reads the version 2 columns only.
        val expected = before.mapValues { (_, rows) -> rows.map { row -> row.map(::mapLegacy) } }
        for (table in roomTables()) {
            assertEquals("table $table", sorted(expected.getValue(table)), sorted(after.getValue(table)))
        }
        assertDefaultRowsKeepUserEdits(db.asQuery())
        assertSearchStillWorks(db)
    }

    @Test
    fun the_migration_alone_is_safe_with_foreign_keys_enforced_and_leaves_no_index_room_does_not_know() {
        // Room may or may not have foreign keys switched on while it migrates (the driver path and the framework
        // path differ). The migration must not depend on it: with enforcement ON, deleting the old workspace while
        // any task still pointed at it would cascade-delete the task.
        createVersion2Database { populateLegacyUser(it) }
        val before = readOnly { dumpAll(it.asQuery()) }
        // The fixture has what a real phone has: the three partial indexes next to Room's own.
        assertEquals(
            declaredIndexNames(2) + OS11DatabaseCallback.PARTIAL_INDEX_NAMES,
            readOnly { explicitIndexNames(it.asQuery()) },
        )

        val db = openPlainSupportDatabase()
        db.setForeignKeyConstraintsEnabled(true)
        assertEquals(listOf(listOf("1")), db.rows("PRAGMA foreign_keys"))
        db.beginTransaction()
        try {
            MIGRATION_2_3.migrate(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        val after = dumpAll(db.asQuery())
        assertNoLegacyIds(db.asQuery())
        assertNoForeignKeyViolations(db.asQuery())
        val expected = before.mapValues { (_, rows) -> rows.map { row -> row.map(::mapLegacy) } }
        for (table in tableNames()) {
            assertEquals("table $table", sorted(expected.getValue(table)), sorted(after.getValue(table)))
        }
        // Room checks the indexes of every table right after a migration and throws on any it does not declare. On the
        // first phone test that crashed the app at launch ("Migration didn't properly handle: tasks"), because this
        // host's Room check is too lenient to show it, the test looks at the database itself.
        assertEquals(declaredIndexNames(3), explicitIndexNames(db.asQuery()))
    }

    @Test
    fun the_partial_indexes_come_back_when_the_app_opens_the_database() {
        createVersion2Database { populateLegacyUser(it) }
        val db = openThroughRoom()

        val expected =
            declaredIndexNames(CURRENT_SCHEMA) +
                if (hostSupportsPartialIndexes()) OS11DatabaseCallback.PARTIAL_INDEX_NAMES else emptyList()
        assertEquals(expected, explicitIndexNames(db.asQuery()))
    }

    @Test
    fun running_the_statements_a_second_time_changes_nothing() {
        // A migration that crashed half way is retried by Room on the next launch, so it has to be repeatable.
        createVersion2Database { populateLegacyUser(it) }
        val db = openThroughRoom()
        val once = dumpAll(db.asQuery(), roomTables())

        defaultIdMigrationStatements().forEach { db.execSQL(it) }
        val twice = dumpAll(db.asQuery(), roomTables())

        for (table in roomTables()) {
            assertEquals("table $table", sorted(once.getValue(table)), sorted(twice.getValue(table)))
        }
    }

    @Test
    fun a_database_that_already_holds_the_desktop_defaults_is_merged_not_duplicated() {
        // The owner imported a desktop JSON backup earlier: the desktop's ws_default / area_default rows (with their
        // own tasks and projects) sit next to Android's UUIDv5 rows. They must become one workspace and one area.
        createVersion2Database {
            populateLegacyUser(it)
            populateDesktopImport(it)
        }
        val before = readOnly { dumpAll(it.asQuery()) }
        val taskIdsBefore = before.getValue("tasks").map { it[0] }.toSet()
        val legacyAreaTasks = before.getValue("tasks").count { it[AREA_COLUMN_IN_TASKS] == OLD_AREA }
        val desktopAreaTasks = before.getValue("tasks").count { it[AREA_COLUMN_IN_TASKS] == NEW_AREA }
        assertTrue(legacyAreaTasks > 0 && desktopAreaTasks > 0)

        val db = openThroughRoom()
        val q = db.asQuery()

        assertNoLegacyIds(q)
        assertNoForeignKeyViolations(q)
        // One workspace, and the desktop's own row won (name kept); one default area, still flagged as default.
        assertEquals(listOf(listOf(NEW_WS, "Personal Workspace")), q("SELECT id, name FROM workspaces"))
        assertEquals(
            listOf(listOf("area-studio"), listOf(NEW_AREA)).sortedBy { it[0] },
            q("SELECT id FROM areas").sortedBy { it[0] },
        )
        assertEquals(listOf(listOf("1")), q("SELECT is_default FROM areas WHERE id = '$NEW_AREA'"))
        // No task was lost or duplicated, and everything that pointed at either default now points at the one.
        assertEquals(taskIdsBefore, q("SELECT id FROM tasks").map { it[0] }.toSet())
        assertEquals(before.getValue("tasks").size, q("SELECT COUNT(*) FROM tasks")[0][0]!!.toInt())
        assertEquals(
            (legacyAreaTasks + desktopAreaTasks).toString(),
            q("SELECT COUNT(*) FROM tasks WHERE area_id = '$NEW_AREA'")[0][0],
        )
        assertEquals("0", q("SELECT COUNT(*) FROM tasks WHERE workspace_id <> '$NEW_WS'")[0][0])
        assertEquals(before.getValue("projects").size.toString(), q("SELECT COUNT(*) FROM projects")[0][0])
        // Field clocks are keyed by (entity, id, field): the desktop row's clock is kept, the legacy duplicate dropped.
        assertEquals(
            listOf(listOf(DESKTOP_AREA_NAME_CLOCK)),
            q("SELECT hlc FROM sync_field_clock WHERE entity = 'areas' AND entity_id = '$NEW_AREA' AND field = 'name'"),
        )
    }

    @Test
    fun a_database_without_any_legacy_rows_is_left_alone() {
        createVersion2Database { db ->
            db.insert(
                "INSERT INTO workspaces (id, name, created_at, updated_at) VALUES (?, ?, ?, ?)",
                NEW_WS,
                "Personal Workspace",
                SEED,
                SEED,
            )
            db.insert(
                "INSERT INTO areas (id, workspace_id, name, icon, color, sort_order, is_default, created_at, " +
                    "updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                NEW_AREA,
                NEW_WS,
                "Personal",
                null,
                null,
                0.0,
                1,
                SEED,
                SEED,
            )
            db.task("only-task", NEW_WS, NEW_AREA)
            seedGlobalDefaults(db)
        }
        val before = readOnly { dumpAll(it.asQuery()) }

        val db = openThroughRoom()
        val after = dumpAll(db.asQuery(), roomTables())

        for (table in roomTables()) {
            assertEquals("table $table", sorted(before.getValue(table)), sorted(after.getValue(table)))
        }
    }

    // --- fixtures ----------------------------------------------------------------------------------------------

    /** What a phone that has been used for a while looks like. All ids are the legacy UUIDv5 ones. */
    private fun populateLegacyUser(db: SQLiteDatabase) {
        seedGlobalDefaults(db)
        populateHierarchy(db)
        populateTaskChildren(db)
        populateHistory(db)
        populateSyncMetadata(db)
    }

    /** Workspace, areas, projects, sections and tasks (400 bulk tasks plus the named ones). */
    private fun populateHierarchy(db: SQLiteDatabase) {
        db.insert(
            "INSERT INTO workspaces (id, name, created_at, updated_at) VALUES (?, ?, ?, ?)",
            OLD_WS,
            "Personal",
            SEED,
            SEED,
        )
        // The owner renamed the default area and gave it an icon and colour: these edits must survive.
        db.area(OLD_AREA, OLD_WS, "Home", "home", "#ff8800", 0.0, 1)
        db.area("area-studio", OLD_WS, "Studio", "palette", "#00aa66", 1.0, 0)

        db.project("proj-default", OLD_WS, OLD_AREA, "Launch plan")
        db.project("proj-studio", OLD_WS, "area-studio", "Album")
        db.project("proj-loose", OLD_WS, null, "Loose project")
        db.insert(
            "INSERT INTO sections (id, project_id, name, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
            "sec-1",
            "proj-default",
            "Phase 1",
            STAMP,
            STAMP,
        )

        db.task("task-inbox", OLD_WS, null)
        db.task("task-default-area", OLD_WS, OLD_AREA)
        db.task("task-in-project", OLD_WS, OLD_AREA, project = "proj-default", section = "sec-1")
        db.task("task-subtask", OLD_WS, OLD_AREA, parent = "task-in-project")
        db.task("task-studio", OLD_WS, "area-studio", project = "proj-studio")
        db.task("task-trashed", OLD_WS, OLD_AREA, trashed = 1)
        db.task("task-done", OLD_WS, OLD_AREA, done = 1)
        repeat(BULK_TASKS) { i ->
            val area = when (i % 5) {
                0 -> null
                1, 2 -> OLD_AREA
                else -> "area-studio"
            }
            db.task("bulk-$i", OLD_WS, area)
        }
    }

    /** Rows that hang off a task: tags, reminders, attachments, comments, pomodoro, notifications. */
    private fun populateTaskChildren(db: SQLiteDatabase) {
        db.insert("INSERT INTO tags (id, name, created_at) VALUES (?, ?, ?)", "tag-a", "errands", STAMP)
        db.insert("INSERT INTO task_tags (task_id, tag_id) VALUES (?, ?)", "task-default-area", "tag-a")
        db.insert(
            "INSERT INTO reminders (id, task_id, remind_at, created_at) VALUES (?, ?, ?, ?)",
            "rem-1",
            "task-default-area",
            "2026-10-20T08:00:00.000Z",
            STAMP,
        )
        db.insert(
            "INSERT INTO attachments (id, task_id, filename, original_name, mime_type, size_bytes, created_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?)",
            "att-1",
            "task-default-area",
            "a.txt",
            "a.txt",
            "text/plain",
            10,
            STAMP,
        )
        db.insert(
            "INSERT INTO comments (id, task_id, author_name, body, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)",
            "com-1",
            "task-default-area",
            "Me",
            "note to self",
            STAMP,
            STAMP,
        )
        db.insert(
            "INSERT INTO pomodoro_sessions (id, task_id, type, duration_seconds, started_at, created_at) " +
                "VALUES (?, ?, ?, ?, ?, ?)",
            "pom-1",
            "task-default-area",
            "work",
            1500,
            STAMP,
            STAMP,
        )
        db.insert(
            "INSERT INTO notification_history (id, type, task_id, title, body, created_at) VALUES (?, ?, ?, ?, ?, ?)",
            "not-1",
            "reminder",
            "task-default-area",
            "Reminder",
            "Time",
            STAMP,
        )
    }

    /** History rows that quote ids inside JSON text. */
    private fun populateHistory(db: SQLiteDatabase) {
        db.insert(
            "INSERT INTO task_history (id, task_id, changed_fields, changed_at) VALUES (?, ?, ?, ?)",
            "his-1",
            "task-default-area",
            """{"area_id":{"old":null,"new":"$OLD_AREA"},"workspace_id":"$OLD_WS"}""",
            STAMP,
        )
        db.insert(
            "INSERT INTO version_history (id, entity_type, entity_id, version_number, snapshot_data, created_at) " +
                "VALUES (?, ?, ?, ?, ?, ?)",
            "ver-1",
            "areas",
            OLD_AREA,
            1,
            """{"id":"$OLD_AREA","workspace_id":"$OLD_WS","name":"Personal"}""",
            STAMP,
        )
    }

    /** Sync metadata that the app writes for every edit. Editing the default area (the rename) queued it. */
    private fun populateSyncMetadata(db: SQLiteDatabase) {
        db.queue("q-ws", "workspaces", OLD_WS, """{"name":{"value":"Personal","hlc":"h1"}}""")
        db.queue(
            "q-area",
            "areas",
            OLD_AREA,
            """{"name":{"value":"Home","hlc":"h2"},"workspace_id":{"value":"$OLD_WS","hlc":"h2"}}""",
        )
        db.queue("q-task", "tasks", "task-default-area", """{"area_id":{"value":"$OLD_AREA","hlc":"h3"}}""")
        db.queue("q-other", "tasks", "task-studio", """{"title":{"value":"Title task-studio","hlc":"h4"}}""")
        db.clock("workspaces", OLD_WS, "name", "h1")
        db.clock("areas", OLD_AREA, "name", "h2")
        db.clock("areas", OLD_AREA, "workspace_id", "h2")
        db.clock("tasks", "task-default-area", "area_id", "h3")
        db.insert(
            "INSERT INTO sync_conflict_log (id, entity, entity_id, field, losing_value, winning_value, " +
                "losing_device_id, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            "cl-1",
            "tasks",
            "task-default-area",
            "area_id",
            OLD_AREA,
            "area-studio",
            null,
            STAMP,
        )
        db.insert(
            "INSERT INTO sync_pending (id, entity, entity_id, payload, waiting_for_entity, waiting_for_entity_id, " +
                "received_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
            "sp-1",
            "tasks",
            "task-from-peer",
            """{"area_id":"$OLD_AREA"}""",
            "areas",
            OLD_AREA,
            STAMP,
        )
        db.insert(
            "INSERT INTO sync_tombstone (entity, entity_id, hlc, deleted_at) VALUES (?, ?, ?, ?)",
            "tasks",
            "task-gone",
            "h5",
            STAMP,
        )
    }

    /** Rows the desktop's JSON backup brings in when the owner imported one: its own default workspace and area. */
    private fun populateDesktopImport(db: SQLiteDatabase) {
        db.insert(
            "INSERT INTO workspaces (id, name, created_at, updated_at) VALUES (?, ?, ?, ?)",
            NEW_WS,
            "Personal Workspace",
            STAMP,
            STAMP,
        )
        db.area(NEW_AREA, NEW_WS, "Personal", "🏠", null, 0.0, 1)
        db.project("proj-desktop", NEW_WS, NEW_AREA, "Imported project")
        db.task("desktop-task-1", NEW_WS, NEW_AREA)
        db.task("desktop-task-2", NEW_WS, NEW_AREA, project = "proj-desktop")
        db.clock("areas", NEW_AREA, "name", DESKTOP_AREA_NAME_CLOCK)
    }

    /** What `DatabaseInitializer` seeds on every database: settings, modules, identity and the sync clock. */
    private fun seedGlobalDefaults(db: SQLiteDatabase) {
        db.insert(
            "INSERT INTO local_identity (id, display_name, avatar_emoji, created_at) VALUES (?, ?, ?, ?)",
            "identity-1",
            "My Android",
            "📱",
            STAMP,
        )
        DatabaseInitializer.DEFAULT_SETTINGS.forEach { (k, v) ->
            db.insert("INSERT INTO settings (key, value) VALUES (?, ?)", k, v)
        }
        DatabaseInitializer.DEFAULT_MODULES.forEach { (name, enabled) ->
            db.insert("INSERT INTO modules (module_name, is_enabled) VALUES (?, ?)", name, if (enabled) 1 else 0)
        }
        db.insert("INSERT INTO sync_local_state (id, last_hlc) VALUES (?, ?)", 1L, Hlc.SEED_RAW)
    }

    private fun SQLiteDatabase.area(
        id: String,
        workspace: String,
        name: String,
        icon: String?,
        color: String?,
        sort: Double,
        isDefault: Int,
    ) = insert(
        "INSERT INTO areas (id, workspace_id, name, icon, color, sort_order, is_default, created_at, updated_at) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
        id,
        workspace,
        name,
        icon,
        color,
        sort,
        isDefault,
        SEED,
        STAMP,
    )

    private fun SQLiteDatabase.project(id: String, workspace: String, area: String?, name: String) = insert(
        "INSERT INTO projects (id, workspace_id, area_id, name, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)",
        id,
        workspace,
        area,
        name,
        STAMP,
        STAMP,
    )

    @Suppress("LongParameterList")
    private fun SQLiteDatabase.task(
        id: String,
        workspace: String,
        area: String?,
        project: String? = null,
        section: String? = null,
        parent: String? = null,
        done: Int = 0,
        trashed: Int = 0,
    ) = insert(
        "INSERT INTO tasks (id, title, notes, workspace_id, area_id, project_id, section_id, parent_task_id, " +
            "is_completed, is_trashed, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        id,
        "Title $id",
        "Notes for $id",
        workspace,
        area,
        project,
        section,
        parent,
        done,
        trashed,
        STAMP,
        STAMP,
    )

    private fun SQLiteDatabase.queue(id: String, entity: String, entityId: String, payload: String) = insert(
        "INSERT INTO sync_queue (id, operation, entity, entity_id, payload, created_at) VALUES (?, ?, ?, ?, ?, ?)",
        id,
        "upsert",
        entity,
        entityId,
        payload,
        STAMP,
    )

    private fun SQLiteDatabase.clock(entity: String, entityId: String, field: String, hlc: String) = insert(
        "INSERT INTO sync_field_clock (entity, entity_id, field, hlc) VALUES (?, ?, ?, ?)",
        entity,
        entityId,
        field,
        hlc,
    )

    private fun SQLiteDatabase.insert(sql: String, vararg args: Any?) = execSQL(sql, arrayOf(*args))

    // --- building and opening the database ----------------------------------------------------------------------

    private fun schema(version: Int): JsonObject {
        val relative = "schemas/com.os11.app.data.db.OS11Database/$version.json"
        val file = File(relative).takeIf { it.exists() } ?: File("app/$relative")
        assertTrue("Schema $version.json must exist", file.exists())
        return Json.parseToJsonElement(file.readText()).jsonObject.getValue("database").jsonObject
    }

    private fun tableNames(): List<String> =
        schema(2).getValue("entities").jsonArray.map { it.jsonObject.getValue("tableName").jsonPrimitive.content }

    private fun dbPath(): String = context.getDatabasePath(DB_NAME).path

    /** Creates `os11.db` exactly as a version 2 install has it, then lets [populate] fill it. */
    private fun createVersion2Database(populate: (SQLiteDatabase) -> Unit) {
        val database = schema(2)
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        val raw = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            raw.setForeignKeyConstraintsEnabled(true)
            for (entity in database.getValue("entities").jsonArray) {
                val e = entity.jsonObject
                val table = e.getValue("tableName").jsonPrimitive.content
                raw.execSQL(e.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                for (index in e["indices"]?.jsonArray.orEmpty()) {
                    raw.execSQL(
                        index.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table),
                    )
                }
            }
            database.getValue("setupQueries").jsonArray.forEach { raw.execSQL(it.jsonPrimitive.content) }
            // The triggers that OS11DatabaseCallback.onCreate adds. They fire on every UPDATE of tasks, so they take
            // part in the migration. The host SQLite may lack FTS5; then the test runs without them.
            ftsAvailable = try {
                OS11DatabaseCallback.FTS_STATEMENTS.forEach { raw.execSQL(it) }
                true
            } catch (_: Exception) {
                false
            }
            // The three indexes a real database has but Room's schema does not declare (they crashed the first run on
            // the phone). If the host SQLite cannot make them partial, plain ones with the same names do the same job
            // for this test: Room only looks at names and columns.
            OS11DatabaseCallback.INDEX_STATEMENTS.forEach { statement ->
                runCatching { raw.execSQL(statement) }.onFailure { raw.execSQL(statement.substringBefore("WHERE")) }
            }
            println("DefaultIdMigrationTest: FTS5 triggers present in the fixture: $ftsAvailable")
            populate(raw)
            raw.version = 2
        } finally {
            raw.close()
        }
    }

    private fun <T> readOnly(block: (SQLiteDatabase) -> T): T {
        val raw = SQLiteDatabase.openDatabase(dbPath(), null, SQLiteDatabase.OPEN_READONLY)
        return try {
            block(raw)
        } finally {
            raw.close()
        }
    }

    /** Opens the database the way the app does (real migrations, real callback), minus the bundled driver. */
    private fun openThroughRoom(): SupportSQLiteDatabase {
        val built = Room.databaseBuilder(context, OS11Database::class.java, DB_NAME)
            .addCallback(OS11DatabaseCallback())
            .addMigrations(*ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        room = built
        return built.openHelper.writableDatabase
    }

    /** The plain framework database, no Room: lets a test run one migration by itself, inside its own transaction. */
    private fun openPlainSupportDatabase(): SupportSQLiteDatabase {
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(DB_NAME)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                },
            )
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(configuration).also { plainHelper = it }.writableDatabase
    }

    /** Index names Room's own schema (3.json) declares, over all tables. */
    private fun declaredIndexNames(version: Int): Set<String> = schema(version).getValue("entities").jsonArray
        .flatMap { it.jsonObject["indices"]?.jsonArray.orEmpty() }
        .map { it.jsonObject.getValue("name").jsonPrimitive.content }
        .toSet()

    /** Indexes made by an explicit CREATE INDEX (the kind Room compares), as the database itself reports them. */
    private fun explicitIndexNames(q: (String) -> Rows): Set<String> =
        q("SELECT name FROM sqlite_master WHERE type = 'index' AND sql IS NOT NULL").map { it[0]!! }.toSet()

    private fun hostSupportsPartialIndexes(): Boolean = runCatching {
        val scratch = SQLiteDatabase.create(null)
        try {
            scratch.execSQL("CREATE TABLE t (a INTEGER)")
            scratch.execSQL("CREATE INDEX i ON t (a) WHERE a IS NOT NULL")
            true
        } finally {
            scratch.close()
        }
    }.getOrDefault(false)

    // --- reading and asserting ----------------------------------------------------------------------------------

    private fun Cursor.toRows(): Rows = use {
        buildList {
            while (moveToNext()) add(List(columnCount) { i -> if (isNull(i)) null else getString(i) })
        }
    }

    private fun SupportSQLiteDatabase.rows(sql: String): Rows = query(sql).toRows()

    private fun SQLiteDatabase.rows(sql: String): Rows = rawQuery(sql, null).toRows()

    private fun SupportSQLiteDatabase.asQuery(): (String) -> Rows = { rows(it) }

    private fun SQLiteDatabase.asQuery(): (String) -> Rows = { rows(it) }

    /** Tables the app still has after the goals migration (the old single-number goal tables are gone). */
    private fun roomTables(): List<String> = tableNames() - LEGACY_GOAL_TABLES

    /** The columns of each table in version 2, so a later version's extra columns do not matter. */
    private fun versionTwoColumns(): Map<String, List<String>> = schema(2).getValue("entities").jsonArray.associate {
        val e = it.jsonObject
        e.getValue("tableName").jsonPrimitive.content to
            e.getValue("fields").jsonArray.map { f -> f.jsonObject.getValue("columnName").jsonPrimitive.content }
    }

    private fun dumpAll(q: (String) -> Rows, tables: List<String> = tableNames()): Map<String, Rows> {
        val columns = versionTwoColumns()
        return tables.associateWith { q("SELECT ${columns.getValue(it).joinToString(", ")} FROM $it") }
    }

    private fun sorted(rows: Rows): Rows = rows.sortedBy { it.joinToString("\u0001") { cell -> cell ?: "\u0000" } }

    private fun mapLegacy(value: String?): String? = value
        ?.replace(OLD_WS, NEW_WS)
        ?.replace(OLD_AREA, NEW_AREA)

    private fun legacyOccurrences(dump: Map<String, Rows>): List<String> = dump.flatMap { (table, rows) ->
        rows.filter { row -> row.any { it?.contains(OLD_WS) == true || it?.contains(OLD_AREA) == true } }
            .map { table }
    }

    /** Looks at every column of every table, so a table the migration forgot cannot hide. */
    private fun assertNoLegacyIds(q: (String) -> Rows) {
        val leftovers = mutableListOf<String>()
        val live = q(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
                "AND name NOT IN ('android_metadata', 'room_master_table') AND sql NOT LIKE 'CREATE VIRTUAL%'",
        ).map { it[0]!! }
        for (table in live) {
            val columns = q("PRAGMA table_info($table)").map { it[1]!! }
            for (column in columns) {
                val hits = q(
                    "SELECT COUNT(*) FROM $table WHERE CAST($column AS TEXT) LIKE '%$OLD_WS%' " +
                        "OR CAST($column AS TEXT) LIKE '%$OLD_AREA%'",
                )[0][0]!!.toInt()
                if (hits > 0) leftovers += "$table.$column ($hits rows)"
            }
        }
        assertTrue("Legacy default ids are still stored in: $leftovers", leftovers.isEmpty())
    }

    private fun assertNoForeignKeyViolations(q: (String) -> Rows) {
        assertEquals("foreign_key_check must report nothing", emptyList<List<String?>>(), q("PRAGMA foreign_key_check"))
    }

    private fun assertDefaultRowsKeepUserEdits(q: (String) -> Rows) {
        assertEquals(
            listOf(listOf(NEW_WS, "Personal", SEED, SEED)),
            q("SELECT id, name, created_at, updated_at FROM workspaces"),
        )
        assertEquals(
            listOf(listOf(NEW_AREA, NEW_WS, "Home", "home", "#ff8800", "0.0", "1", SEED, STAMP)),
            q(
                "SELECT id, workspace_id, name, icon, color, sort_order, is_default, created_at, updated_at " +
                    "FROM areas WHERE id = '$NEW_AREA'",
            ),
        )
        // The queued outbox entries now name the new ids, so a future sync sends the desktop's id, not a duplicate.
        assertEquals(
            listOf(listOf("workspaces", NEW_WS), listOf("areas", NEW_AREA)).sortedBy { it[0] },
            q("SELECT entity, entity_id FROM sync_queue WHERE id IN ('q-ws', 'q-area')").sortedBy { it[0] },
        )
        assertTrue(
            q("SELECT payload FROM sync_queue WHERE id = 'q-area'")[0][0]!!.contains(""""value":"$NEW_WS""""),
        )
    }

    private fun assertSearchStillWorks(db: SupportSQLiteDatabase) {
        if (!ftsAvailable) return
        // 'integrity-check' throws if the external-content index no longer matches the tasks table, which is what
        // updating every task row could break if the triggers misbehaved.
        db.execSQL("INSERT INTO tasks_fts(tasks_fts) VALUES('integrity-check')")
        assertEquals(
            db.rows("SELECT COUNT(*) FROM tasks"),
            db.rows("SELECT COUNT(*) FROM tasks_fts WHERE tasks_fts MATCH 'Title'"),
        )
        assertFalse(db.rows("SELECT id FROM tasks_fts WHERE tasks_fts MATCH 'Notes'").isEmpty())
    }

    private companion object {
        const val DB_NAME = "migration-default-ids.db"
        const val OLD_WS = LEGACY_DEFAULT_WORKSPACE_ID
        const val OLD_AREA = LEGACY_DEFAULT_AREA_ID
        const val NEW_WS = "ws_default"
        const val NEW_AREA = "area_default"
        const val SEED = "1970-01-01T00:00:00.000Z"
        const val STAMP = "2026-10-01T09:00:00.000Z"
        const val DESKTOP_AREA_NAME_CLOCK = "hlc-from-the-desktop"
        const val BULK_TASKS = 400
        const val CURRENT_SCHEMA = 4
        val LEGACY_GOAL_TABLES = setOf("goals", "goal_links")

        // Column positions in `SELECT * FROM tasks`, from the schema: id, title, notes, workspace_id, area_id
        const val AREA_COLUMN_IN_TASKS = 4
    }
}
