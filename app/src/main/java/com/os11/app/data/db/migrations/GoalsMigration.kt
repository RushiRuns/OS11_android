package com.os11.app.data.db.migrations

import com.os11.app.data.db.migrations.MigrationStep.AddColumn
import com.os11.app.data.db.migrations.MigrationStep.Sql

/**
 * Migration 3 -> 4 (ADR-A17): goals move from the old single-number model (`goals`, `goal_links`) to the desktop's
 * objectives, key results, check-ins and habit ticks, and tasks and projects get a `key_result_id`.
 *
 * Nothing the owner entered is thrown away (the desktop's own migration dropped goals as "test data"; Android's owner
 * may really use them):
 *  - every old goal becomes an objective (id kept) with one metric key result "Progress" (0 to the old target, at the
 *    old current value). Its period runs from the day it was created to its target date, or three months when it had
 *    none. It is `completed` when it had reached its target.
 *  - goals that had linked tasks or projects also get a work key result "Linked work", and each linked task or project
 *    is attached to it. A task can belong to only one key result now: one linked to several goals goes to the oldest.
 *    A linked subtask is attached through its top-level task, because goals ignore subtasks.
 *  - not carried over: the old streak counter (the new model counts weekly streaks from habit ticks).
 * Then the old tables and their sync-queue rows are dropped. Every step can run twice (interrupted migrations retry).
 */
internal fun goalsMigrationSteps(): List<MigrationStep> = buildList {
    // The old tables are created empty first, so a retry after they were dropped finds them (and converts nothing).
    add(Sql(OLD_GOALS_DDL))
    add(Sql(OLD_GOAL_LINKS_DDL))

    addAll(NEW_TABLES_DDL.map { Sql(it) })
    add(AddColumn("tasks", "key_result_id", KEY_RESULT_COLUMN))
    add(AddColumn("projects", "key_result_id", KEY_RESULT_COLUMN))
    addAll(NEW_INDEXES_DDL.map { Sql(it) })

    addAll(CONVERT_GOALS.map { Sql(it) })

    addAll(DROP_OLD.map { Sql(it) })
}

private const val KEY_RESULT_COLUMN = "TEXT REFERENCES key_results(id) ON UPDATE NO ACTION ON DELETE SET NULL"

private const val OLD_GOALS_DDL =
    "CREATE TABLE IF NOT EXISTS `goals` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT, " +
        "`goal_type` TEXT NOT NULL, `target_date` TEXT, `target_value` REAL NOT NULL DEFAULT 100, " +
        "`current_value` REAL NOT NULL DEFAULT 0, `streak_count` INTEGER NOT NULL DEFAULT 0, " +
        "`last_progress_at` TEXT, `created_at` TEXT NOT NULL, `updated_at` TEXT NOT NULL, PRIMARY KEY(`id`))"

private const val OLD_GOAL_LINKS_DDL =
    "CREATE TABLE IF NOT EXISTS `goal_links` (`goal_id` TEXT NOT NULL, `resource_type` TEXT NOT NULL, " +
        "`resource_id` TEXT NOT NULL, PRIMARY KEY(`goal_id`, `resource_type`, `resource_id`), " +
        "FOREIGN KEY(`goal_id`) REFERENCES `goals`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"

/** Written exactly as Room generates them from the entities (the migration test compares with `4.json`). */
private val NEW_TABLES_DDL = listOf(
    "CREATE TABLE IF NOT EXISTS `objectives` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `notes` TEXT, " +
        "`area_id` TEXT, `period_kind` TEXT NOT NULL DEFAULT 'quarter', `period_start` TEXT NOT NULL, " +
        "`period_end` TEXT NOT NULL, `cadence` TEXT NOT NULL DEFAULT 'weekly', " +
        "`status` TEXT NOT NULL DEFAULT 'active', `completed_at` TEXT, `created_at` TEXT NOT NULL, " +
        "`updated_at` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`area_id`) REFERENCES `areas`(`id`) " +
        "ON UPDATE NO ACTION ON DELETE SET NULL )",
    "CREATE TABLE IF NOT EXISTS `key_results` (`id` TEXT NOT NULL, `objective_id` TEXT NOT NULL, " +
        "`title` TEXT NOT NULL, `kind` TEXT NOT NULL, `unit` TEXT, `start_value` REAL NOT NULL DEFAULT 0, " +
        "`target_value` REAL NOT NULL DEFAULT 0, `current_value` REAL NOT NULL DEFAULT 0, `status` TEXT, " +
        "`sort_order` REAL NOT NULL DEFAULT 0, `created_at` TEXT NOT NULL, `updated_at` TEXT NOT NULL, " +
        "PRIMARY KEY(`id`), FOREIGN KEY(`objective_id`) REFERENCES `objectives`(`id`) " +
        "ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE TABLE IF NOT EXISTS `kr_check_ins` (`id` TEXT NOT NULL, `key_result_id` TEXT NOT NULL, " +
        "`checked_in_on` TEXT NOT NULL, `value` REAL, `status` TEXT NOT NULL, `note` TEXT, " +
        "`created_at` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`key_result_id`) " +
        "REFERENCES `key_results`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE TABLE IF NOT EXISTS `kr_habit_logs` (`key_result_id` TEXT NOT NULL, `log_date` TEXT NOT NULL, " +
        "`created_at` TEXT NOT NULL, PRIMARY KEY(`key_result_id`, `log_date`), " +
        "FOREIGN KEY(`key_result_id`) REFERENCES `key_results`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
)

private val NEW_INDEXES_DDL = listOf(
    "CREATE INDEX IF NOT EXISTS `idx_objectives_status` ON `objectives` (`status`)",
    "CREATE INDEX IF NOT EXISTS `idx_objectives_area` ON `objectives` (`area_id`)",
    "CREATE INDEX IF NOT EXISTS `idx_key_results_objective` ON `key_results` (`objective_id`)",
    "CREATE INDEX IF NOT EXISTS `idx_kr_check_ins_kr_date` ON `kr_check_ins` (`key_result_id`, `checked_in_on`)",
    "CREATE INDEX IF NOT EXISTS `idx_tasks_key_result` ON `tasks` (`key_result_id`)",
    "CREATE INDEX IF NOT EXISTS `idx_projects_key_result` ON `projects` (`key_result_id`)",
)

/** `date(...)` returns NULL for a malformed date; the COALESCE keeps the NOT NULL columns satisfied. */
private val CONVERT_GOALS = listOf(
    "INSERT OR IGNORE INTO objectives (id, title, notes, area_id, period_kind, period_start, period_end, cadence, " +
        "status, completed_at, created_at, updated_at) " +
        "SELECT id, title, description, NULL, 'custom', substr(created_at, 1, 10), " +
        "CASE WHEN target_date IS NOT NULL AND length(target_date) >= 10 " +
        "AND substr(target_date, 1, 10) >= substr(created_at, 1, 10) THEN substr(target_date, 1, 10) " +
        "ELSE COALESCE(date(substr(created_at, 1, 10), '+3 months', '-1 day'), substr(created_at, 1, 10)) END, " +
        "'weekly', " +
        "CASE WHEN target_value > 0 AND current_value >= target_value THEN 'completed' ELSE 'active' END, " +
        "CASE WHEN target_value > 0 AND current_value >= target_value THEN updated_at ELSE NULL END, " +
        "created_at, updated_at FROM goals",
    "INSERT OR IGNORE INTO key_results (id, objective_id, title, kind, unit, start_value, target_value, " +
        "current_value, status, sort_order, created_at, updated_at) " +
        "SELECT id || '-progress', id, 'Progress', 'metric', NULL, 0, " +
        "CASE WHEN target_value <> 0 THEN target_value ELSE 100 END, current_value, NULL, 1000, " +
        "created_at, updated_at FROM goals",
    "INSERT OR IGNORE INTO key_results (id, objective_id, title, kind, unit, start_value, target_value, " +
        "current_value, status, sort_order, created_at, updated_at) " +
        "SELECT id || '-work', id, 'Linked work', 'work', NULL, 0, 0, 0, NULL, 2000, created_at, updated_at " +
        "FROM goals WHERE id IN (SELECT goal_id FROM goal_links)",
    LINK_TASKS,
    linkProjects(),
)

/**
 * Attaches each linked task to its goal's work key result; several goals: the oldest goal wins.
 *
 * A goal ignores subtasks (the desktop's rule, and the picker never offers one), but the old app let people link a
 * subtask. A link to a subtask would be stored yet never shown or counted, so it is attached to the subtask's top-level
 * task instead (the recursive step walks up the parents): the goal then covers that work and it is visible.
 */
private const val LINK_TASKS = "WITH RECURSIVE chain(goal_id, task_id, parent_id) AS (" +
    "SELECT l.goal_id, t.id, t.parent_task_id FROM goal_links l JOIN tasks t ON t.id = l.resource_id " +
    "WHERE l.resource_type = 'task' " +
    "UNION ALL " +
    "SELECT c.goal_id, t.id, t.parent_task_id FROM chain c JOIN tasks t ON t.id = c.parent_id) " +
    "UPDATE tasks SET key_result_id = (" +
    "SELECT c.goal_id || '-work' FROM chain c JOIN goals g ON g.id = c.goal_id " +
    "WHERE c.task_id = tasks.id AND c.parent_id IS NULL ORDER BY g.created_at ASC, g.id ASC LIMIT 1) " +
    "WHERE id IN (SELECT task_id FROM chain WHERE parent_id IS NULL) AND key_result_id IS NULL"

/** Same for projects, which have no parents; several goals: the oldest goal wins. */
private fun linkProjects() = "UPDATE projects SET key_result_id = (" +
    "SELECT l.goal_id || '-work' FROM goal_links l JOIN goals g ON g.id = l.goal_id " +
    "WHERE l.resource_type = 'project' AND l.resource_id = projects.id " +
    "ORDER BY g.created_at ASC, g.id ASC LIMIT 1) " +
    "WHERE id IN (SELECT resource_id FROM goal_links WHERE resource_type = 'project') " +
    "AND key_result_id IS NULL"

private val DROP_OLD = listOf(
    "DROP TABLE IF EXISTS `goal_links`",
    "DROP TABLE IF EXISTS `goals`",
    "DELETE FROM sync_queue WHERE entity IN ('goals', 'goal_links')",
    "DELETE FROM sync_field_clock WHERE entity IN ('goals', 'goal_links')",
    "DELETE FROM sync_tombstone WHERE entity IN ('goals', 'goal_links')",
    "DELETE FROM sync_pending WHERE entity IN ('goals', 'goal_links') OR waiting_for_entity IN ('goals', 'goal_links')",
    "DELETE FROM sync_conflict_log WHERE entity IN ('goals', 'goal_links')",
    "DELETE FROM version_history WHERE entity_type IN ('goals', 'goal_links', 'goal')",
)
