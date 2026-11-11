package com.os11.app.data.repository

import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.dao.ObjectiveSnapshot
import com.os11.app.data.db.dao.WorkLinkRow
import com.os11.app.data.db.dao.WorkProjectRow
import com.os11.app.data.db.dao.WorkTaskRow
import com.os11.app.data.db.entities.KeyResultEntity
import com.os11.app.data.db.entities.KrCheckInEntity
import com.os11.app.data.db.entities.KrHabitLogEntity
import com.os11.app.data.db.entities.ObjectiveEntity
import kotlinx.coroutines.flow.Flow

/** One key result with its history and the work attached to it, kept so a delete can be undone. */
data class KeyResultSnapshot(
    val keyResult: KeyResultEntity,
    val checkIns: List<KrCheckInEntity>,
    val habitLogs: List<KrHabitLogEntity>,
    val taskLinks: List<WorkLinkRow>,
    val projectLinks: List<WorkLinkRow>,
)

/**
 * Goals storage. Device-local in v1.1 (ADR-A15 decision 2), so these writes go straight to the database and do not
 * enqueue sync changes, unlike tasks and projects which go through `TrackedWriter`.
 */
@Suppress("TooManyFunctions")
interface OkrRepository {
    fun observeObjectives(): Flow<List<ObjectiveEntity>>
    fun observeKeyResults(): Flow<List<KeyResultEntity>>
    fun observeCheckIns(): Flow<List<KrCheckInEntity>>
    fun observeHabitLogs(): Flow<List<KrHabitLogEntity>>
    fun observeWorkTasks(): Flow<List<WorkTaskRow>>
    fun observeWorkProjects(): Flow<List<WorkProjectRow>>

    suspend fun getObjective(id: String): ObjectiveEntity?
    suspend fun getKeyResult(id: String): KeyResultEntity?
    suspend fun saveObjective(objective: ObjectiveEntity)
    suspend fun saveKeyResult(keyResult: KeyResultEntity)

    /** Sort order that puts a new key result after the existing ones. */
    suspend fun nextKeyResultSortOrder(objectiveId: String): Double

    suspend fun snapshotObjective(id: String): ObjectiveSnapshot?
    suspend fun deleteObjective(id: String)
    suspend fun restoreObjective(snapshot: ObjectiveSnapshot)

    suspend fun snapshotKeyResult(id: String): KeyResultSnapshot?
    suspend fun deleteKeyResult(id: String)
    suspend fun restoreKeyResult(snapshot: KeyResultSnapshot)

    suspend fun applyCheckIns(checkIns: List<KrCheckInEntity>, updatedKeyResults: List<KeyResultEntity>)
    suspend fun revertCheckIns(checkInIds: List<String>, previousKeyResults: List<KeyResultEntity>)
    suspend fun resetHistory(keyResult: KeyResultEntity)

    /** Ticks the day if it was not ticked, un-ticks it if it was. Returns true when the day is now ticked. */
    suspend fun toggleHabitLog(keyResultId: String, date: String, nowIso: String): Boolean

    suspend fun setTaskKeyResult(taskId: String, keyResultId: String?)
    suspend fun setProjectKeyResult(projectId: String, keyResultId: String?)

    /** The habit key result [taskId] is linked to, when its goal is active. */
    suspend fun activeHabitOfTask(taskId: String): String?

    /** Ticks [date] for a habit. Unlike [toggleHabitLog] it never un-ticks: ticking twice leaves it ticked. */
    suspend fun tickHabit(keyResultId: String, date: String, nowIso: String)
}

@Suppress("TooManyFunctions")
internal class OkrRepositoryImpl(private val db: OS11Database) : OkrRepository {
    private val dao get() = db.okrDao()

    override fun observeObjectives() = dao.observeObjectives()
    override fun observeKeyResults() = dao.observeKeyResults()
    override fun observeCheckIns() = dao.observeCheckIns()
    override fun observeHabitLogs() = dao.observeHabitLogs()
    override fun observeWorkTasks() = dao.observeWorkTasks()
    override fun observeWorkProjects() = dao.observeWorkProjects()

    override suspend fun getObjective(id: String) = dao.getObjective(id)
    override suspend fun getKeyResult(id: String) = dao.getKeyResult(id)
    override suspend fun saveObjective(objective: ObjectiveEntity) = dao.upsertObjective(objective)
    override suspend fun saveKeyResult(keyResult: KeyResultEntity) = dao.upsertKeyResult(keyResult)

    override suspend fun nextKeyResultSortOrder(objectiveId: String): Double =
        (dao.maxKeyResultSortOrder(objectiveId) ?: 0.0) + SORT_STEP

    override suspend fun snapshotObjective(id: String) = dao.snapshotObjective(id)
    override suspend fun deleteObjective(id: String) = dao.deleteObjective(id)
    override suspend fun restoreObjective(snapshot: ObjectiveSnapshot) = dao.restoreObjective(snapshot)

    override suspend fun snapshotKeyResult(id: String): KeyResultSnapshot? {
        val keyResult = dao.getKeyResult(id) ?: return null
        return KeyResultSnapshot(
            keyResult = keyResult,
            checkIns = dao.getCheckInsOf(id),
            habitLogs = dao.getHabitLogsOf(id),
            taskLinks = dao.getTaskLinksOf(id),
            projectLinks = dao.getProjectLinksOf(id),
        )
    }

    override suspend fun deleteKeyResult(id: String) = dao.deleteKeyResult(id)

    override suspend fun restoreKeyResult(snapshot: KeyResultSnapshot) = dao.restoreKeyResult(
        snapshot.keyResult,
        snapshot.checkIns,
        snapshot.habitLogs,
        snapshot.taskLinks,
        snapshot.projectLinks,
    )

    override suspend fun applyCheckIns(checkIns: List<KrCheckInEntity>, updatedKeyResults: List<KeyResultEntity>) =
        dao.applyCheckIns(checkIns, updatedKeyResults)

    override suspend fun revertCheckIns(checkInIds: List<String>, previousKeyResults: List<KeyResultEntity>) =
        dao.revertCheckIns(checkInIds, previousKeyResults)

    override suspend fun resetHistory(keyResult: KeyResultEntity) = dao.resetHistory(keyResult)

    override suspend fun toggleHabitLog(keyResultId: String, date: String, nowIso: String): Boolean {
        if (dao.countHabitLog(keyResultId, date) > 0) {
            dao.deleteHabitLog(keyResultId, date)
            return false
        }
        dao.insertHabitLog(KrHabitLogEntity(keyResultId, date, nowIso))
        return true
    }

    override suspend fun setTaskKeyResult(taskId: String, keyResultId: String?) =
        dao.setTaskKeyResult(taskId, keyResultId)

    override suspend fun setProjectKeyResult(projectId: String, keyResultId: String?) =
        dao.setProjectKeyResult(projectId, keyResultId)

    override suspend fun activeHabitOfTask(taskId: String) = dao.activeHabitOfTask(taskId)

    override suspend fun tickHabit(keyResultId: String, date: String, nowIso: String) =
        dao.insertHabitLog(KrHabitLogEntity(keyResultId, date, nowIso))

    private companion object {
        const val SORT_STEP = 1000.0
    }
}
