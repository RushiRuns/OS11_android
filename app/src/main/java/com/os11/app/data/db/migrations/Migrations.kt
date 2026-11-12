package com.os11.app.data.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.execSQL
import com.os11.app.data.db.OS11DatabaseCallback

/**
 * Migration 1 -> 2: adds the `version_history` table and its two indexes (the only difference between `1.json` and
 * `2.json`). The statements are `IF NOT EXISTS`, so a run that was interrupted can simply run again.
 *
 * This used to add `sync_queue.retry_count` (already in version 1, so SQLite would have refused) and
 * `last_attempt_at` (in neither schema), and never created `version_history`: a real version 1 database could not
 * have upgraded. Fixed 2026-11-12; no known install is at version 1 (the real phone and the perf copy are at 4).
 * Workspace and area seeding was never part of a migration: `OS11DatabaseCallback` does it.
 *
 * Built with [migration] like every later migration, so it overrides both `migrate` overloads (a real driver calls the
 * `SQLiteConnection` one) and drops the partial indexes first.
 */
val MIGRATION_1_2: Migration = migration(1, 2) {
    listOf(
        "CREATE TABLE IF NOT EXISTS `version_history` (`id` TEXT NOT NULL, `entity_type` TEXT NOT NULL, " +
            "`entity_id` TEXT NOT NULL, `version_number` INTEGER NOT NULL, `snapshot_data` TEXT NOT NULL, " +
            "`created_at` TEXT NOT NULL, PRIMARY KEY(`id`))",
        "CREATE INDEX IF NOT EXISTS `idx_version_history_entity` ON `version_history` (`entity_type`, `entity_id`)",
        "CREATE INDEX IF NOT EXISTS `idx_version_history_created` ON `version_history` (`created_at`)",
    ).asSteps()
}

/** The default workspace id that versions 1 and 2 generated with UUIDv5 ("workspace:default"). Frozen history. */
internal const val LEGACY_DEFAULT_WORKSPACE_ID = "2fb16872-6420-5fc8-9a29-c7a7da75c9ab"

/** The default area id that versions 1 and 2 generated with UUIDv5 ("area:default"). Frozen history. */
internal const val LEGACY_DEFAULT_AREA_ID = "3cf0da7c-040d-5270-89f0-a4f7bf051524"

private const val NEW_DEFAULT_WORKSPACE_ID = "ws_default"
private const val NEW_DEFAULT_AREA_ID = "area_default"

/**
 * The statements of migration 2 -> 3 (ADR-A15 decision 1): the default workspace and default area change from the
 * legacy UUIDv5 ids to the desktop's `ws_default` / `area_default`.
 *
 * Why not simply `UPDATE workspaces SET id = ...`: the foreign keys have no ON UPDATE action, and the ON DELETE
 * actions are CASCADE (tasks, projects and areas of a workspace) and SET NULL (the area of a task or project). So the
 * order matters, and every statement is written so that no row can be lost even if foreign key enforcement is on:
 *
 *  1. Copy the workspace row under the new id (`INSERT OR IGNORE`: if a desktop JSON import already created
 *     `ws_default`, that row wins and the legacy one is merged into it).
 *  2. Point every child at the new workspace, then copy the area the same way and point its children at it.
 *  3. Rewrite the places that store an id as plain text: the sync outbox, field clocks, tombstones, pending and
 *     conflict rows, version and task history. Without this, the first sync would send the legacy id to the desktop
 *     and create a second default workspace there.
 *  4. Only now delete the legacy rows, and only if nothing references them any more (the `NOT EXISTS` guards). A
 *     reference this migration did not know about therefore leaves the legacy row in place, instead of cascading
 *     into data loss.
 *
 * Every statement can run twice with the same result, so a migration that was interrupted can simply run again.
 * Ids are fixed constants, never user input, so they are written into the SQL text.
 */
internal fun defaultIdMigrationStatements(): List<String> {
    val oldWs = "'$LEGACY_DEFAULT_WORKSPACE_ID'"
    val newWs = "'$NEW_DEFAULT_WORKSPACE_ID'"
    val oldArea = "'$LEGACY_DEFAULT_AREA_ID'"
    val newArea = "'$NEW_DEFAULT_AREA_ID'"

    // Replaces both legacy ids inside a text column (plain ids and JSON payloads alike).
    fun swapIds(column: String) = "REPLACE(REPLACE($column, $oldWs, $newWs), $oldArea, $newArea)"

    fun rewriteText(table: String, column: String) = "UPDATE $table SET $column = ${swapIds(column)} " +
        "WHERE $column LIKE '%$LEGACY_DEFAULT_WORKSPACE_ID%' OR $column LIKE '%$LEGACY_DEFAULT_AREA_ID%'"

    // For tables whose primary key contains the id: a clash with a row of the new id (possible after a desktop
    // import) keeps the existing new-id row and drops the legacy duplicate.
    fun rekeyEntity(table: String, entity: String, oldId: String, newId: String) = listOf(
        "UPDATE OR IGNORE $table SET entity_id = $newId WHERE entity = '$entity' AND entity_id = $oldId",
        "DELETE FROM $table WHERE entity = '$entity' AND entity_id = $oldId",
    )

    return buildList {
        // 1. Workspace
        add(
            "INSERT OR IGNORE INTO workspaces (id, name, created_at, updated_at) " +
                "SELECT $newWs, name, created_at, updated_at FROM workspaces WHERE id = $oldWs",
        )
        add("UPDATE areas SET workspace_id = $newWs WHERE workspace_id = $oldWs")
        add("UPDATE projects SET workspace_id = $newWs WHERE workspace_id = $oldWs")
        add("UPDATE tasks SET workspace_id = $newWs WHERE workspace_id = $oldWs")

        // 2. Area (workspace_id was just repointed, so the copy lands in the new workspace)
        add(
            "INSERT OR IGNORE INTO areas " +
                "(id, workspace_id, name, icon, color, sort_order, is_default, created_at, updated_at) " +
                "SELECT $newArea, workspace_id, name, icon, color, sort_order, is_default, created_at, updated_at " +
                "FROM areas WHERE id = $oldArea",
        )
        // After a merge the surviving row must still be the default area if the legacy one was.
        add(
            "UPDATE areas SET is_default = 1 WHERE id = $newArea " +
                "AND EXISTS (SELECT 1 FROM areas WHERE id = $oldArea AND is_default = 1)",
        )
        add("UPDATE projects SET area_id = $newArea WHERE area_id = $oldArea")
        add("UPDATE tasks SET area_id = $newArea WHERE area_id = $oldArea")

        // 3. Ids stored as text
        add("UPDATE sync_queue SET entity_id = $newWs WHERE entity = 'workspaces' AND entity_id = $oldWs")
        add("UPDATE sync_queue SET entity_id = $newArea WHERE entity = 'areas' AND entity_id = $oldArea")
        add(rewriteText("sync_queue", "payload"))
        addAll(rekeyEntity("sync_field_clock", "workspaces", oldWs, newWs))
        addAll(rekeyEntity("sync_field_clock", "areas", oldArea, newArea))
        addAll(rekeyEntity("sync_tombstone", "workspaces", oldWs, newWs))
        addAll(rekeyEntity("sync_tombstone", "areas", oldArea, newArea))
        add(rewriteText("sync_pending", "entity_id"))
        add(rewriteText("sync_pending", "waiting_for_entity_id"))
        add(rewriteText("sync_pending", "payload"))
        add(rewriteText("sync_conflict_log", "entity_id"))
        add(rewriteText("sync_conflict_log", "losing_value"))
        add(rewriteText("sync_conflict_log", "winning_value"))
        add(rewriteText("version_history", "entity_id"))
        add(rewriteText("version_history", "snapshot_data"))
        add(rewriteText("task_history", "changed_fields"))

        // 4. Delete the legacy rows, only when nothing points at them any more
        add(
            "DELETE FROM areas WHERE id = $oldArea " +
                "AND NOT EXISTS (SELECT 1 FROM projects WHERE area_id = $oldArea) " +
                "AND NOT EXISTS (SELECT 1 FROM tasks WHERE area_id = $oldArea)",
        )
        add(
            "DELETE FROM workspaces WHERE id = $oldWs " +
                "AND NOT EXISTS (SELECT 1 FROM areas WHERE workspace_id = $oldWs) " +
                "AND NOT EXISTS (SELECT 1 FROM projects WHERE workspace_id = $oldWs) " +
                "AND NOT EXISTS (SELECT 1 FROM tasks WHERE workspace_id = $oldWs)",
        )
    }
}

/**
 * Drops the indexes that exist in a real database but that Room does not know about (the partial indexes
 * `OS11DatabaseCallback` creates). Found on the phone on 2026-11-11: right after a migration Room compares each
 * table's indexes with its entity, any extra index makes it throw "Migration didn't properly handle: tasks" and the app
 * crashes at launch. This is why every migration built with [migration] starts with these drops;
 * `OS11DatabaseCallback.onOpen` recreates them once Room's check is over. `IF EXISTS` because a database may never have
 * had them.
 */
internal fun dropUnmanagedIndexStatements(): List<String> =
    OS11DatabaseCallback.PARTIAL_INDEX_NAMES.map { "DROP INDEX IF EXISTS $it" }

/**
 * Builds a migration whose statements always start with [dropUnmanagedIndexStatements]. Use this for every new
 * migration instead of subclassing [Migration] directly, or the first launch after the update crashes on any phone
 * that has the partial indexes. It overrides both `migrate` overloads: the driver path (production) calls the
 * `SQLiteConnection` one, builders without a driver call the `SupportSQLiteDatabase` one.
 */
internal fun migration(startVersion: Int, endVersion: Int, steps: () -> List<MigrationStep>): Migration =
    object : Migration(startVersion, endVersion) {
        override fun migrate(connection: SQLiteConnection) {
            val all = dropUnmanagedIndexStatements().asSteps() + steps()
            all.forEach { step ->
                when (step) {
                    is MigrationStep.Sql -> connection.execSQL(step.sql)
                    is MigrationStep.AddColumn -> if (step.column !in connection.columnsOf(step.table)) {
                        connection.execSQL("ALTER TABLE ${step.table} ADD COLUMN ${step.column} ${step.definition}")
                    }
                }
            }
        }

        override fun migrate(db: SupportSQLiteDatabase) {
            val all = dropUnmanagedIndexStatements().asSteps() + steps()
            all.forEach { step ->
                when (step) {
                    is MigrationStep.Sql -> db.execSQL(step.sql)
                    is MigrationStep.AddColumn -> if (step.column !in db.columnsOf(step.table)) {
                        db.execSQL("ALTER TABLE ${step.table} ADD COLUMN ${step.column} ${step.definition}")
                    }
                }
            }
        }
    }

private fun SQLiteConnection.columnsOf(table: String): Set<String> = prepare("PRAGMA table_info($table)").use { st ->
    buildSet { while (st.step()) add(st.getText(1)) }
}

private fun SupportSQLiteDatabase.columnsOf(table: String): Set<String> = query("PRAGMA table_info($table)").use { c ->
    buildSet { while (c.moveToNext()) add(c.getString(1)) }
}

/**
 * Migration 2 -> 3: the default workspace and default area get the desktop's fixed ids (ADR-A15 decision 1), so a
 * synced row for either one means the same row on both devices. See [defaultIdMigrationStatements].
 */
val MIGRATION_2_3: Migration = migration(2, 3) { defaultIdMigrationStatements().asSteps() }

/**
 * Migration 3 -> 4: goals become the desktop's objectives and key results (ADR-A17). See [goalsMigrationSteps].
 */
val MIGRATION_3_4: Migration = migration(3, 4) { goalsMigrationSteps() }

/**
 * Migration 4 -> 5: a tombstone can carry the deleted row's data (ADR-A18). One nullable column; existing tombstones
 * keep a null snapshot, because the rows they stand for are already gone. `AddColumn` skips a column that is already
 * there, so an interrupted run can simply run again.
 */
val MIGRATION_4_5: Migration = migration(4, 5) {
    listOf(MigrationStep.AddColumn("sync_tombstone", "snapshot", "TEXT"))
}

/**
 * Migration 5 -> 6: `sync_peer_state.last_received_seq`, the cursor of what was applied from a peer's outbox (sync
 * session `hello`). Existing rows start at 0: nothing was ever received, because no session has run.
 */
val MIGRATION_5_6: Migration = migration(5, 6) {
    listOf(MigrationStep.AddColumn("sync_peer_state", "last_received_seq", "INTEGER NOT NULL DEFAULT 0"))
}

/** Every migration, in one place so the two database builders (and tests) cannot drift apart. */
val ALL_MIGRATIONS: Array<Migration> =
    arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
