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
        "workspace_id" to JsonPrimitive(area.workspaceId),
        "name" to JsonPrimitive(area.name),
        "icon" to JsonPrimitive(area.icon),
        "color" to JsonPrimitive(area.color),
        "sort_order" to JsonPrimitive(area.sortOrder),
        "is_default" to JsonPrimitive(area.isDefault),
    )

    fun project(project: ProjectEntity): Map<String, JsonElement> = mapOf(
        "workspace_id" to JsonPrimitive(project.workspaceId),
        "area_id" to JsonPrimitive(project.areaId),
        "name" to JsonPrimitive(project.name),
        "description" to JsonPrimitive(project.description),
        "color" to JsonPrimitive(project.color),
        "icon" to JsonPrimitive(project.icon),
        "status" to JsonPrimitive(project.status),
        "due_date" to JsonPrimitive(project.dueDate),
        "default_view" to JsonPrimitive(project.defaultView),
        "is_someday" to JsonPrimitive(project.isSomeday),
        "reviewed_at" to JsonPrimitive(project.reviewedAt),
        "sort_order" to JsonPrimitive(project.sortOrder),
    )

    fun section(section: SectionEntity): Map<String, JsonElement> = mapOf(
        "project_id" to JsonPrimitive(section.projectId),
        "name" to JsonPrimitive(section.name),
        "sort_order" to JsonPrimitive(section.sortOrder),
    )

    fun tag(tag: TagEntity): Map<String, JsonElement> = mapOf(
        "name" to JsonPrimitive(tag.name),
        "color" to JsonPrimitive(tag.color),
        "parent_tag_id" to JsonPrimitive(tag.parentTagId),
        "sort_order" to JsonPrimitive(tag.sortOrder),
    )

    fun milestone(milestone: MilestoneEntity): Map<String, JsonElement> = mapOf(
        "project_id" to JsonPrimitive(milestone.projectId),
        "title" to JsonPrimitive(milestone.title),
        "due_date" to JsonPrimitive(milestone.dueDate),
        "is_completed" to JsonPrimitive(milestone.isCompleted),
        "sort_order" to JsonPrimitive(milestone.sortOrder),
    )

    fun reminder(reminder: ReminderEntity): Map<String, JsonElement> = mapOf(
        "task_id" to JsonPrimitive(reminder.taskId),
        "remind_at" to JsonPrimitive(reminder.remindAt),
    )

    fun attachment(attachment: AttachmentEntity): Map<String, JsonElement> = mapOf(
        "task_id" to JsonPrimitive(attachment.taskId),
        "filename" to JsonPrimitive(attachment.filename),
        "original_name" to JsonPrimitive(attachment.originalName),
        "mime_type" to JsonPrimitive(attachment.mimeType),
        "size_bytes" to JsonPrimitive(attachment.sizeBytes),
        "is_link" to JsonPrimitive(attachment.isLink),
        "link_url" to JsonPrimitive(attachment.linkUrl),
    )

    /** A link between two rows (`task_tags`, `task_dependencies`) has one field: that it is there. */
    val PRESENT: Map<String, JsonElement> = mapOf("present" to JsonPrimitive(true))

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
