package com.os11.app.service.area

import com.os11.app.data.db.entities.AreaEntity
import com.os11.app.data.repository.AreaRepository
import com.os11.app.data.repository.ProjectRepository
import com.os11.app.data.repository.TaskRepository
import com.os11.app.di.IoDispatcher
import com.os11.app.service.undo.UndoManager
import com.os11.app.service.undo.UndoToken
import com.os11.domain.id.IdGenerator
import com.os11.domain.result.AppError
import com.os11.domain.result.AppResult
import com.os11.domain.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@Suppress("TooGenericExceptionCaught")
class AreaService @Inject constructor(
    private val areaRepository: AreaRepository,
    private val projectRepository: ProjectRepository,
    private val taskRepository: TaskRepository,
    private val undoManager: UndoManager,
    private val clock: Clock,
    private val idGenerator: IdGenerator,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    fun observeAll(workspaceId: String): Flow<List<AreaEntity>> = areaRepository.observeAll(workspaceId)
    suspend fun getById(id: String): AreaEntity? = areaRepository.getById(id)

    fun observeAreaItems(workspaceId: String): Flow<List<AreaItem>> =
        areaRepository.observeAll(workspaceId).map { list ->
            list.map { it.toItem() }
        }

    suspend fun getAreaItem(id: String): AreaItem? = areaRepository.getById(id)?.toItem()

    suspend fun createArea(
        name: String,
        workspaceId: String,
        icon: String? = null,
        color: String? = null,
    ): AppResult<AreaEntity> = withContext(ioDispatcher) {
        if (name.trim().isEmpty()) {
            return@withContext AppResult.err(AppError.Validation("name", "Area name cannot be blank"))
        }

        try {
            val now = clock.nowIso()
            val area = AreaEntity(
                id = idGenerator.randomId(),
                name = name.trim(),
                workspaceId = workspaceId,
                icon = icon,
                color = color,
                createdAt = now,
                updatedAt = now,
            )
            val saved = areaRepository.save(area)
            AppResult.ok(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }

    /** Renames an area and sets its icon and color. [icon] and [color] null clear them. */
    suspend fun updateArea(id: String, name: String, icon: String?, color: String?): AppResult<UndoToken> =
        withContext(ioDispatcher) {
            if (name.trim().isEmpty()) {
                return@withContext AppResult.err(AppError.Validation("name", "Area name cannot be blank"))
            }
            try {
                val existing = areaRepository.getById(id)
                    ?: return@withContext AppResult.err(AppError.NotFound)

                areaRepository.save(
                    existing.copy(
                        name = name.trim(),
                        icon = icon?.trim()?.ifEmpty { null },
                        color = color,
                        updatedAt = clock.nowIso(),
                    ),
                )
                val token = undoManager.registerUndo("Area updated") {
                    areaRepository.save(existing)
                    AppResult.ok(Unit)
                }
                AppResult.ok(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppResult.err(AppError.Unexpected(e))
            }
        }

    /**
     * Deletes an empty area. As on the desktop, the last area cannot be deleted, and an area that still has projects
     * or tasks must be emptied first, so nothing is lost and Undo only has to bring back the area itself.
     */
    suspend fun deleteArea(id: String): AppResult<UndoToken> = withContext(ioDispatcher) {
        try {
            val existing = areaRepository.getById(id)
                ?: return@withContext AppResult.err(AppError.NotFound)

            if (areaRepository.observeAll(existing.workspaceId).first().size <= 1) {
                return@withContext AppResult.err(AppError.RuleViolation("At least one area must always exist."))
            }
            val hasProjects = projectRepository.observeByArea(id).first().isNotEmpty()
            val hasTasks = taskRepository.observeByAreaSlim(id).first().isNotEmpty()
            if (hasProjects || hasTasks) {
                return@withContext AppResult.err(
                    AppError.RuleViolation("Move or delete this area's projects and tasks first."),
                )
            }

            areaRepository.delete(id)

            val token = undoManager.registerUndo("Area deleted") {
                areaRepository.save(existing)
                AppResult.ok(Unit)
            }
            AppResult.ok(token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppResult.err(AppError.Unexpected(e))
        }
    }
}

private fun AreaEntity.toItem() = AreaItem(
    id = id,
    workspaceId = workspaceId,
    name = name,
    icon = icon,
    color = color,
    sortOrder = sortOrder,
    isDefault = isDefault,
)
