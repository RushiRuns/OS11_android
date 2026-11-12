package com.os11.app.data.db

import androidx.room.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.execSQL

/**
 * Database callback that configures SQLite pragmas (foreign keys, NORMAL synchronous), seeds default rows,
 * and creates hand-written SQL objects that Room cannot express natively (FTS5 table, FTS triggers,
 * partial indexes).
 *
 * The database is built with BundledSQLiteDriver. When a driver is set, Room only calls the
 * SQLiteConnection overloads below. The SupportSQLiteDatabase overloads are kept for builders that run
 * without a driver (for example the default in-memory test builder). Everything here is idempotent, so it
 * does no harm if both paths end up running.
 */
internal class OS11DatabaseCallback(private val repairSearchIndex: Boolean = false) : RoomDatabase.Callback() {

    // Driver path (BundledSQLiteDriver). No super call on purpose: the default implementation forwards to
    // the SupportSQLiteDatabase overloads, which would run everything a second time.

    override fun onOpen(connection: SQLiteConnection) {
        connection.execSQL("PRAGMA foreign_keys = ON;")
        try {
            connection.execSQL("PRAGMA synchronous = NORMAL;")
        } catch (_: Exception) {
            // Ignored if unsupported
        }
        createPartialIndexes { connection.execSQL(it) }
        if (repairSearchIndex) {
            ensureSearchIndex(tableExists = { connection.hasTable(SEARCH_TABLE) }, exec = { connection.execSQL(it) })
        }
        DatabaseInitializer.seedDefaults(connection)
    }

    override fun onCreate(connection: SQLiteConnection) {
        createFtsAndTriggers { connection.execSQL(it) }
        DatabaseInitializer.seedDefaults(connection)
    }

    // Legacy SupportSQLite path

    override fun onOpen(db: SupportSQLiteDatabase) {
        super.onOpen(db)
        db.setForeignKeyConstraintsEnabled(true)
        try {
            db.execSQL("PRAGMA synchronous = NORMAL;")
        } catch (_: Exception) {
            // Ignored if unsupported
        }
        createPartialIndexes { db.execSQL(it) }
        DatabaseInitializer.seedDefaults(db)
    }

    override fun onCreate(db: SupportSQLiteDatabase) {
        super.onCreate(db)
        createFtsAndTriggers { db.execSQL(it) }
        DatabaseInitializer.seedDefaults(db)
    }

    private fun createFtsAndTriggers(exec: (String) -> Unit) {
        try {
            FTS_STATEMENTS.forEach(exec)
        } catch (_: Exception) {
            // FTS5 is provided on real devices by BundledSQLiteDriver; host JVM shadow SQLite may omit it.
        }
    }

    /**
     * Makes sure the search index exists on every open, not only on creation: a database created before `tasks_fts`
     * and its triggers existed would otherwise have no search at all. When the table was missing it is filled from the
     * tasks that are already there. The statements are `IF NOT EXISTS`, so on a normal open this changes nothing.
     * Only the real database turns this on (`repairSearchIndex`, see `OS11Database.buildDatabase`). The in-memory
     * databases of the host-JVM tests leave it off: their SQLite accepts `CREATE VIRTUAL TABLE ... fts5` but cannot use
     * the table afterwards ("no such module: fts5"), so creating it there broke every insert into `tasks`.
     */
    private fun ensureSearchIndex(tableExists: () -> Boolean, exec: (String) -> Unit) {
        try {
            searchIndexStatements(tableExists()).forEach(exec)
        } catch (_: Exception) {
            // See createFtsAndTriggers.
        }
    }

    private fun SQLiteConnection.hasTable(name: String): Boolean =
        prepare("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = '$name'").use { it.step() }

    /**
     * Runs on EVERY open, not just on creation, and that is deliberate. Room compares the real indexes of a table with
     * the ones its entity declares right after a migration, and any extra index (these three, which Room cannot declare
     * because they are partial) makes that check throw "Migration didn't properly handle" and the app crash at launch.
     * So every migration drops them first (see `migration()` in Migrations.kt) and this puts them back once Room's
     * check is over. `IF NOT EXISTS` makes it a no-op on a normal open, and it also repairs a database that was
     * created before these indexes existed.
     */
    private fun createPartialIndexes(exec: (String) -> Unit) {
        INDEX_STATEMENTS.forEach { statement ->
            try {
                exec(statement)
            } catch (_: Exception) {
                // Partial index clauses gracefully fallback if host SQLite lacks support.
            }
        }
    }

    // internal (not private) so the migration test can rebuild the same FTS triggers a real database has.
    internal companion object {
        const val SEARCH_TABLE = "tasks_fts"

        /** Fills a search table that was just created from the tasks that already exist (external-content FTS5). */
        const val FTS_REBUILD = "INSERT INTO tasks_fts(tasks_fts) VALUES('rebuild');"

        /** What a database needs so search works; the rebuild only when the table was not there before. */
        fun searchIndexStatements(tableExists: Boolean): List<String> =
            if (tableExists) FTS_STATEMENTS else FTS_STATEMENTS + FTS_REBUILD

        val FTS_STATEMENTS = listOf(
            """
            CREATE VIRTUAL TABLE IF NOT EXISTS tasks_fts USING fts5(
              id UNINDEXED,
              title,
              notes,
              content=tasks,
              content_rowid=rowid
            );
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS tasks_ai AFTER INSERT ON tasks BEGIN
              INSERT INTO tasks_fts(rowid, id, title, notes) VALUES (new.rowid, new.id, new.title, new.notes);
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS tasks_ad AFTER DELETE ON tasks BEGIN
              INSERT INTO tasks_fts(tasks_fts, rowid, id, title, notes)
              VALUES('delete', old.rowid, old.id, old.title, old.notes);
            END;
            """.trimIndent(),
            """
            CREATE TRIGGER IF NOT EXISTS tasks_au AFTER UPDATE ON tasks BEGIN
              INSERT INTO tasks_fts(tasks_fts, rowid, id, title, notes)
              VALUES('delete', old.rowid, old.id, old.title, old.notes);
              INSERT INTO tasks_fts(rowid, id, title, notes) VALUES (new.rowid, new.id, new.title, new.notes);
            END;
            """.trimIndent(),
        )

        /** Name of each partial index and the statement that creates it. Room's @Index cannot express WHERE. */
        private val PARTIAL_INDEXES = listOf(
            "idx_tasks_bucket" to """
            CREATE INDEX IF NOT EXISTS idx_tasks_bucket ON tasks(bucket, sort_order)
            WHERE bucket IS NOT NULL AND is_trashed = 0 AND is_completed = 0;
            """.trimIndent(),
            "idx_tasks_waiting" to """
            CREATE INDEX IF NOT EXISTS idx_tasks_waiting ON tasks(follow_up_date, waiting_since)
            WHERE waiting_since IS NOT NULL AND is_trashed = 0 AND is_completed = 0;
            """.trimIndent(),
            "idx_tasks_inbox" to """
            CREATE INDEX IF NOT EXISTS idx_tasks_inbox ON tasks(sort_order)
            WHERE area_id IS NULL AND project_id IS NULL AND parent_task_id IS NULL
              AND due_date IS NULL AND is_trashed = 0 AND is_completed = 0;
            """.trimIndent(),
        )

        val INDEX_STATEMENTS: List<String> = PARTIAL_INDEXES.map { it.second }

        /** Indexes that exist in a real database but not in Room's schema. Every migration must drop them first. */
        val PARTIAL_INDEX_NAMES: List<String> = PARTIAL_INDEXES.map { it.first }
    }
}
