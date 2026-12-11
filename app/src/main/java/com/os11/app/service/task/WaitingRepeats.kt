package com.os11.app.service.task

import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.repository.TaskRepository
import com.os11.domain.logic.recurrence.RepeatTime
import com.os11.domain.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId

/** A sleeping phone stops the countdown, so the clock is read again at least this often. */
private const val LONGEST_WAIT_MS = 15_000L

fun TaskEntity.repeatMoment(): LocalDateTime? = RepeatTime.moment(recurrenceRule, dueDate, dueTime, allDay)

/**
 * The repeating tasks whose time has not come yet (SYNC.md, "Repeating tasks with a time"). Sends a new list when
 * one of them reaches its time.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun TaskRepository.observeWaitingRepeats(clock: Clock): Flow<List<TaskEntity>> =
    observeTimedRepeats().transformLatest { repeats ->
        while (true) {
            val now = clock.nowInstant().atZone(ZoneId.systemDefault()).toLocalDateTime()
            val waiting = repeats.filter { it.repeatMoment()?.isAfter(now) == true }
            emit(waiting)
            val next = waiting.mapNotNull { it.repeatMoment() }.minOrNull() ?: break
            delay(Duration.between(now, next).toMillis().coerceIn(1L, LONGEST_WAIT_MS))
        }
    }.distinctUntilChanged()

/** The same list without the tasks that are still waiting, or their subtasks. */
fun Flow<List<TaskItem>>.withoutWaiting(waiting: Flow<List<TaskEntity>>): Flow<List<TaskItem>> =
    combine(this, waiting) { tasks, hidden ->
        val ids = hidden.mapTo(HashSet()) { it.id }
        if (ids.isEmpty()) tasks else tasks.filterNot { it.id in ids || it.parentTaskId in ids }
    }
