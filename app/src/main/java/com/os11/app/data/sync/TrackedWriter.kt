package com.os11.app.data.sync

import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.AreaEntity
import com.os11.app.data.db.entities.AttachmentEntity
import com.os11.app.data.db.entities.CommentEntity
import com.os11.app.data.db.entities.LocalIdentityEntity
import com.os11.app.data.db.entities.MilestoneEntity
import com.os11.app.data.db.entities.ModuleEntity
import com.os11.app.data.db.entities.NotificationHistoryEntity
import com.os11.app.data.db.entities.PomodoroSessionEntity
import com.os11.app.data.db.entities.ProjectEntity
import com.os11.app.data.db.entities.ReminderDeviceStateEntity
import com.os11.app.data.db.entities.ReminderEntity
import com.os11.app.data.db.entities.SectionEntity
import com.os11.app.data.db.entities.SettingEntity
import com.os11.app.data.db.entities.SyncFieldClockEntity
import com.os11.app.data.db.entities.SyncLocalStateEntity
import com.os11.app.data.db.entities.SyncQueueEntity
import com.os11.app.data.db.entities.SyncTombstoneEntity
import com.os11.app.data.db.entities.TagEntity
import com.os11.app.data.db.entities.TaskDependencyEntity
import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.db.entities.TaskHistoryEntity
import com.os11.app.data.db.entities.TaskTagEntity
import com.os11.app.data.db.entities.WorkspaceEntity
import com.os11.domain.id.DefaultIdGenerator
import com.os11.domain.id.IdGenerator
import com.os11.domain.logic.sync.FieldWrite
import com.os11.domain.logic.sync.Hlc
import com.os11.domain.logic.sync.HlcClock
import com.os11.domain.logic.sync.MergeGroups
import com.os11.domain.logic.sync.Operation
import com.os11.domain.time.Clock
import com.os11.domain.time.SystemClock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Side-effect listener invoked after a tracked write transaction successfully commits.
 */
fun interface TrackedWriteListener {
    fun onWriteCommitted(entity: String, entityId: String, operation: Operation)
}

/**
 * The single gateway for local writes to synced tables.
 *
 * Guarantees that inside one database transaction:
 * 1. Data row is written
 * 2. Per-field clocks are stamped in sync_field_clock
 * 3. Outbox row is appended to sync_queue
 * 4. sync_local_state is updated
 * 5. If task, change diff is appended to task_history
 * 6. Post-commit hooks are fired
 */
@Suppress("TooManyFunctions", "LongParameterList")
class TrackedWriter(
    private val db: OS11Database,
    private val hlcClock: HlcClock,
    private val clock: Clock = SystemClock(),
    private val idGenerator: IdGenerator = DefaultIdGenerator(),
) {
    private val json = Json { prettyPrint = false }
    private val listeners = CopyOnWriteArrayList<TrackedWriteListener>()

    fun registerListener(listener: TrackedWriteListener) {
        listeners.add(listener)
    }

    fun unregisterListener(listener: TrackedWriteListener) {
        listeners.remove(listener)
    }

    private fun notifyCommitted(entity: String, entityId: String, operation: Operation) {
        for (listener in listeners) {
            listener.onWriteCommitted(entity, entityId, operation)
        }
    }

    companion object {
        const val MAX_OUTBOX_CAP = 5000

        val SYNCED_SETTINGS_ALLOWLIST: Set<String> = setOf(
            "day_starts_at",
            "pomodoro_work_minutes",
            "pomodoro_break_minutes",
            "pomodoro_long_break_minutes",
            "pomodoro_sessions_before_long_break",
            "waiting_stale_days",
            "follow_up_notify_time",
        )
    }

    /**
     * Records a permanent delete. [kept] is the row's synced fields at this moment: a deleted row keeps its data
     * next to the tombstone until the tombstone is purged (ADR-A18). An empty map is a row that has no fields (a
     * link between two rows); null means the row was not found.
     */
    private suspend fun writeTombstone(
        entity: String,
        id: String,
        hlc: Hlc,
        nowIso: String,
        kept: Map<String, JsonElement>?,
    ) {
        db.syncTombstoneDao().upsert(
            SyncTombstoneEntity(
                entity,
                id,
                hlc.raw,
                nowIso,
                kept?.let {
                    JsonObject(it).toString()
                },
            ),
        )
    }

    // --- Task Writes ---

    suspend fun writeTask(task: TaskEntity): TaskEntity {
        val (entityId, op) = inTransaction {
            val existing = db.taskDao().getById(task.id)
            val changedFields = computeTaskChangedFields(existing, task)
            val tickHlc = hlcClock.tick()

            db.taskDao().upsert(task)

            // Update clocks & build payload
            val payload = mutableMapOf<String, FieldWrite>()
            val clocks = mutableListOf<SyncFieldClockEntity>()

            for (field in changedFields) {
                val value = SyncedFields.taskValue(task, field)
                payload[field] = FieldWrite(value, tickHlc.raw)
                clocks.add(SyncFieldClockEntity("tasks", task.id, field, tickHlc.raw))
            }

            if (clocks.isNotEmpty()) {
                db.syncFieldClockDao().upsertAll(clocks)
                enqueueOutbox("tasks", task.id, Operation.UPSERT, json.encodeToString(payload))
            }

            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))

            if (existing != null && changedFields.isNotEmpty()) {
                val diffJson = json.encodeToString(
                    changedFields.associateWith { field ->
                        mapOf(
                            "from" to SyncedFields.taskValue(existing, field).toString(),
                            "to" to SyncedFields.taskValue(task, field).toString(),
                        )
                    },
                )
                db.taskHistoryDao().upsert(
                    TaskHistoryEntity(
                        id = idGenerator.randomId(),
                        taskId = task.id,
                        changedFields = diffJson,
                        changedAt = clock.nowIso(),
                    ),
                )
            }

            pruneOutboxIfNeeded()
            task.id to Operation.UPSERT
        }
        notifyCommitted("tasks", entityId, op)
        return task
    }

    suspend fun deleteTask(taskId: String) {
        val (entityId, op) = inTransaction {
            val tickHlc = hlcClock.tick()
            val nowIso = clock.nowIso()

            // Cascade reminders
            val reminders = db.reminderDao().getByTask(taskId)
            for (reminder in reminders) {
                writeTombstone("reminders", reminder.id, tickHlc, nowIso, SyncedFields.reminder(reminder))
                enqueueOutbox("reminders", reminder.id, Operation.DELETE, deletePayload(tickHlc))
                db.reminderDao().deleteById(reminder.id)
            }

            // Cascade attachments
            val attachments = db.attachmentDao().getByTask(taskId)
            for (att in attachments) {
                writeTombstone("attachments", att.id, tickHlc, nowIso, SyncedFields.attachment(att))
                enqueueOutbox("attachments", att.id, Operation.DELETE, deletePayload(tickHlc))
                db.attachmentDao().deleteById(att.id)
            }

            // Task tombstone, with the task's data (ADR-A18)
            writeTombstone("tasks", taskId, tickHlc, nowIso, db.taskDao().getById(taskId)?.let(SyncedFields::task))
            enqueueOutbox("tasks", taskId, Operation.DELETE, deletePayload(tickHlc))
            db.taskDao().deleteById(taskId)
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))

            pruneOutboxIfNeeded()
            taskId to Operation.DELETE
        }
        notifyCommitted("tasks", entityId, op)
    }

    // --- Workspace, Area, Project, Section Writes ---

    suspend fun writeWorkspace(workspace: WorkspaceEntity): WorkspaceEntity {
        inTransaction {
            val tickHlc = hlcClock.tick()
            db.workspaceDao().upsert(workspace)
            val payload = mapOf("name" to FieldWrite(JsonPrimitive(workspace.name), tickHlc.raw))
            db.syncFieldClockDao().upsert(SyncFieldClockEntity("workspaces", workspace.id, "name", tickHlc.raw))
            enqueueOutbox("workspaces", workspace.id, Operation.UPSERT, json.encodeToString(payload))
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("workspaces", workspace.id, Operation.UPSERT)
        return workspace
    }

    suspend fun writeArea(area: AreaEntity): AreaEntity {
        inTransaction {
            val tickHlc = hlcClock.tick()
            db.areaDao().upsert(area)
            val payload = SyncedFields.area(area).mapValues { FieldWrite(it.value, tickHlc.raw) }
            val clocks = payload.keys.map { field ->
                SyncFieldClockEntity("areas", area.id, field, tickHlc.raw)
            }
            db.syncFieldClockDao().upsertAll(clocks)
            enqueueOutbox("areas", area.id, Operation.UPSERT, json.encodeToString(payload))
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("areas", area.id, Operation.UPSERT)
        return area
    }

    suspend fun deleteArea(areaId: String) {
        inTransaction {
            val tickHlc = hlcClock.tick()
            val nowIso = clock.nowIso()
            writeTombstone("areas", areaId, tickHlc, nowIso, db.areaDao().getById(areaId)?.let(SyncedFields::area))
            enqueueOutbox("areas", areaId, Operation.DELETE, deletePayload(tickHlc))
            db.areaDao().deleteById(areaId)
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("areas", areaId, Operation.DELETE)
    }

    suspend fun writeProject(project: ProjectEntity): ProjectEntity {
        inTransaction {
            val tickHlc = hlcClock.tick()
            db.projectDao().upsert(project)
            val payload = SyncedFields.project(project).mapValues { FieldWrite(it.value, tickHlc.raw) }
            val clocks = payload.keys.map { field ->
                SyncFieldClockEntity("projects", project.id, field, tickHlc.raw)
            }
            db.syncFieldClockDao().upsertAll(clocks)
            enqueueOutbox("projects", project.id, Operation.UPSERT, json.encodeToString(payload))
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("projects", project.id, Operation.UPSERT)
        return project
    }

    suspend fun deleteProject(projectId: String) {
        inTransaction {
            val tickHlc = hlcClock.tick()
            val nowIso = clock.nowIso()
            writeTombstone(
                "projects",
                projectId,
                tickHlc,
                nowIso,
                db.projectDao().getById(projectId)?.let(SyncedFields::project),
            )
            enqueueOutbox("projects", projectId, Operation.DELETE, deletePayload(tickHlc))
            db.projectDao().deleteById(projectId)
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("projects", projectId, Operation.DELETE)
    }

    suspend fun writeSection(section: SectionEntity): SectionEntity {
        inTransaction {
            val tickHlc = hlcClock.tick()
            db.sectionDao().upsert(section)
            val payload = SyncedFields.section(section).mapValues { FieldWrite(it.value, tickHlc.raw) }
            val clocks = payload.keys.map { field ->
                SyncFieldClockEntity("sections", section.id, field, tickHlc.raw)
            }
            db.syncFieldClockDao().upsertAll(clocks)
            enqueueOutbox("sections", section.id, Operation.UPSERT, json.encodeToString(payload))
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("sections", section.id, Operation.UPSERT)
        return section
    }

    suspend fun deleteSection(sectionId: String) {
        inTransaction {
            val tickHlc = hlcClock.tick()
            val nowIso = clock.nowIso()
            writeTombstone(
                "sections",
                sectionId,
                tickHlc,
                nowIso,
                db.sectionDao().getById(sectionId)?.let(SyncedFields::section),
            )
            enqueueOutbox("sections", sectionId, Operation.DELETE, deletePayload(tickHlc))
            db.sectionDao().deleteById(sectionId)
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("sections", sectionId, Operation.DELETE)
    }

    // --- Tags and Dependencies ---

    suspend fun writeTag(tag: TagEntity): TagEntity {
        inTransaction { writeTagInTransaction(tag) }
        notifyCommitted("tags", tag.id, Operation.UPSERT)
        return tag
    }

    /**
     * The body of [writeTag] for a caller that already holds the write transaction (the remote writer, when two tags
     * with the same name are merged while a batch is being applied: the transaction cannot be nested).
     */
    internal suspend fun writeTagInTransaction(tag: TagEntity) {
        val tickHlc = hlcClock.tick()
        db.tagDao().upsert(tag)
        val payload = SyncedFields.tag(tag).mapValues { FieldWrite(it.value, tickHlc.raw) }
        val clocks = payload.keys.map { field ->
            SyncFieldClockEntity("tags", tag.id, field, tickHlc.raw)
        }
        db.syncFieldClockDao().upsertAll(clocks)
        enqueueOutbox("tags", tag.id, Operation.UPSERT, json.encodeToString(payload))
        db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
        pruneOutboxIfNeeded()
    }

    suspend fun deleteTag(tagId: String) {
        inTransaction { deleteTagInTransaction(tagId) }
        notifyCommitted("tags", tagId, Operation.DELETE)
    }

    /** See [writeTagInTransaction]. */
    internal suspend fun deleteTagInTransaction(tagId: String) {
        val tickHlc = hlcClock.tick()
        val nowIso = clock.nowIso()
        writeTombstone("tags", tagId, tickHlc, nowIso, db.tagDao().getById(tagId)?.let(SyncedFields::tag))
        enqueueOutbox("tags", tagId, Operation.DELETE, deletePayload(tickHlc))
        db.tagDao().deleteById(tagId)
        db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
        pruneOutboxIfNeeded()
    }

    suspend fun writeTaskTag(taskId: String, tagId: String) {
        inTransaction { writeTaskTagInTransaction(taskId, tagId) }
        notifyCommitted("task_tags", "$taskId|$tagId", Operation.UPSERT)
    }

    /** See [writeTagInTransaction]. */
    internal suspend fun writeTaskTagInTransaction(taskId: String, tagId: String) {
        val tickHlc = hlcClock.tick()
        db.taskTagDao().upsert(TaskTagEntity(taskId, tagId))
        writePresence("task_tags", "$taskId|$tagId", tickHlc)
        db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
        pruneOutboxIfNeeded()
    }

    suspend fun deleteTaskTag(taskId: String, tagId: String) {
        val compositeKey = "$taskId|$tagId"
        inTransaction {
            val tickHlc = hlcClock.tick()
            val nowIso = clock.nowIso()
            writeTombstone("task_tags", compositeKey, tickHlc, nowIso, emptyMap())
            enqueueOutbox("task_tags", compositeKey, Operation.DELETE, deletePayload(tickHlc))
            db.taskTagDao().delete(taskId, tagId)
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("task_tags", compositeKey, Operation.DELETE)
    }

    suspend fun writeDependency(taskId: String, dependsOnId: String) {
        val compositeKey = "$taskId|$dependsOnId"
        inTransaction {
            val tickHlc = hlcClock.tick()
            db.taskDependencyDao().upsert(TaskDependencyEntity(taskId, dependsOnId))
            writePresence("task_dependencies", compositeKey, tickHlc)
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("task_dependencies", compositeKey, Operation.UPSERT)
    }

    suspend fun deleteDependency(taskId: String, dependsOnId: String) {
        val compositeKey = "$taskId|$dependsOnId"
        inTransaction {
            val tickHlc = hlcClock.tick()
            val nowIso = clock.nowIso()
            writeTombstone("task_dependencies", compositeKey, tickHlc, nowIso, emptyMap())
            enqueueOutbox("task_dependencies", compositeKey, Operation.DELETE, deletePayload(tickHlc))
            db.taskDependencyDao().delete(taskId, dependsOnId)
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("task_dependencies", compositeKey, Operation.DELETE)
    }

    suspend fun writeMilestone(milestone: MilestoneEntity): MilestoneEntity {
        inTransaction {
            val tickHlc = hlcClock.tick()
            db.milestoneDao().upsert(milestone)
            val payload = SyncedFields.milestone(milestone).mapValues { FieldWrite(it.value, tickHlc.raw) }
            val clocks = payload.keys.map { field ->
                SyncFieldClockEntity("milestones", milestone.id, field, tickHlc.raw)
            }
            db.syncFieldClockDao().upsertAll(clocks)
            enqueueOutbox("milestones", milestone.id, Operation.UPSERT, json.encodeToString(payload))
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("milestones", milestone.id, Operation.UPSERT)
        return milestone
    }

    suspend fun deleteMilestone(milestoneId: String) {
        inTransaction {
            val tickHlc = hlcClock.tick()
            val nowIso = clock.nowIso()
            writeTombstone(
                "milestones",
                milestoneId,
                tickHlc,
                nowIso,
                db.milestoneDao().getById(milestoneId)?.let(SyncedFields::milestone),
            )
            enqueueOutbox("milestones", milestoneId, Operation.DELETE, deletePayload(tickHlc))
            db.milestoneDao().deleteById(milestoneId)
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("milestones", milestoneId, Operation.DELETE)
    }

    // --- Reminders ---

    suspend fun writeReminder(reminder: ReminderEntity): ReminderEntity {
        inTransaction {
            val tickHlc = hlcClock.tick()
            db.reminderDao().upsert(reminder)
            val payload = SyncedFields.reminder(reminder).mapValues { FieldWrite(it.value, tickHlc.raw) }
            val clocks = payload.keys.map { field ->
                SyncFieldClockEntity("reminders", reminder.id, field, tickHlc.raw)
            }
            db.syncFieldClockDao().upsertAll(clocks)
            enqueueOutbox("reminders", reminder.id, Operation.UPSERT, json.encodeToString(payload))
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("reminders", reminder.id, Operation.UPSERT)
        return reminder
    }

    suspend fun deleteReminder(reminderId: String) {
        inTransaction {
            val tickHlc = hlcClock.tick()
            val nowIso = clock.nowIso()
            writeTombstone(
                "reminders",
                reminderId,
                tickHlc,
                nowIso,
                db.reminderDao().getById(reminderId)?.let(SyncedFields::reminder),
            )
            enqueueOutbox("reminders", reminderId, Operation.DELETE, deletePayload(tickHlc))
            db.reminderDao().deleteById(reminderId)
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("reminders", reminderId, Operation.DELETE)
    }

    // --- Attachments & Comments & Pomodoro ---

    suspend fun writeAttachment(attachment: AttachmentEntity): AttachmentEntity {
        inTransaction {
            val tickHlc = hlcClock.tick()
            db.attachmentDao().upsert(attachment)
            val payload = SyncedFields.attachment(attachment).mapValues { FieldWrite(it.value, tickHlc.raw) }
            val clocks = payload.keys.map { field ->
                SyncFieldClockEntity("attachments", attachment.id, field, tickHlc.raw)
            }
            db.syncFieldClockDao().upsertAll(clocks)
            enqueueOutbox("attachments", attachment.id, Operation.UPSERT, json.encodeToString(payload))
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("attachments", attachment.id, Operation.UPSERT)
        return attachment
    }

    suspend fun deleteAttachment(attachmentId: String) {
        inTransaction {
            val tickHlc = hlcClock.tick()
            val nowIso = clock.nowIso()
            writeTombstone(
                "attachments",
                attachmentId,
                tickHlc,
                nowIso,
                db.attachmentDao().getById(attachmentId)?.let(SyncedFields::attachment),
            )
            enqueueOutbox("attachments", attachmentId, Operation.DELETE, deletePayload(tickHlc))
            db.attachmentDao().deleteById(attachmentId)
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("attachments", attachmentId, Operation.DELETE)
    }

    suspend fun writeComment(comment: CommentEntity): CommentEntity {
        inTransaction {
            val tickHlc = hlcClock.tick()
            db.commentDao().upsert(comment)
            val payload = mapOf(
                "task_id" to FieldWrite(JsonPrimitive(comment.taskId), tickHlc.raw),
                "body" to FieldWrite(JsonPrimitive(comment.body), tickHlc.raw),
                "author_name" to FieldWrite(JsonPrimitive(comment.authorName), tickHlc.raw),
            )
            val clocks = payload.keys.map { field ->
                SyncFieldClockEntity("comments", comment.id, field, tickHlc.raw)
            }
            db.syncFieldClockDao().upsertAll(clocks)
            enqueueOutbox("comments", comment.id, Operation.UPSERT, json.encodeToString(payload))
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("comments", comment.id, Operation.UPSERT)
        return comment
    }

    suspend fun writePomodoroSession(session: PomodoroSessionEntity): PomodoroSessionEntity {
        inTransaction {
            val tickHlc = hlcClock.tick()
            db.pomodoroSessionDao().upsert(session)
            val payload = mapOf(
                "type" to FieldWrite(JsonPrimitive(session.type), tickHlc.raw),
                "duration_seconds" to FieldWrite(JsonPrimitive(session.durationSeconds), tickHlc.raw),
                "started_at" to FieldWrite(JsonPrimitive(session.startedAt), tickHlc.raw),
            )
            val clocks = payload.keys.map { field ->
                SyncFieldClockEntity("pomodoro_sessions", session.id, field, tickHlc.raw)
            }
            db.syncFieldClockDao().upsertAll(clocks)
            enqueueOutbox("pomodoro_sessions", session.id, Operation.UPSERT, json.encodeToString(payload))
            db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
            pruneOutboxIfNeeded()
        }
        notifyCommitted("pomodoro_sessions", session.id, Operation.UPSERT)
        return session
    }

    suspend fun writeSetting(key: String, value: String) {
        val isSynced = SYNCED_SETTINGS_ALLOWLIST.contains(key)
        if (isSynced) {
            inTransaction {
                val tickHlc = hlcClock.tick()
                db.settingDao().upsert(SettingEntity(key, value))
                val payload = mapOf("value" to FieldWrite(JsonPrimitive(value), tickHlc.raw))
                db.syncFieldClockDao().upsert(SyncFieldClockEntity("settings", key, "value", tickHlc.raw))
                enqueueOutbox("settings", key, Operation.UPSERT, json.encodeToString(payload))
                db.syncLocalStateDao().set(SyncLocalStateEntity(id = 1, lastHlc = tickHlc.raw))
                pruneOutboxIfNeeded()
            }
            notifyCommitted("settings", key, Operation.UPSERT)
        } else {
            inTransaction {
                db.settingDao().upsert(SettingEntity(key, value))
            }
        }
    }

    suspend fun writeNotification(item: NotificationHistoryEntity) {
        db.notificationHistoryDao().upsert(item)
    }

    suspend fun markNotificationRead(id: String, readAt: String) {
        db.notificationHistoryDao().markAsRead(id, readAt)
    }

    suspend fun markAllNotificationsRead(readAt: String) {
        db.notificationHistoryDao().markAllAsRead(readAt)
    }

    suspend fun deleteNotification(id: String) {
        db.notificationHistoryDao().deleteById(id)
    }

    suspend fun clearNotifications() {
        db.notificationHistoryDao().clearAll()
    }

    suspend fun purgeNotifications(cutoffIso: String) {
        db.notificationHistoryDao().purgeOlderThan(cutoffIso)
    }

    suspend fun writeModule(module: ModuleEntity) {
        db.moduleDao().upsert(module)
    }

    suspend fun writeReminderDeviceState(state: ReminderDeviceStateEntity) {
        db.reminderDeviceStateDao().upsert(state)
    }

    suspend fun incrementTaskPomodoroCount(taskId: String) {
        inTransaction {
            db.taskDao().incrementPomodoroCount(taskId)
        }
    }

    suspend fun updateTaskPomodoroCount(taskId: String, count: Int) {
        inTransaction {
            db.taskDao().updatePomodoroCount(taskId, count)
        }
    }

    suspend fun purgeTaskHistory(cutoffIso: String) {
        db.taskHistoryDao().purgeOlderThan(cutoffIso)
    }

    suspend fun writeLocalIdentity(identity: LocalIdentityEntity): LocalIdentityEntity {
        inTransaction {
            db.localIdentityDao().upsert(identity)
        }
        return identity
    }

    // --- Private helpers ---

    /**
     * Runs [block] in one IMMEDIATE write transaction on the driver connection.
     *
     * The database is built with BundledSQLiteDriver, so the legacy androidx.room.withTransaction
     * (which calls beginTransaction() and needs a SupportSQLiteOpenHelper) throws IllegalStateException.
     * DAO calls made inside [block] join this transaction because they share the coroutine's connection.
     */
    private suspend fun <R> inTransaction(block: suspend () -> R): R {
        hlcClock.bindToIdentity(db) // outside the transaction: it reads the database
        return db.inWriteTransaction(block)
    }

    /**
     * A link between two rows has one field, "present", so that it has a clock like everything else: a re-add after a
     * delete on the other device beats the tombstone only if it carries a newer clock (ADR-A18).
     */
    private suspend fun writePresence(entity: String, key: String, hlc: Hlc) {
        db.syncFieldClockDao().upsert(SyncFieldClockEntity(entity, key, "present", hlc.raw))
        val payload = SyncedFields.PRESENT.mapValues { FieldWrite(it.value, hlc.raw) }
        enqueueOutbox(entity, key, Operation.UPSERT, json.encodeToString(payload))
    }

    /**
     * Puts every synced row, with the clocks it already has, and every tombstone into the outbox again, so a computer
     * that never saw them receives them as ordinary changes: the "full snapshot" of SYNC.md section 8 for a first
     * pairing. The outbox only holds what changed since the phone last synced with any computer, so rows from before
     * (or from a computer that was since unpaired) never reach a new one otherwise. Nothing is stamped anew: a row the
     * receiver already has with a newer clock keeps it, and sending it twice changes nothing (the merge is idempotent).
     * Parents come before the rows that point at them. Returns how many entries were queued.
     */
    suspend fun queueSnapshot(): Int = inTransaction {
        var queued = 0
        db.areaDao().getAll().forEach { queued += queueRow("areas", it.id, SyncedFields.area(it)) }
        db.projectDao().getAll().forEach { queued += queueRow("projects", it.id, SyncedFields.project(it)) }
        db.sectionDao().getAll().forEach { queued += queueRow("sections", it.id, SyncedFields.section(it)) }
        db.tagDao().getAll().forEach { queued += queueRow("tags", it.id, SyncedFields.tag(it)) }
        queued += queueTasksParentsFirst()
        db.milestoneDao().getAll().forEach { queued += queueRow("milestones", it.id, SyncedFields.milestone(it)) }
        db.reminderDao().getAll().forEach { queued += queueRow("reminders", it.id, SyncedFields.reminder(it)) }
        db.attachmentDao().getAll().forEach { queued += queueRow("attachments", it.id, SyncedFields.attachment(it)) }
        db.taskTagDao().getAll().forEach { queued += queueLink("task_tags", "${it.taskId}|${it.tagId}") }
        db.taskDependencyDao().getAllDependencyPairs().forEach {
            queued += queueLink("task_dependencies", "${it.taskId}|${it.dependsOnId}")
        }
        db.syncTombstoneDao().getAll().forEach {
            enqueueOutbox(it.entity, it.entityId, Operation.DELETE, deletePayload(Hlc.parse(it.hlc)))
            queued++
        }
        // no pruneOutboxIfNeeded() here: it would cut the entries just queued if the phone holds more than the cap
        queued
    }

    /** One row with the clocks it already has; returns 1. */
    private suspend fun queueRow(entity: String, id: String, fields: Map<String, JsonElement>): Int {
        val stored = db.syncFieldClockDao().getClocksForEntity(entity, id).associate { it.field to it.hlc }
        val payload = fields.mapValues { (field, value) ->
            // a field with no clock of its own takes its group's, or the seed (anything a person does later beats it)
            val clock = stored[field]
                ?: MergeGroups.getGroupFields(entity, field).firstNotNullOfOrNull { stored[it] }
                ?: Hlc.SEED_RAW
            FieldWrite(value, clock)
        }
        enqueueOutbox(entity, id, Operation.UPSERT, json.encodeToString(payload))
        return 1
    }

    /** A link between two rows, with the clock of its "present" field; returns 1. */
    private suspend fun queueLink(entity: String, key: String): Int {
        val clock = db.syncFieldClockDao().getClock(entity, key, "present")?.hlc ?: Hlc.SEED_RAW
        val payload = SyncedFields.PRESENT.mapValues { FieldWrite(it.value, clock) }
        enqueueOutbox(entity, key, Operation.UPSERT, json.encodeToString(payload))
        return 1
    }

    /** Every task, a subtask after the task it hangs under (a computer parks one that comes first anyway). */
    private suspend fun queueTasksParentsFirst(): Int {
        var queued = 0
        val sent = mutableSetOf<String>()
        var rest = db.taskDao().getAll()
        while (rest.isNotEmpty()) {
            val (ready, waiting) = rest.partition { it.parentTaskId == null || it.parentTaskId in sent }
            // nothing is ready: a cycle or an orphan, sent anyway in the order found
            val batch = ready.ifEmpty { waiting }
            batch.forEach {
                queued += queueRow("tasks", it.id, SyncedFields.task(it))
                sent += it.id
            }
            rest = if (ready.isEmpty()) emptyList() else waiting
        }
        return queued
    }

    /** What a delete puts in the outbox: its clock, which the peer needs to compare with its own writes. */
    private fun deletePayload(hlc: Hlc): String = JsonObject(mapOf("delete_hlc" to JsonPrimitive(hlc.raw))).toString()

    private suspend fun enqueueOutbox(entity: String, entityId: String, operation: Operation, payload: String) {
        db.syncQueueDao().enqueue(
            SyncQueueEntity(
                id = idGenerator.randomId(),
                operation = if (operation == Operation.UPSERT) "upsert" else "delete",
                entity = entity,
                entityId = entityId,
                payload = payload,
                createdAt = clock.nowIso(),
            ),
        )
    }

    private suspend fun pruneOutboxIfNeeded() {
        val count = db.syncQueueDao().count()
        if (count > MAX_OUTBOX_CAP) {
            db.syncQueueDao().pruneOldest(MAX_OUTBOX_CAP)
        }
    }

    private fun computeTaskChangedFields(old: TaskEntity?, new: TaskEntity): Set<String> {
        if (old == null) {
            // New task: all defined fields are changed
            val allFields = mutableSetOf<String>()
            for (f in SyncedFields.TASK_FIELDS) {
                if (SyncedFields.taskValue(new, f) !is JsonNull) {
                    allFields.addAll(MergeGroups.getGroupFields("tasks", f))
                }
            }
            return allFields
        }

        val changed = mutableSetOf<String>()
        for (f in SyncedFields.TASK_FIELDS) {
            val oldVal = SyncedFields.taskValue(old, f)
            val newVal = SyncedFields.taskValue(new, f)
            if (oldVal != newVal) {
                changed.addAll(MergeGroups.getGroupFields("tasks", f))
            }
        }
        return changed
    }
}
