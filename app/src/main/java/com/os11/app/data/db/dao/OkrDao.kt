package com.os11.app.data.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.os11.app.data.db.entities.KeyResultEntity
import com.os11.app.data.db.entities.KrCheckInEntity
import com.os11.app.data.db.entities.KrHabitLogEntity
import com.os11.app.data.db.entities.ObjectiveEntity
import kotlinx.coroutines.flow.Flow

/** A task that counts toward some key result: linked directly, or inside a linked project. */
data class WorkTaskRow(
    @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "project_id") val projectId: String?,
    @ColumnInfo(name = "key_result_id") val keyResultId: String?,
    @ColumnInfo(name = "is_completed") val isCompleted: Boolean,
)

data class WorkProjectRow(
    @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "key_result_id") val keyResultId: String,
    @ColumnInfo(name = "status") val status: String,
)

/** Which task or project was attached to which key result, used to put the links back on undo. */
data class WorkLinkRow(
    @ColumnInfo(name = "id") val resourceId: String,
    @ColumnInfo(name = "key_result_id") val keyResultId: String,
)

/** Everything that belongs to one goal; read before a delete so Undo can put it all back. */
data class ObjectiveSnapshot(
    val objective: ObjectiveEntity,
    val keyResults: List<KeyResultEntity>,
    val checkIns: List<KrCheckInEntity>,
    val habitLogs: List<KrHabitLogEntity>,
    val taskLinks: List<WorkLinkRow>,
    val projectLinks: List<WorkLinkRow>,
)

/**
 * All goal tables. Writes use `@Upsert`, never REPLACE: REPLACE deletes the old row first and the foreign keys
 * would cascade-delete its key results and history (the bug fixed in `e92d4fb`).
 */
@Dao
@Suppress("TooManyFunctions")
internal abstract class OkrDao {
    // --- goals ---

    @Query("SELECT * FROM objectives ORDER BY period_end ASC, created_at ASC")
    abstract fun observeObjectives(): Flow<List<ObjectiveEntity>>

    @Query("SELECT * FROM objectives ORDER BY period_end ASC, created_at ASC")
    abstract suspend fun getObjectives(): List<ObjectiveEntity>

    @Query("SELECT * FROM objectives WHERE id = :id")
    abstract suspend fun getObjective(id: String): ObjectiveEntity?

    @Upsert
    abstract suspend fun upsertObjective(objective: ObjectiveEntity)

    @Query("DELETE FROM objectives WHERE id = :id")
    abstract suspend fun deleteObjective(id: String)

    // --- key results ---

    @Query("SELECT * FROM key_results ORDER BY sort_order ASC, created_at ASC")
    abstract fun observeKeyResults(): Flow<List<KeyResultEntity>>

    @Query("SELECT * FROM key_results ORDER BY sort_order ASC, created_at ASC")
    abstract suspend fun getKeyResults(): List<KeyResultEntity>

    @Query("SELECT * FROM key_results WHERE id = :id")
    abstract suspend fun getKeyResult(id: String): KeyResultEntity?

    @Query("SELECT * FROM key_results WHERE objective_id = :objectiveId ORDER BY sort_order ASC, created_at ASC")
    abstract suspend fun getKeyResultsFor(objectiveId: String): List<KeyResultEntity>

    @Query("SELECT MAX(sort_order) FROM key_results WHERE objective_id = :objectiveId")
    abstract suspend fun maxKeyResultSortOrder(objectiveId: String): Double?

    @Upsert
    abstract suspend fun upsertKeyResult(keyResult: KeyResultEntity)

    @Query("DELETE FROM key_results WHERE id = :id")
    abstract suspend fun deleteKeyResult(id: String)

    // --- check-ins and habit ticks ---

    @Query("SELECT * FROM kr_check_ins ORDER BY checked_in_on ASC, created_at ASC")
    abstract suspend fun getAllCheckIns(): List<KrCheckInEntity>

    @Query("SELECT * FROM kr_habit_logs ORDER BY log_date ASC")
    abstract suspend fun getAllHabitLogs(): List<KrHabitLogEntity>

    @Query("SELECT * FROM kr_check_ins ORDER BY checked_in_on DESC, created_at DESC")
    abstract fun observeCheckIns(): Flow<List<KrCheckInEntity>>

    @Query(
        "SELECT * FROM kr_check_ins WHERE key_result_id IN " +
            "(SELECT id FROM key_results WHERE objective_id = :objectiveId) " +
            "ORDER BY checked_in_on DESC, created_at DESC",
    )
    abstract suspend fun getCheckInsFor(objectiveId: String): List<KrCheckInEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insertCheckIn(checkIn: KrCheckInEntity)

    /** For importing a backup: the same check-in id may already exist. */
    @Upsert
    abstract suspend fun upsertCheckIn(checkIn: KrCheckInEntity)

    @Query("DELETE FROM kr_check_ins WHERE id = :id")
    abstract suspend fun deleteCheckIn(id: String)

    @Query("DELETE FROM kr_check_ins WHERE key_result_id = :keyResultId")
    abstract suspend fun deleteCheckInsOf(keyResultId: String)

    @Query("SELECT * FROM kr_check_ins WHERE key_result_id = :keyResultId")
    abstract suspend fun getCheckInsOf(keyResultId: String): List<KrCheckInEntity>

    @Query("SELECT * FROM kr_habit_logs ORDER BY log_date ASC")
    abstract fun observeHabitLogs(): Flow<List<KrHabitLogEntity>>

    @Query(
        "SELECT * FROM kr_habit_logs WHERE key_result_id IN " +
            "(SELECT id FROM key_results WHERE objective_id = :objectiveId) " +
            "ORDER BY log_date ASC",
    )
    abstract suspend fun getHabitLogsFor(objectiveId: String): List<KrHabitLogEntity>

    @Query("SELECT COUNT(*) FROM kr_habit_logs WHERE key_result_id = :keyResultId AND log_date = :date")
    abstract suspend fun countHabitLog(keyResultId: String, date: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertHabitLog(log: KrHabitLogEntity)

    @Query("DELETE FROM kr_habit_logs WHERE key_result_id = :keyResultId AND log_date = :date")
    abstract suspend fun deleteHabitLog(keyResultId: String, date: String)

    @Query("DELETE FROM kr_habit_logs WHERE key_result_id = :keyResultId")
    abstract suspend fun deleteHabitLogsOf(keyResultId: String)

    @Query("SELECT * FROM kr_habit_logs WHERE key_result_id = :keyResultId")
    abstract suspend fun getHabitLogsOf(keyResultId: String): List<KrHabitLogEntity>

    // --- work attached to key results ---

    @Query(
        "SELECT id, title, project_id, key_result_id, is_completed FROM tasks " +
            "WHERE is_trashed = 0 AND parent_task_id IS NULL AND (key_result_id IS NOT NULL OR project_id IN " +
            "(SELECT id FROM projects WHERE key_result_id IS NOT NULL AND status <> 'archived'))",
    )
    abstract fun observeWorkTasks(): Flow<List<WorkTaskRow>>

    @Query("SELECT id, name, key_result_id, status FROM projects WHERE key_result_id IS NOT NULL")
    abstract fun observeWorkProjects(): Flow<List<WorkProjectRow>>

    @Query(
        "SELECT id, key_result_id FROM tasks WHERE key_result_id IN " +
            "(SELECT id FROM key_results WHERE objective_id = :objectiveId)",
    )
    abstract suspend fun getTaskLinksFor(objectiveId: String): List<WorkLinkRow>

    @Query(
        "SELECT id, key_result_id FROM projects WHERE key_result_id IN " +
            "(SELECT id FROM key_results WHERE objective_id = :objectiveId)",
    )
    abstract suspend fun getProjectLinksFor(objectiveId: String): List<WorkLinkRow>

    /** The habit key result a task is linked to directly, if its goal is active. Null otherwise. */
    @Query(
        "SELECT k.id FROM tasks t JOIN key_results k ON k.id = t.key_result_id " +
            "JOIN objectives o ON o.id = k.objective_id " +
            "WHERE t.id = :taskId AND k.kind = 'habit' AND o.status = 'active'",
    )
    abstract suspend fun activeHabitOfTask(taskId: String): String?

    @Query("UPDATE tasks SET key_result_id = :keyResultId WHERE id = :taskId")
    abstract suspend fun setTaskKeyResult(taskId: String, keyResultId: String?)

    @Query("UPDATE projects SET key_result_id = :keyResultId WHERE id = :projectId")
    abstract suspend fun setProjectKeyResult(projectId: String, keyResultId: String?)

    @Query("SELECT id, key_result_id FROM tasks WHERE key_result_id = :keyResultId")
    abstract suspend fun getTaskLinksOf(keyResultId: String): List<WorkLinkRow>

    @Query("SELECT id, key_result_id FROM projects WHERE key_result_id = :keyResultId")
    abstract suspend fun getProjectLinksOf(keyResultId: String): List<WorkLinkRow>

    // --- multi-step writes (each commits or rolls back as one) ---

    @Transaction
    open suspend fun applyCheckIns(checkIns: List<KrCheckInEntity>, updatedKeyResults: List<KeyResultEntity>) {
        checkIns.forEach { insertCheckIn(it) }
        updatedKeyResults.forEach { upsertKeyResult(it) }
    }

    @Transaction
    open suspend fun revertCheckIns(checkInIds: List<String>, previousKeyResults: List<KeyResultEntity>) {
        checkInIds.forEach { deleteCheckIn(it) }
        previousKeyResults.forEach { upsertKeyResult(it) }
    }

    /** Clears a key result's history and puts its figure back to the start (the "reset history" option). */
    @Transaction
    open suspend fun resetHistory(keyResult: KeyResultEntity) {
        deleteCheckInsOf(keyResult.id)
        deleteHabitLogsOf(keyResult.id)
        upsertKeyResult(keyResult)
    }

    @Transaction
    open suspend fun snapshotObjective(id: String): ObjectiveSnapshot? {
        val objective = getObjective(id) ?: return null
        return ObjectiveSnapshot(
            objective = objective,
            keyResults = getKeyResultsFor(id),
            checkIns = getCheckInsFor(id),
            habitLogs = getHabitLogsFor(id),
            taskLinks = getTaskLinksFor(id),
            projectLinks = getProjectLinksFor(id),
        )
    }

    /** Deleting the goal cascades to its key results and history and clears the links on tasks and projects. */
    @Transaction
    open suspend fun restoreObjective(snapshot: ObjectiveSnapshot) {
        upsertObjective(snapshot.objective)
        snapshot.keyResults.forEach { upsertKeyResult(it) }
        snapshot.checkIns.forEach { insertCheckIn(it) }
        snapshot.habitLogs.forEach { insertHabitLog(it) }
        snapshot.taskLinks.forEach { setTaskKeyResult(it.resourceId, it.keyResultId) }
        snapshot.projectLinks.forEach { setProjectKeyResult(it.resourceId, it.keyResultId) }
    }

    /** Same for one key result. */
    @Transaction
    open suspend fun restoreKeyResult(
        keyResult: KeyResultEntity,
        checkIns: List<KrCheckInEntity>,
        habitLogs: List<KrHabitLogEntity>,
        taskLinks: List<WorkLinkRow>,
        projectLinks: List<WorkLinkRow>,
    ) {
        upsertKeyResult(keyResult)
        checkIns.forEach { insertCheckIn(it) }
        habitLogs.forEach { insertHabitLog(it) }
        taskLinks.forEach { setTaskKeyResult(it.resourceId, it.keyResultId) }
        projectLinks.forEach { setProjectKeyResult(it.resourceId, it.keyResultId) }
    }
}
