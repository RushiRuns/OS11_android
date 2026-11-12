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
import com.os11.app.data.db.migrations.MIGRATION_5_6
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

private typealias CursorRows = List<List<String?>>

/**
 * Migration 5 -> 6: `sync_peer_state.last_received_seq`, the cursor a sync session sends in `hello`. Built from the
 * exported `5.json` (a real version 5 install, partial indexes included) and compared with `6.json`.
 */
@RunWith(RobolectricTestRunner::class)
class PeerCursorMigrationTest {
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

    private fun addPeer(db: SQLiteDatabase) {
        db.execSQL(
            "INSERT INTO devices (id, device_name, device_type, is_trusted, created_at) VALUES ('d1', 'Desktop', 'desktop', 1, '2026-11-01T09:00:00.000Z')",
        )
        db.execSQL(
            "INSERT INTO sync_peer_state (peer_device_id, last_sent_seq, last_received_hlc, last_synced_at) VALUES ('d1', 7, 'h', 's')",
        )
    }

    @Test
    fun an_existing_peer_keeps_its_state_and_starts_with_no_received_changes() {
        createVersion5(::addPeer)
        val db = migrate()

        assertEquals(
            listOf(listOf("d1", "7", "h", "s", "0")),
            db.table(
                "SELECT peer_device_id, last_sent_seq, last_received_hlc, last_synced_at, last_received_seq FROM sync_peer_state",
            ),
        )
    }

    @Test
    fun running_the_migration_twice_changes_nothing() {
        createVersion5(::addPeer)
        val db = migrate()
        db.execSQL("UPDATE sync_peer_state SET last_received_seq = 12")

        MIGRATION_5_6.migrate(db)

        assertEquals("12", db.one("SELECT last_received_seq FROM sync_peer_state"))
    }

    @Test
    fun the_migrated_structure_is_exactly_what_room_expects_for_version_6() {
        createVersion5 { }
        val db = migrate()
        val schema = schema(6)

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
        val declared = schema.getValue("entities").jsonArray.flatMap { it.jsonObject["indices"]?.jsonArray.orEmpty() }
            .map { it.jsonObject.getValue("name").jsonPrimitive.content }.toSet()
        val actualIndexes = db.table("SELECT name FROM sqlite_master WHERE type = 'index' AND sql IS NOT NULL").map {
            it[0]!!
        }.toSet()
        assertEquals(declared, actualIndexes)
    }

    @Test
    fun opening_through_room_upgrades_a_version_5_database_to_version_6() {
        createVersion5(::addPeer)
        val built = Room.databaseBuilder(context, OS11Database::class.java, DB)
            .addCallback(OS11DatabaseCallback())
            .allowMainThreadQueries()
            .also { b -> ALL_MIGRATIONS.forEach { b.addMigrations(it) } }
            .build()
        room = built
        val db = built.openHelper.writableDatabase

        assertEquals("6", db.one("PRAGMA user_version"))
        val peer = kotlinx.coroutines.runBlocking { built.syncPeerStateDao().getPeerState("d1") }
        assertEquals(7L, peer?.lastSentSeq)
        assertEquals(0L, peer?.lastReceivedSeq)
    }

    private fun createVersion5(populate: (SQLiteDatabase) -> Unit) {
        val schema = schema(5)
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
            raw.version = 5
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
                object : SupportSQLiteOpenHelper.Callback(5) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                },
            )
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(configuration).also { helper = it }.writableDatabase
    }

    private fun migrate(): SupportSQLiteDatabase = openPlain().also { MIGRATION_5_6.migrate(it) }

    private fun Cursor.toRows(): CursorRows = use {
        buildList {
            while (moveToNext()) add(List(columnCount) { i -> if (isNull(i)) null else getString(i) })
        }
    }

    private fun SupportSQLiteDatabase.table(sql: String): CursorRows = query(sql).toRows()

    private fun SupportSQLiteDatabase.one(sql: String): String? = table(sql).single().single()

    private companion object {
        const val DB = "peer-cursor-migration.db"
    }
}
