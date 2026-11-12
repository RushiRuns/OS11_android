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
 * The reverse of [SyncedFields]: lays fields that arrived from a peer over a stored row (or over a new one). An
 * unknown field is ignored, so a newer peer that syncs a column this build does not know cannot break an older one.
 */
@Suppress("TooManyFunctions")
internal object SyncedFieldWriters {
    private fun JsonElement.text(): String? = if (this is JsonNull) null else (this as? JsonPrimitive)?.content
    private fun JsonElement.int(): Int? = text()?.toIntOrNull()
    private fun JsonElement.long(): Long? = text()?.toLongOrNull()
    private fun JsonElement.double(): Double? = text()?.toDoubleOrNull()
    private fun JsonElement.bool(): Boolean = text() == "true"

    fun task(base: TaskEntity, fields: Map<String, JsonElement>): TaskEntity =
        fields.entries.fold(base) { t, (field, v) -> taskField(t, field, v) }

    @Suppress("CyclomaticComplexMethod")
    private fun taskField(t: TaskEntity, field: String, v: JsonElement): TaskEntity = when (field) {
        "title" -> t.copy(title = v.text() ?: t.title)
        "notes" -> t.copy(notes = v.text())
        "workspace_id" -> t.copy(workspaceId = v.text() ?: t.workspaceId)
        "area_id" -> t.copy(areaId = v.text())
        "project_id" -> t.copy(projectId = v.text())
        "section_id" -> t.copy(sectionId = v.text())
        "parent_task_id" -> t.copy(parentTaskId = v.text())
        "due_date" -> t.copy(dueDate = v.text())
        "due_time" -> t.copy(dueTime = v.text())
        "all_day" -> t.copy(allDay = v.bool())
        "recurrence_rule" -> t.copy(recurrenceRule = v.text())
        "recurrence_basis" -> t.copy(recurrenceBasis = v.text())
        "priority" -> t.copy(priority = v.int() ?: t.priority)
        "is_starred" -> t.copy(isStarred = v.bool())
        "is_completed" -> t.copy(isCompleted = v.bool())
        "completed_at" -> t.copy(completedAt = v.text())
        "estimated_minutes" -> t.copy(estimatedMinutes = v.int())
        "sort_order" -> t.copy(sortOrder = v.double() ?: t.sortOrder)
        "my_day_date" -> t.copy(myDayDate = v.text())
        "scheduled_start_min" -> t.copy(scheduledStartMin = v.int())
        "scheduled_duration_min" -> t.copy(scheduledDurationMin = v.int())
        "bucket" -> t.copy(bucket = v.text())
        "waiting_on" -> t.copy(waitingOn = v.text())
        "waiting_since" -> t.copy(waitingSince = v.text())
        "follow_up_date" -> t.copy(followUpDate = v.text())
        "reviewed_at" -> t.copy(reviewedAt = v.text())
        "is_trashed" -> t.copy(isTrashed = v.bool())
        "trashed_at" -> t.copy(trashedAt = v.text())
        else -> t
    }

    fun area(base: AreaEntity, fields: Map<String, JsonElement>): AreaEntity = fields.entries.fold(base) { a, (f, v) ->
        when (f) {
            "workspace_id" -> a.copy(workspaceId = v.text() ?: a.workspaceId)
            "name" -> a.copy(name = v.text() ?: a.name)
            "icon" -> a.copy(icon = v.text())
            "color" -> a.copy(color = v.text())
            "sort_order" -> a.copy(sortOrder = v.double() ?: a.sortOrder)
            "is_default" -> a.copy(isDefault = v.bool())
            else -> a
        }
    }

    @Suppress("CyclomaticComplexMethod")
    fun project(base: ProjectEntity, fields: Map<String, JsonElement>): ProjectEntity =
        fields.entries.fold(base) { p, (f, v) ->
            when (f) {
                "workspace_id" -> p.copy(workspaceId = v.text() ?: p.workspaceId)
                "area_id" -> p.copy(areaId = v.text())
                "name" -> p.copy(name = v.text() ?: p.name)
                "description" -> p.copy(description = v.text())
                "color" -> p.copy(color = v.text())
                "icon" -> p.copy(icon = v.text())
                "status" -> p.copy(status = v.text() ?: p.status)
                "due_date" -> p.copy(dueDate = v.text())
                "default_view" -> p.copy(defaultView = v.text() ?: p.defaultView)
                "is_someday" -> p.copy(isSomeday = v.bool())
                "reviewed_at" -> p.copy(reviewedAt = v.text())
                "sort_order" -> p.copy(sortOrder = v.double() ?: p.sortOrder)
                else -> p
            }
        }

    fun section(base: SectionEntity, fields: Map<String, JsonElement>): SectionEntity =
        fields.entries.fold(base) { s, (f, v) ->
            when (f) {
                "project_id" -> s.copy(projectId = v.text() ?: s.projectId)
                "name" -> s.copy(name = v.text() ?: s.name)
                "sort_order" -> s.copy(sortOrder = v.double() ?: s.sortOrder)
                else -> s
            }
        }

    fun tag(base: TagEntity, fields: Map<String, JsonElement>): TagEntity = fields.entries.fold(base) { t, (f, v) ->
        when (f) {
            "name" -> t.copy(name = v.text() ?: t.name)
            "color" -> t.copy(color = v.text())
            "parent_tag_id" -> t.copy(parentTagId = v.text())
            "sort_order" -> t.copy(sortOrder = v.double() ?: t.sortOrder)
            else -> t
        }
    }

    fun milestone(base: MilestoneEntity, fields: Map<String, JsonElement>): MilestoneEntity =
        fields.entries.fold(base) { m, (f, v) ->
            when (f) {
                "project_id" -> m.copy(projectId = v.text() ?: m.projectId)
                "title" -> m.copy(title = v.text() ?: m.title)
                "due_date" -> m.copy(dueDate = v.text() ?: m.dueDate)
                "is_completed" -> m.copy(isCompleted = v.bool())
                "sort_order" -> m.copy(sortOrder = v.double() ?: m.sortOrder)
                else -> m
            }
        }

    fun reminder(base: ReminderEntity, fields: Map<String, JsonElement>): ReminderEntity =
        fields.entries.fold(base) { r, (f, v) ->
            when (f) {
                "task_id" -> r.copy(taskId = v.text() ?: r.taskId)
                "remind_at" -> r.copy(remindAt = v.text() ?: r.remindAt)
                else -> r
            }
        }

    fun attachment(base: AttachmentEntity, fields: Map<String, JsonElement>): AttachmentEntity =
        fields.entries.fold(base) { a, (f, v) ->
            when (f) {
                "task_id" -> a.copy(taskId = v.text() ?: a.taskId)
                "filename" -> a.copy(filename = v.text() ?: a.filename)
                "original_name" -> a.copy(originalName = v.text() ?: a.originalName)
                "mime_type" -> a.copy(mimeType = v.text() ?: a.mimeType)
                "size_bytes" -> a.copy(sizeBytes = v.long() ?: a.sizeBytes)
                "is_link" -> a.copy(isLink = v.bool())
                "link_url" -> a.copy(linkUrl = v.text())
                else -> a
            }
        }
}
