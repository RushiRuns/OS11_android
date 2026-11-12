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
import com.os11.app.data.db.migrations.MIGRATION_4_5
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

private typealias SnapshotRows = List<List<String?>>

/**
 * Migration 4 -> 5 (ADR-A18): a tombstone can carry the deleted row's data in a new nullable `snapshot` column. The
 * database is built from the exported schema `4.json` (a real version 4 install, partial indexes included), and the
 * result is compared with `5.json`, so a migrated database has exactly the structure of a new one.
 */
@RunWith(RobolectricTestRunner::class)
class TombstoneSnapshotMigrationTest {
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

    @Test
    fun an_existing_tombstone_is_kept_and_gets_an_empty_snapshot() {
        createVersion4 { db ->
            db.execSQL(
                "INSERT INTO sync_tombstone (entity, entity_id, hlc, deleted_at) VALUES ('tasks', 't1', '0000000000010-0000-aaaa0001', '2026-11-01T09:00:00.000Z')",
            )
            db.execSQL(
                "INSERT INTO sync_tombstone (entity, entity_id, hlc, deleted_at) VALUES ('areas', 'a1', '0000000000020-0000-aaaa0001', '2026-11-02T09:00:00.000Z')",
            )
        }
        val db = migrate()

        assertEquals(
            listOf(
                listOf("areas", "a1", "0000000000020-0000-aaaa0001", "2026-11-02T09:00:00.000Z", null),
                listOf("tasks", "t1", "0000000000010-0000-aaaa0001", "2026-11-01T09:00:00.000Z", null),
            ),
            db.table("SELECT entity, entity_id, hlc, deleted_at, snapshot FROM sync_tombstone ORDER BY entity"),
        )
    }

    @Test
    fun a_snapshot_can_be_written_and_read_after_the_migration() {
        createVersion4 { }
        val db = migrate()

        db.execSQL(
            "INSERT INTO sync_tombstone (entity, entity_id, hlc, deleted_at, snapshot) VALUES ('tasks', 't2', 'h', 'd', '{\"title\":\"Kept\"}')",
        )

        assertEquals("{\"title\":\"Kept\"}", db.one("SELECT snapshot FROM sync_tombstone WHERE entity_id = 't2'"))
    }

    @Test
    fun running_the_migration_twice_changes_nothing() {
        // Room retries an interrupted migration on the next launch.
        createVersion4 { db ->
            db.execSQL(
                "INSERT INTO sync_tombstone (entity, entity_id, hlc, deleted_at) VALUES ('tasks', 't1', 'h', 'd')",
            )
        }
        val db = migrate()
        db.execSQL("UPDATE sync_tombstone SET snapshot = '{}' WHERE entity_id = 't1'")

        MIGRATION_4_5.migrate(db)

        assertEquals("{}", db.one("SELECT snapshot FROM sync_tombstone WHERE entity_id = 't1'"))
    }

    @Test
    fun the_migrated_structure_is_exactly_what_room_expects_for_version_5() {
        createVersion4 { }
        val db = migrate()
        val schema = schema(5)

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
        }

        // Indexes Room declares; the three partial ones a real database has are dropped by every migration.
        val declared = schema.getValue("entities").jsonArray.flatMap { it.jsonObject["indices"]?.jsonArray.orEmpty() }
            .map { it.jsonObject.getValue("name").jsonPrimitive.content }.toSet()
        val actualIndexes = db.table("SELECT name FROM sqlite_master WHERE type = 'index' AND sql IS NOT NULL")
            .map { it[0]!! }.toSet()
        assertEquals(declared, actualIndexes)
    }

    @Test
    fun opening_through_room_upgrades_a_version_4_database_to_the_current_version() {
        createVersion4 { db ->
            db.execSQL(
                "INSERT INTO sync_tombstone (entity, entity_id, hlc, deleted_at) VALUES ('tasks', 't1', 'h', 'd')",
            )
        }
        val built = Room.databaseBuilder(context, OS11Database::class.java, DB)
            .addCallback(OS11DatabaseCallback())
            .allowMainThreadQueries()
            .also { b -> ALL_MIGRATIONS.forEach { b.addMigrations(it) } }
            .build()
        room = built
        val db = built.openHelper.writableDatabase

        assertEquals("6", db.one("PRAGMA user_version"))
        val tombstone = kotlinx.coroutines.runBlocking { built.syncTombstoneDao().getTombstone("tasks", "t1") }
        assertEquals("h", tombstone?.hlc)
        assertNull(tombstone?.snapshot)
    }

    // --- fixture ---

    /** A real version 4 database: the tables, indexes and setup queries of `4.json`, plus the partial indexes. */
    private fun createVersion4(populate: (SQLiteDatabase) -> Unit) {
        val schema = schema(4)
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
            raw.version = 4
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
                object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                },
            )
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(configuration).also { helper = it }.writableDatabase
    }

    private fun migrate(): SupportSQLiteDatabase = openPlain().also { MIGRATION_4_5.migrate(it) }

    private fun Cursor.toRows(): SnapshotRows = use {
        buildList {
            while (moveToNext()) add(List(columnCount) { i -> if (isNull(i)) null else getString(i) })
        }
    }

    private fun SupportSQLiteDatabase.table(sql: String): SnapshotRows = query(sql).toRows()

    private fun SupportSQLiteDatabase.one(sql: String): String? = table(sql).single().single()

    private companion object {
        const val DB = "tombstone-snapshot-migration.db"
    }
}
