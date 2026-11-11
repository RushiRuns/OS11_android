package com.os11.app.service.goal

import com.os11.app.data.repository.OkrRepository
import com.os11.app.service.settings.SettingsService
import com.os11.domain.time.Clock
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Completing a task that is linked to a habit key result counts as doing the habit today (the desktop does the same).
 * Only the task's own link counts, not a link through its project, and only while the goal is active. It never
 * un-ticks: completing again leaves the day ticked, and un-completing the task leaves the tick, as on the desktop.
 *
 * Best effort: a failure here must never stop the task from being completed.
 */
@Singleton
@Suppress("TooGenericExceptionCaught")
class HabitAutoTick @Inject constructor(
    private val repository: OkrRepository,
    private val settingsService: SettingsService,
    private val clock: Clock,
) {
    suspend fun onCompleted(taskIds: Collection<String>) {
        try {
            val today = settingsService.calculateLogicalToday()
            for (taskId in taskIds) {
                val habit = repository.activeHabitOfTask(taskId) ?: continue
                repository.tickHabit(habit, today, clock.nowIso())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The task is already completed; skip the tick rather than fail the completion.
        }
    }
}
