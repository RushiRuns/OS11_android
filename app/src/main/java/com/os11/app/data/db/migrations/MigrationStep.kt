package com.os11.app.data.db.migrations

/** One step of a migration: plain SQL, or adding a column only if it is not already there. */
internal sealed interface MigrationStep {
    data class Sql(val sql: String) : MigrationStep

    /** SQLite has no `ADD COLUMN IF NOT EXISTS`, so a retried migration would fail on the second run without this. */
    data class AddColumn(val table: String, val column: String, val definition: String) : MigrationStep
}

internal fun List<String>.asSteps(): List<MigrationStep> = map { MigrationStep.Sql(it) }
