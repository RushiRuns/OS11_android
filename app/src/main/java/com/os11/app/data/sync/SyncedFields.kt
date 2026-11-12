package com.os11.app.data.sync

import com.os11.app.data.db.entities.AreaEntity
import com.os11.app.data.db.entities.AttachmentEntity
import com.os11.app.data.db.entities.MilestoneEntity
import com.os11.app.data.db.entities.ProjectEntity
import com.os11.app.data.db.entities.ReminderEntity
import com.os11.app.data.db.entities.SectionEntity
import com.os11.app.data.db.entities.TagEntity
import com.os11.app.data.db.entities.TaskEntity
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * What each entity syncs: one function per entity. The fields a write sends (`TrackedWriter.writeX`) and the fields a
 * delete keeps next to the tombstone (ADR-A18) come from the same map, so the two cannot drift apart.
 */
internal object SyncedFields {
    val TASK_FIELDS = listOf(
        "title", "notes", "workspace_id", "area_id", "project_id", "section_id", "parent_task_id",
        "due_date", "due_time", "all_day", "recurrence_rule", "recurrence_basis", "priority",
        "is_starred", "is_completed", "completed_at", "estimated_minutes", "sort_order", "my_day_date",
        "scheduled_start_min", "scheduled_duration_min", "bucket", "waiting_on", "waiting_since",
        "follow_up_date", "reviewed_at", "is_trashed", "trashed_at",
    )

    fun task(task: TaskEntity): Map<String, JsonElement> = TASK_FIELDS.associateWith { taskValue(task, it) }

    fun area(area: AreaEntity): Map<String, JsonElement> = mapOf(
        "name" to JsonPrimitive(area.name),
        "workspace_id" to JsonPrimitive(area.workspaceId),
        "sort_order" to JsonPrimitive(area.sortOrder),
    )

    fun project(project: ProjectEntity): Map<String, JsonElement> = mapOf(
        "name" to JsonPrimitive(project.name),
        "workspace_id" to JsonPrimitive(project.workspaceId),
        "status" to JsonPrimitive(project.status),
        "sort_order" to JsonPrimitive(project.sortOrder),
        "default_view" to JsonPrimitive(project.defaultView),
    )

    fun section(section: SectionEntity): Map<String, JsonElement> = mapOf(
        "name" to JsonPrimitive(section.name),
        "project_id" to JsonPrimitive(section.projectId),
        "sort_order" to JsonPrimitive(section.sortOrder),
    )

    fun tag(tag: TagEntity): Map<String, JsonElement> = mapOf(
        "name" to JsonPrimitive(tag.name),
        "sort_order" to JsonPrimitive(tag.sortOrder),
    )

    fun milestone(milestone: MilestoneEntity): Map<String, JsonElement> = mapOf(
        "title" to JsonPrimitive(milestone.title),
        "due_date" to JsonPrimitive(milestone.dueDate),
        "is_completed" to JsonPrimitive(milestone.isCompleted),
    )

    fun reminder(reminder: ReminderEntity): Map<String, JsonElement> = mapOf(
        "task_id" to JsonPrimitive(reminder.taskId),
        "remind_at" to JsonPrimitive(reminder.remindAt),
    )

    fun attachment(attachment: AttachmentEntity): Map<String, JsonElement> = buildMap {
        put("task_id", JsonPrimitive(attachment.taskId))
        put("filename", JsonPrimitive(attachment.filename))
        put("original_name", JsonPrimitive(attachment.originalName))
        put("mime_type", JsonPrimitive(attachment.mimeType))
        put("size_bytes", JsonPrimitive(attachment.sizeBytes))
        put("is_link", JsonPrimitive(attachment.isLink))
        attachment.linkUrl?.let { put("link_url", JsonPrimitive(it)) }
    }

    @Suppress("CyclomaticComplexMethod")
    fun taskValue(task: TaskEntity, field: String): JsonElement = when (field) {
        "title" -> JsonPrimitive(task.title)
        "notes" -> task.notes?.let { JsonPrimitive(it) } ?: JsonNull
        "workspace_id" -> JsonPrimitive(task.workspaceId)
        "area_id" -> task.areaId?.let { JsonPrimitive(it) } ?: JsonNull
        "project_id" -> task.projectId?.let { JsonPrimitive(it) } ?: JsonNull
        "section_id" -> task.sectionId?.let { JsonPrimitive(it) } ?: JsonNull
        "parent_task_id" -> task.parentTaskId?.let { JsonPrimitive(it) } ?: JsonNull
        "due_date" -> task.dueDate?.let { JsonPrimitive(it) } ?: JsonNull
        "due_time" -> task.dueTime?.let { JsonPrimitive(it) } ?: JsonNull
        "all_day" -> JsonPrimitive(task.allDay)
        "recurrence_rule" -> task.recurrenceRule?.let { JsonPrimitive(it) } ?: JsonNull
        "recurrence_basis" -> task.recurrenceBasis?.let { JsonPrimitive(it) } ?: JsonNull
        "priority" -> JsonPrimitive(task.priority)
        "is_starred" -> JsonPrimitive(task.isStarred)
        "is_completed" -> JsonPrimitive(task.isCompleted)
        "completed_at" -> task.completedAt?.let { JsonPrimitive(it) } ?: JsonNull
        "estimated_minutes" -> task.estimatedMinutes?.let { JsonPrimitive(it) } ?: JsonNull
        "sort_order" -> JsonPrimitive(task.sortOrder)
        "my_day_date" -> task.myDayDate?.let { JsonPrimitive(it) } ?: JsonNull
        "scheduled_start_min" -> task.scheduledStartMin?.let { JsonPrimitive(it) } ?: JsonNull
        "scheduled_duration_min" -> task.scheduledDurationMin?.let { JsonPrimitive(it) } ?: JsonNull
        "bucket" -> task.bucket?.let { JsonPrimitive(it) } ?: JsonNull
        "waiting_on" -> task.waitingOn?.let { JsonPrimitive(it) } ?: JsonNull
        "waiting_since" -> task.waitingSince?.let { JsonPrimitive(it) } ?: JsonNull
        "follow_up_date" -> task.followUpDate?.let { JsonPrimitive(it) } ?: JsonNull
        "reviewed_at" -> task.reviewedAt?.let { JsonPrimitive(it) } ?: JsonNull
        "is_trashed" -> JsonPrimitive(task.isTrashed)
        "trashed_at" -> task.trashedAt?.let { JsonPrimitive(it) } ?: JsonNull
        else -> JsonNull
    }
}
