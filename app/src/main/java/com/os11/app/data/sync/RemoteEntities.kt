package com.os11.app.data.sync

import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.AreaEntity
import com.os11.app.data.db.entities.AttachmentEntity
import com.os11.app.data.db.entities.MilestoneEntity
import com.os11.app.data.db.entities.ProjectEntity
import com.os11.app.data.db.entities.ReminderEntity
import com.os11.app.data.db.entities.SectionEntity
import com.os11.app.data.db.entities.SettingEntity
import com.os11.app.data.db.entities.TagEntity
import com.os11.app.data.db.entities.TaskDependencyEntity
import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.db.entities.TaskTagEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** A row another row points at that this device does not have (yet). */
internal data class Dependency(val entity: String, val id: String)

/** A row removed together with its parent, with the fields it had. */
internal class Child(val entity: String, val id: String, val fields: Map<String, JsonElement>)

/** Whether a row exists on this device. */
internal typealias Exists = suspend (entity: String, id: String) -> Boolean

/**
 * One synced table as the remote writer sees it: read the synced fields of a stored row, store fields that arrived,
 * remove a row, and say which row it points at that is missing. Each adapter is a few lines over its DAO; the field
 * definitions are in [SyncedFields] and [SyncedFieldWriters].
 */
internal interface RemoteEntity {
    val name: String

    /**
     * The fields a new row cannot exist without (a task's title, a project's name). A change that has not all of them
     * for a row this device has never seen is only part of it (the rest, the creation, may still come): it waits
     * instead of making an empty row.
     */
    val requiredFields: Set<String> get() = emptySet()

    /**
     * False for a change that must not be applied at all, and must leave no clock behind either (a setting that is
     * not on the allowlist, a value that is not JSON text): checked before anything is decided or recorded.
     */
    fun accepts(id: String, values: Map<String, JsonElement>): Boolean = true

    /** The synced fields of the stored row, null when there is none. */
    suspend fun load(id: String): Map<String, JsonElement>?

    /** Creates the row from [fields], or lays them over the stored row. */
    suspend fun save(id: String, fields: Map<String, JsonElement>, nowIso: String)

    suspend fun remove(id: String)

    /** The first row that [fields] point at and that is not here, or null. */
    suspend fun missingParent(id: String, fields: Map<String, JsonElement>, exists: Exists): Dependency?

    /** Rows that go with this one when it is deleted (the data layer's own delete does the same). */
    suspend fun children(id: String): List<Child> = emptyList()
}

private fun JsonElement?.asText(): String? = if (this == null ||
    this is JsonNull
) {
    null
} else {
    (this as? JsonPrimitive)?.content
}

private suspend fun firstMissing(exists: Exists, vararg refs: Pair<String, String?>): Dependency? {
    for ((entity, id) in refs) {
        if (id != null && !exists(entity, id)) return Dependency(entity, id)
    }
    return null
}

/** The entities that sync, looked up by table name. */
internal class RemoteEntities(db: OS11Database, files: AttachmentFiles? = null) {
    private val byName: Map<String, RemoteEntity> = listOf(
        WorkspaceRef(db), TaskRemote(db, files), AreaRemote(db), ProjectRemote(db), SectionRemote(db), TagRemote(db),
        MilestoneRemote(db), ReminderRemote(db), AttachmentRemote(db, files), TaskTagRemote(db),
        TaskDependencyRemote(db), SettingRemote(db),
    ).associateBy { it.name }

    fun get(name: String): RemoteEntity? = byName[name]

    val exists: Exists = { entity, id -> byName[entity]?.load(id) != null }
}

/** Workspaces are not synced yet (one fixed default); they only have to exist for the rows that point at them. */
private class WorkspaceRef(private val db: OS11Database) : RemoteEntity {
    override val name = "workspaces"
    override suspend fun load(id: String) = db.workspaceDao().getById(id)?.let { emptyMap<String, JsonElement>() }
    override suspend fun save(id: String, fields: Map<String, JsonElement>, nowIso: String) = Unit
    override suspend fun remove(id: String) = Unit
    override suspend fun missingParent(id: String, fields: Map<String, JsonElement>, exists: Exists): Dependency? = null
}

private class TaskRemote(private val db: OS11Database, private val files: AttachmentFiles?) : RemoteEntity {
    override val name = "tasks"
    override val requiredFields = setOf("title", "workspace_id")
    override suspend fun load(id: String) = db.taskDao().getById(id)?.let(SyncedFields::task)

    override suspend fun save(id: String, fields: Map<String, JsonElement>, nowIso: String) {
        val base = db.taskDao().getById(id) ?: TaskEntity(
            id = id,
            title = "",
            workspaceId = "",
            createdAt = nowIso,
            updatedAt = nowIso,
        )
        db.taskDao().upsert(SyncedFieldWriters.task(base, fields).copy(updatedAt = nowIso))
    }

    override suspend fun remove(id: String) {
        db.taskDao().deleteById(id)
        files?.deleteTaskFiles(id)
    }

    override suspend fun missingParent(id: String, fields: Map<String, JsonElement>, exists: Exists) = firstMissing(
        exists,
        "workspaces" to fields["workspace_id"].asText(),
        "areas" to fields["area_id"].asText(),
        "projects" to fields["project_id"].asText(),
        "sections" to fields["section_id"].asText(),
        "tasks" to fields["parent_task_id"].asText(),
    )

    override suspend fun children(id: String): List<Child> =
        db.reminderDao().getByTask(id).map { Child("reminders", it.id, SyncedFields.reminder(it)) } +
            db.attachmentDao().getByTask(id).map { Child("attachments", it.id, SyncedFields.attachment(it)) }
}

private class AreaRemote(private val db: OS11Database) : RemoteEntity {
    override val name = "areas"
    override val requiredFields = setOf("name", "workspace_id")
    override suspend fun load(id: String) = db.areaDao().getById(id)?.let(SyncedFields::area)

    override suspend fun save(id: String, fields: Map<String, JsonElement>, nowIso: String) {
        val base = db.areaDao().getById(id) ?: AreaEntity(
            id = id,
            workspaceId = "",
            name = "",
            createdAt = nowIso,
            updatedAt = nowIso,
        )
        db.areaDao().upsert(SyncedFieldWriters.area(base, fields).copy(updatedAt = nowIso))
    }

    override suspend fun remove(id: String) = db.areaDao().deleteById(id)

    override suspend fun missingParent(id: String, fields: Map<String, JsonElement>, exists: Exists) =
        firstMissing(exists, "workspaces" to fields["workspace_id"].asText())
}

private class ProjectRemote(private val db: OS11Database) : RemoteEntity {
    override val name = "projects"
    override val requiredFields = setOf("name", "workspace_id")
    override suspend fun load(id: String) = db.projectDao().getById(id)?.let(SyncedFields::project)

    override suspend fun save(id: String, fields: Map<String, JsonElement>, nowIso: String) {
        val base = db.projectDao().getById(id) ?: ProjectEntity(
            id = id,
            workspaceId = "",
            name = "",
            createdAt = nowIso,
            updatedAt = nowIso,
        )
        db.projectDao().upsert(SyncedFieldWriters.project(base, fields).copy(updatedAt = nowIso))
    }

    override suspend fun remove(id: String) = db.projectDao().deleteById(id)

    override suspend fun missingParent(id: String, fields: Map<String, JsonElement>, exists: Exists) = firstMissing(
        exists,
        "workspaces" to fields["workspace_id"].asText(),
        "areas" to fields["area_id"].asText(),
    )
}

private class SectionRemote(private val db: OS11Database) : RemoteEntity {
    override val name = "sections"
    override val requiredFields = setOf("name", "project_id")
    override suspend fun load(id: String) = db.sectionDao().getById(id)?.let(SyncedFields::section)

    override suspend fun save(id: String, fields: Map<String, JsonElement>, nowIso: String) {
        val base = db.sectionDao().getById(id) ?: SectionEntity(
            id = id,
            projectId = "",
            name = "",
            createdAt = nowIso,
            updatedAt = nowIso,
        )
        db.sectionDao().upsert(SyncedFieldWriters.section(base, fields).copy(updatedAt = nowIso))
    }

    override suspend fun remove(id: String) = db.sectionDao().deleteById(id)

    override suspend fun missingParent(id: String, fields: Map<String, JsonElement>, exists: Exists) =
        firstMissing(exists, "projects" to fields["project_id"].asText())
}

private class TagRemote(private val db: OS11Database) : RemoteEntity {
    override val name = "tags"
    override val requiredFields = setOf("name")
    override suspend fun load(id: String) = db.tagDao().getById(id)?.let(SyncedFields::tag)

    override suspend fun save(id: String, fields: Map<String, JsonElement>, nowIso: String) {
        val base = db.tagDao().getById(id) ?: TagEntity(id = id, name = "", createdAt = nowIso)
        db.tagDao().upsert(SyncedFieldWriters.tag(base, fields))
    }

    override suspend fun remove(id: String) = db.tagDao().deleteById(id)

    override suspend fun missingParent(id: String, fields: Map<String, JsonElement>, exists: Exists) =
        firstMissing(exists, "tags" to fields["parent_tag_id"].asText())
}

private class MilestoneRemote(private val db: OS11Database) : RemoteEntity {
    override val name = "milestones"
    override val requiredFields = setOf("title", "project_id")
    override suspend fun load(id: String) = db.milestoneDao().getById(id)?.let(SyncedFields::milestone)

    override suspend fun save(id: String, fields: Map<String, JsonElement>, nowIso: String) {
        val base = db.milestoneDao().getById(id) ?: MilestoneEntity(
            id = id,
            projectId = "",
            title = "",
            dueDate = "",
            createdAt = nowIso,
        )
        db.milestoneDao().upsert(SyncedFieldWriters.milestone(base, fields))
    }

    override suspend fun remove(id: String) = db.milestoneDao().deleteById(id)

    override suspend fun missingParent(id: String, fields: Map<String, JsonElement>, exists: Exists) =
        firstMissing(exists, "projects" to fields["project_id"].asText())
}

private class ReminderRemote(private val db: OS11Database) : RemoteEntity {
    override val name = "reminders"
    override val requiredFields = setOf("task_id", "remind_at")
    override suspend fun load(id: String) = db.reminderDao().getById(id)?.let(SyncedFields::reminder)

    override suspend fun save(id: String, fields: Map<String, JsonElement>, nowIso: String) {
        val base =
            db.reminderDao().getById(id) ?: ReminderEntity(id = id, taskId = "", remindAt = "", createdAt = nowIso)
        db.reminderDao().upsert(SyncedFieldWriters.reminder(base, fields))
    }

    override suspend fun remove(id: String) = db.reminderDao().deleteById(id)

    override suspend fun missingParent(id: String, fields: Map<String, JsonElement>, exists: Exists) =
        firstMissing(exists, "tasks" to fields["task_id"].asText())
}

private class AttachmentRemote(private val db: OS11Database, private val files: AttachmentFiles?) : RemoteEntity {
    override val name = "attachments"
    override val requiredFields = setOf("task_id", "filename")
    override suspend fun load(id: String) = db.attachmentDao().getById(id)?.let(SyncedFields::attachment)

    override suspend fun save(id: String, fields: Map<String, JsonElement>, nowIso: String) {
        val existing = db.attachmentDao().getById(id)
        val base = existing ?: AttachmentEntity(
            id = id,
            taskId = "",
            filename = "",
            originalName = "",
            mimeType = "",
            sizeBytes = 0,
            createdAt = nowIso,
        )
        val merged = SyncedFieldWriters.attachment(base, fields)
        // A file attachment that arrives by sync has its row first and its file after (SYNC.md section 7): not here
        // yet.
        val state = if (existing == null && !merged.isLink) "pending" else merged.blobState
        db.attachmentDao().upsert(merged.copy(blobState = state))
    }

    override suspend fun remove(id: String) {
        val row = db.attachmentDao().getById(id)
        db.attachmentDao().deleteById(id)
        if (row != null && !row.isLink) files?.deleteFile(row.taskId, row.id, row.filename)
    }

    override suspend fun missingParent(id: String, fields: Map<String, JsonElement>, exists: Exists) =
        firstMissing(exists, "tasks" to fields["task_id"].asText())
}

/** `task_tags`: the id is `taskId|tagId`, the only field is that the link is there. */
private class TaskTagRemote(private val db: OS11Database) : RemoteEntity {
    override val name = "task_tags"

    override suspend fun load(id: String): Map<String, JsonElement>? {
        val (taskId, tagId) = id.split("|")
        return if (db.taskTagDao().getTagsForTasks(listOf(taskId)).any {
                it.tagId == tagId
            }
        ) {
            SyncedFields.PRESENT
        } else {
            null
        }
    }

    override suspend fun save(id: String, fields: Map<String, JsonElement>, nowIso: String) {
        val (taskId, tagId) = id.split("|")
        db.taskTagDao().upsert(TaskTagEntity(taskId, tagId))
    }

    override suspend fun remove(id: String) {
        val (taskId, tagId) = id.split("|")
        db.taskTagDao().delete(taskId, tagId)
    }

    override suspend fun missingParent(id: String, fields: Map<String, JsonElement>, exists: Exists): Dependency? {
        val (taskId, tagId) = id.split("|")
        return firstMissing(exists, "tasks" to taskId, "tags" to tagId)
    }
}

/** `task_dependencies`: the id is `taskId|dependsOnId`. */
private class TaskDependencyRemote(private val db: OS11Database) : RemoteEntity {
    override val name = "task_dependencies"

    override suspend fun load(id: String): Map<String, JsonElement>? {
        val (taskId, dependsOnId) = id.split("|")
        return if (dependsOnId in db.taskDependencyDao().getDependenciesForTask(taskId)) SyncedFields.PRESENT else null
    }

    override suspend fun save(id: String, fields: Map<String, JsonElement>, nowIso: String) {
        val (taskId, dependsOnId) = id.split("|")
        db.taskDependencyDao().upsert(TaskDependencyEntity(taskId, dependsOnId))
    }

    override suspend fun remove(id: String) {
        val (taskId, dependsOnId) = id.split("|")
        db.taskDependencyDao().delete(taskId, dependsOnId)
    }

    override suspend fun missingParent(id: String, fields: Map<String, JsonElement>, exists: Exists): Dependency? {
        val (taskId, dependsOnId) = id.split("|")
        return firstMissing(exists, "tasks" to taskId, "tasks" to dependsOnId)
    }
}

/**
 * `settings`: only the allowlist travels (SCHEMA.md; [TrackedWriter.SYNCED_SETTINGS_ALLOWLIST]), one field,
 * `value`, the JSON text as stored. A key that is not on the list is never accepted, whatever the peer says (it
 * could set the app lock or a path), a value that is not JSON text is ignored, and a setting is never deleted by a
 * peer.
 */
private class SettingRemote(private val db: OS11Database) : RemoteEntity {
    override val name = "settings"
    override val requiredFields = setOf("value")
    override fun accepts(id: String, values: Map<String, JsonElement>): Boolean {
        // a change without the value says nothing about it
        val validValue = values["value"]?.let { it.asText()?.let(::isJsonText) ?: false } ?: true
        return id in TrackedWriter.SYNCED_SETTINGS_ALLOWLIST && validValue
    }

    override suspend fun load(id: String) = db.settingDao().getValue(id)?.let {
        mapOf<String, JsonElement>(
            "value" to JsonPrimitive(it),
        )
    }

    override suspend fun save(id: String, fields: Map<String, JsonElement>, nowIso: String) {
        val text = fields["value"].asText() ?: return
        db.settingDao().upsert(SettingEntity(key = id, value = text))
    }

    override suspend fun remove(id: String) = Unit

    override suspend fun missingParent(id: String, fields: Map<String, JsonElement>, exists: Exists): Dependency? = null

    private fun isJsonText(text: String): Boolean = text.isNotEmpty() &&
        text.length <= MAX_VALUE_LENGTH &&
        runCatching { Json.parseToJsonElement(text) }.isSuccess

    private companion object {
        const val MAX_VALUE_LENGTH = 4096
    }
}
