package com.os11.app.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.os11.app.data.db.entities.TaskEntity
import kotlinx.coroutines.flow.Flow

/**
 * Slim task projection excluding the heavy notes column for 60fps list rendering.
 */
data class SlimTask(
    val id: String,
    val title: String,
    val workspaceId: String,
    val areaId: String?,
    val projectId: String?,
    val sectionId: String?,
    val parentTaskId: String?,
    val dueDate: String?,
    val dueTime: String?,
    val allDay: Boolean,
    val recurrenceRule: String?,
    val recurrenceBasis: String?,
    val priority: Int,
    val isStarred: Boolean,
    val isCompleted: Boolean,
    val completedAt: String?,
    val estimatedMinutes: Int?,
    val sortOrder: Double,
    val myDayDate: String?,
    val pomodoroCount: Int,
    val scheduledStartMin: Int?,
    val scheduledDurationMin: Int?,
    val bucket: String?,
    val waitingOn: String?,
    val waitingSince: String?,
    val followUpDate: String?,
    val isTrashed: Boolean,
    val createdAt: String,
    val updatedAt: String,
)

@Dao
@Suppress("TooManyFunctions")
internal interface TaskDao {

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getById(id: String): TaskEntity?

    @Query("SELECT * FROM tasks WHERE id = :id")
    fun observeById(id: String): Flow<TaskEntity?>

    @Query(
        """
        SELECT id, title, workspace_id as workspaceId, area_id as areaId, project_id as projectId,
               section_id as sectionId, parent_task_id as parentTaskId, due_date as dueDate,
               due_time as dueTime, all_day as allDay, recurrence_rule as recurrenceRule,
               recurrence_basis as recurrenceBasis, priority, is_starred as isStarred,
               is_completed as isCompleted, completed_at as completedAt, estimated_minutes as estimatedMinutes,
               sort_order as sortOrder, my_day_date as myDayDate, pomodoro_count as pomodoroCount,
               scheduled_start_min as scheduledStartMin, scheduled_duration_min as scheduledDurationMin,
               bucket, waiting_on as waitingOn, waiting_since as waitingSince, follow_up_date as followUpDate,
               is_trashed as isTrashed, created_at as createdAt, updated_at as updatedAt
        FROM tasks
        WHERE is_trashed = 0
        ORDER BY is_starred DESC, sort_order ASC, id ASC
        """,
    )
    fun observeAllSlim(): Flow<List<SlimTask>>

    @Query(
        """
        SELECT id, title, workspace_id as workspaceId, area_id as areaId, project_id as projectId,
               section_id as sectionId, parent_task_id as parentTaskId, due_date as dueDate,
               due_time as dueTime, all_day as allDay, recurrence_rule as recurrenceRule,
               recurrence_basis as recurrenceBasis, priority, is_starred as isStarred,
               is_completed as isCompleted, completed_at as completedAt, estimated_minutes as estimatedMinutes,
               sort_order as sortOrder, my_day_date as myDayDate, pomodoro_count as pomodoroCount,
               scheduled_start_min as scheduledStartMin, scheduled_duration_min as scheduledDurationMin,
               bucket, waiting_on as waitingOn, waiting_since as waitingSince, follow_up_date as followUpDate,
               is_trashed as isTrashed, created_at as createdAt, updated_at as updatedAt
        FROM tasks
        WHERE area_id IS NULL AND project_id IS NULL AND parent_task_id IS NULL
          AND due_date IS NULL AND is_trashed = 0 AND is_completed = 0
        ORDER BY is_starred DESC, sort_order ASC, id ASC
        """,
    )
    fun observeInboxSlim(): Flow<List<SlimTask>>

    @Query(
        """
        SELECT id, title, workspace_id as workspaceId, area_id as areaId, project_id as projectId,
               section_id as sectionId, parent_task_id as parentTaskId, due_date as dueDate,
               due_time as dueTime, all_day as allDay, recurrence_rule as recurrenceRule,
               recurrence_basis as recurrenceBasis, priority, is_starred as isStarred,
               is_completed as isCompleted, completed_at as completedAt, estimated_minutes as estimatedMinutes,
               sort_order as sortOrder, my_day_date as myDayDate, pomodoro_count as pomodoroCount,
               scheduled_start_min as scheduledStartMin, scheduled_duration_min as scheduledDurationMin,
               bucket, waiting_on as waitingOn, waiting_since as waitingSince, follow_up_date as followUpDate,
               is_trashed as isTrashed, created_at as createdAt, updated_at as updatedAt
        FROM tasks
        WHERE project_id = :projectId AND is_trashed = 0
        ORDER BY is_starred DESC, sort_order ASC, id ASC
        """,
    )
    fun observeByProjectSlim(projectId: String): Flow<List<SlimTask>>

    @Query(
        """
        SELECT id, title, workspace_id as workspaceId, area_id as areaId, project_id as projectId,
               section_id as sectionId, parent_task_id as parentTaskId, due_date as dueDate,
               due_time as dueTime, all_day as allDay, recurrence_rule as recurrenceRule,
               recurrence_basis as recurrenceBasis, priority, is_starred as isStarred,
               is_completed as isCompleted, completed_at as completedAt, estimated_minutes as estimatedMinutes,
               sort_order as sortOrder, my_day_date as myDayDate, pomodoro_count as pomodoroCount,
               scheduled_start_min as scheduledStartMin, scheduled_duration_min as scheduledDurationMin,
               bucket, waiting_on as waitingOn, waiting_since as waitingSince, follow_up_date as followUpDate,
               is_trashed as isTrashed, created_at as createdAt, updated_at as updatedAt
        FROM tasks
        WHERE area_id = :areaId AND project_id IS NULL AND is_trashed = 0
        ORDER BY is_starred DESC, sort_order ASC, id ASC
        """,
    )
    fun observeByAreaSlim(areaId: String): Flow<List<SlimTask>>

    @Query(
        """
        SELECT id, title, workspace_id as workspaceId, area_id as areaId, project_id as projectId,
               section_id as sectionId, parent_task_id as parentTaskId, due_date as dueDate,
               due_time as dueTime, all_day as allDay, recurrence_rule as recurrenceRule,
               recurrence_basis as recurrenceBasis, priority, is_starred as isStarred,
               is_completed as isCompleted, completed_at as completedAt, estimated_minutes as estimatedMinutes,
               sort_order as sortOrder, my_day_date as myDayDate, pomodoro_count as pomodoroCount,
               scheduled_start_min as scheduledStartMin, scheduled_duration_min as scheduledDurationMin,
               bucket, waiting_on as waitingOn, waiting_since as waitingSince, follow_up_date as followUpDate,
               is_trashed as isTrashed, created_at as createdAt, updated_at as updatedAt
        FROM tasks
        WHERE parent_task_id = :parentId AND is_trashed = 0
        ORDER BY sort_order ASC, id ASC
        """,
    )
    fun observeSubtasksSlim(parentId: String): Flow<List<SlimTask>>

    @Query(
        """
        SELECT id, title, workspace_id as workspaceId, area_id as areaId, project_id as projectId,
               section_id as sectionId, parent_task_id as parentTaskId, due_date as dueDate,
               due_time as dueTime, all_day as allDay, recurrence_rule as recurrenceRule,
               recurrence_basis as recurrenceBasis, priority, is_starred as isStarred,
               is_completed as isCompleted, completed_at as completedAt, estimated_minutes as estimatedMinutes,
               sort_order as sortOrder, my_day_date as myDayDate, pomodoro_count as pomodoroCount,
               scheduled_start_min as scheduledStartMin, scheduled_duration_min as scheduledDurationMin,
               bucket, waiting_on as waitingOn, waiting_since as waitingSince, follow_up_date as followUpDate,
               is_trashed as isTrashed, created_at as createdAt, updated_at as updatedAt
        FROM tasks
        WHERE is_trashed = 0
          AND (my_day_date = :date OR (due_date = :date AND (
              (recurrence_rule IS NOT NULL AND due_time IS NOT NULL AND all_day = 0)
              OR NOT EXISTS (SELECT 1 FROM settings
                             WHERE `key` = 'show_due_today_in_my_day' AND REPLACE(value, '"', '') = 'false')
            )))
        ORDER BY is_starred DESC, sort_order ASC, id ASC
        """,
    )
    fun observeMyDaySlim(date: String): Flow<List<SlimTask>>

    @Query(
        """
        SELECT id, title, workspace_id as workspaceId, area_id as areaId, project_id as projectId,
               section_id as sectionId, parent_task_id as parentTaskId, due_date as dueDate,
               due_time as dueTime, all_day as allDay, recurrence_rule as recurrenceRule,
               recurrence_basis as recurrenceBasis, priority, is_starred as isStarred,
               is_completed as isCompleted, completed_at as completedAt, estimated_minutes as estimatedMinutes,
               sort_order as sortOrder, my_day_date as myDayDate, pomodoro_count as pomodoroCount,
               scheduled_start_min as scheduledStartMin, scheduled_duration_min as scheduledDurationMin,
               bucket, waiting_on as waitingOn, waiting_since as waitingSince, follow_up_date as followUpDate,
               is_trashed as isTrashed, created_at as createdAt, updated_at as updatedAt
        FROM tasks
        WHERE is_trashed = 0 AND is_completed = 0 AND (is_starred = 1 OR priority >= 3)
        ORDER BY priority DESC, is_starred DESC, sort_order ASC, id ASC
        """,
    )
    fun observeImportantSlim(): Flow<List<SlimTask>>

    @Query(
        """
        SELECT id, title, workspace_id as workspaceId, area_id as areaId, project_id as projectId,
               section_id as sectionId, parent_task_id as parentTaskId, due_date as dueDate,
               due_time as dueTime, all_day as allDay, recurrence_rule as recurrenceRule,
               recurrence_basis as recurrenceBasis, priority, is_starred as isStarred,
               is_completed as isCompleted, completed_at as completedAt, estimated_minutes as estimatedMinutes,
               sort_order as sortOrder, my_day_date as myDayDate, pomodoro_count as pomodoroCount,
               scheduled_start_min as scheduledStartMin, scheduled_duration_min as scheduledDurationMin,
               bucket, waiting_on as waitingOn, waiting_since as waitingSince, follow_up_date as followUpDate,
               is_trashed as isTrashed, created_at as createdAt, updated_at as updatedAt
        FROM tasks
        WHERE is_trashed = 0 AND due_date IS NOT NULL
        ORDER BY due_date ASC, is_starred DESC, due_time ASC, sort_order ASC, id ASC
        """,
    )
    fun observePlannedSlim(): Flow<List<SlimTask>>

    @Query(
        """
        SELECT id, title, workspace_id as workspaceId, area_id as areaId, project_id as projectId,
               section_id as sectionId, parent_task_id as parentTaskId, due_date as dueDate,
               due_time as dueTime, all_day as allDay, recurrence_rule as recurrenceRule,
               recurrence_basis as recurrenceBasis, priority, is_starred as isStarred,
               is_completed as isCompleted, completed_at as completedAt, estimated_minutes as estimatedMinutes,
               sort_order as sortOrder, my_day_date as myDayDate, pomodoro_count as pomodoroCount,
               scheduled_start_min as scheduledStartMin, scheduled_duration_min as scheduledDurationMin,
               bucket, waiting_on as waitingOn, waiting_since as waitingSince, follow_up_date as followUpDate,
               is_trashed as isTrashed, created_at as createdAt, updated_at as updatedAt
        FROM tasks
        WHERE is_trashed = 0 AND is_completed = 1
        ORDER BY completed_at DESC, id ASC
        """,
    )
    fun observeCompletedSlim(): Flow<List<SlimTask>>

    @Query(
        """
        SELECT id, title, workspace_id as workspaceId, area_id as areaId, project_id as projectId,
               section_id as sectionId, parent_task_id as parentTaskId, due_date as dueDate,
               due_time as dueTime, all_day as allDay, recurrence_rule as recurrenceRule,
               recurrence_basis as recurrenceBasis, priority, is_starred as isStarred,
               is_completed as isCompleted, completed_at as completedAt, estimated_minutes as estimatedMinutes,
               sort_order as sortOrder, my_day_date as myDayDate, pomodoro_count as pomodoroCount,
               scheduled_start_min as scheduledStartMin, scheduled_duration_min as scheduledDurationMin,
               bucket, waiting_on as waitingOn, waiting_since as waitingSince, follow_up_date as followUpDate,
               is_trashed as isTrashed, created_at as createdAt, updated_at as updatedAt
        FROM tasks
        WHERE is_trashed = 0 AND is_completed = 0
          AND (my_day_date IS NULL OR my_day_date != :today)
          AND (due_date <= :today OR is_starred = 1 OR priority >= 3)
          AND NOT (COALESCE(due_date, '') = :today AND (
              (recurrence_rule IS NOT NULL AND due_time IS NOT NULL AND all_day = 0)
              OR NOT EXISTS (SELECT 1 FROM settings
                             WHERE `key` = 'show_due_today_in_my_day' AND REPLACE(value, '"', '') = 'false')
            ))
        ORDER BY due_date ASC, priority DESC, is_starred DESC, sort_order ASC
        """,
    )
    fun observeMyDaySuggestions(today: String): Flow<List<SlimTask>>

    /** Open repeating tasks that have a time of day. */
    @Query(
        """
        SELECT * FROM tasks
        WHERE is_trashed = 0 AND is_completed = 0 AND recurrence_rule IS NOT NULL
          AND due_date IS NOT NULL AND due_time IS NOT NULL AND all_day = 0
        """,
    )
    fun observeTimedRepeats(): Flow<List<TaskEntity>>

    @Query(
        """
        SELECT * FROM tasks
        WHERE is_trashed = 0 AND is_completed = 0
          AND my_day_date IS NOT NULL AND my_day_date < :today
        ORDER BY sort_order ASC, id ASC
        """,
    )
    suspend fun getIncompleteMyDayBefore(today: String): List<TaskEntity>

    @Query(
        """
        SELECT id, title, workspace_id as workspaceId, area_id as areaId, project_id as projectId,
               section_id as sectionId, parent_task_id as parentTaskId, due_date as dueDate,
               due_time as dueTime, all_day as allDay, recurrence_rule as recurrenceRule,
               recurrence_basis as recurrenceBasis, priority, is_starred as isStarred,
               is_completed as isCompleted, completed_at as completedAt, estimated_minutes as estimatedMinutes,
               sort_order as sortOrder, my_day_date as myDayDate, pomodoro_count as pomodoroCount,
               scheduled_start_min as scheduledStartMin, scheduled_duration_min as scheduledDurationMin,
               bucket, waiting_on as waitingOn, waiting_since as waitingSince, follow_up_date as followUpDate,
               is_trashed as isTrashed, created_at as createdAt, updated_at as updatedAt
        FROM tasks
        WHERE is_trashed = 1
        ORDER BY trashed_at DESC, id ASC
        """,
    )
    fun observeTrashSlim(): Flow<List<SlimTask>>

    @Query(
        """
        SELECT t.id, t.title, t.workspace_id as workspaceId, t.area_id as areaId, t.project_id as projectId,
               t.section_id as sectionId, t.parent_task_id as parentTaskId, t.due_date as dueDate,
               t.due_time as dueTime, t.all_day as allDay, t.recurrence_rule as recurrenceRule,
               t.recurrence_basis as recurrenceBasis, t.priority, t.is_starred as isStarred,
               t.is_completed as isCompleted, t.completed_at as completedAt, t.estimated_minutes as estimatedMinutes,
               t.sort_order as sortOrder, t.my_day_date as myDayDate, t.pomodoro_count as pomodoroCount,
               t.scheduled_start_min as scheduledStartMin, t.scheduled_duration_min as scheduledDurationMin,
               t.bucket, t.waiting_on as waitingOn, t.waiting_since as waitingSince, t.follow_up_date as followUpDate,
               t.is_trashed as isTrashed, t.created_at as createdAt, t.updated_at as updatedAt
        FROM tasks t
        JOIN task_tags tt ON tt.task_id = t.id
        WHERE tt.tag_id = :tagId AND t.is_trashed = 0
        ORDER BY t.is_starred DESC, t.sort_order ASC, t.id ASC
        """,
    )
    fun observeTasksByTagSlim(tagId: String): Flow<List<SlimTask>>

    @Query("SELECT COUNT(*) FROM tasks WHERE is_trashed = 0 AND is_completed = 0")
    fun observeActiveTaskCount(): Flow<Int>

    @Query("SELECT * FROM tasks WHERE is_trashed = 1")
    suspend fun getTrashedTasks(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE is_trashed = 1 AND trashed_at < :cutoffIso")
    suspend fun getTrashedTasksOlderThan(cutoffIso: String): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE parent_task_id = :parentId AND is_trashed = 0")
    suspend fun getSubtasks(parentId: String): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE section_id = :sectionId AND is_trashed = 0")
    suspend fun getTasksBySection(sectionId: String): List<TaskEntity>

    @Query(
        """
        SELECT id, title, workspace_id as workspaceId, area_id as areaId, project_id as projectId,
               section_id as sectionId, parent_task_id as parentTaskId, due_date as dueDate,
               due_time as dueTime, all_day as allDay, recurrence_rule as recurrenceRule,
               recurrence_basis as recurrenceBasis, priority, is_starred as isStarred,
               is_completed as isCompleted, completed_at as completedAt, estimated_minutes as estimatedMinutes,
               sort_order as sortOrder, my_day_date as myDayDate, pomodoro_count as pomodoroCount,
               scheduled_start_min as scheduledStartMin, scheduled_duration_min as scheduledDurationMin,
               bucket, waiting_on as waitingOn, waiting_since as waitingSince, follow_up_date as followUpDate,
               is_trashed as isTrashed, created_at as createdAt, updated_at as updatedAt
        FROM tasks
        WHERE bucket = :bucket AND is_trashed = 0 AND is_completed = 0
        ORDER BY is_starred DESC, sort_order ASC, id ASC
        """,
    )
    fun observeBucketSlim(bucket: String): Flow<List<SlimTask>>

    @Query(
        """
        SELECT id, title, workspace_id as workspaceId, area_id as areaId, project_id as projectId,
               section_id as sectionId, parent_task_id as parentTaskId, due_date as dueDate,
               due_time as dueTime, all_day as allDay, recurrence_rule as recurrenceRule,
               recurrence_basis as recurrenceBasis, priority, is_starred as isStarred,
               is_completed as isCompleted, completed_at as completedAt, estimated_minutes as estimatedMinutes,
               sort_order as sortOrder, my_day_date as myDayDate, pomodoro_count as pomodoroCount,
               scheduled_start_min as scheduledStartMin, scheduled_duration_min as scheduledDurationMin,
               bucket, waiting_on as waitingOn, waiting_since as waitingSince, follow_up_date as followUpDate,
               is_trashed as isTrashed, created_at as createdAt, updated_at as updatedAt
        FROM tasks
        WHERE waiting_since IS NOT NULL AND is_trashed = 0 AND is_completed = 0
        ORDER BY is_starred DESC, follow_up_date ASC, waiting_since ASC, id ASC
        """,
    )
    fun observeWaitingSlim(): Flow<List<SlimTask>>

    @Query("SELECT * FROM tasks WHERE waiting_since IS NOT NULL AND is_trashed = 0 AND is_completed = 0")
    suspend fun getWaitingTasks(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE bucket = :bucket AND is_trashed = 0 AND is_completed = 0")
    suspend fun getTasksByBucket(bucket: String): List<TaskEntity>

    @Query("SELECT * FROM tasks ORDER BY created_at ASC, id ASC")
    suspend fun getAll(): List<TaskEntity>

    @Query("UPDATE tasks SET pomodoro_count = pomodoro_count + 1 WHERE id = :taskId")
    suspend fun incrementPomodoroCount(taskId: String)

    @Query("UPDATE tasks SET pomodoro_count = :count WHERE id = :taskId")
    suspend fun updatePomodoroCount(taskId: String, count: Int)

    // Must be @Upsert, never INSERT OR REPLACE: REPLACE is DELETE + INSERT, which fires ON DELETE CASCADE /
    // SET NULL on every child row (subtasks, tags, reminders, attachments, comments, history, dependencies).
    @Upsert
    suspend fun upsert(task: TaskEntity)

    @Upsert
    suspend fun upsertAll(tasks: List<TaskEntity>)

    @Update
    suspend fun update(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteById(id: String)
}
