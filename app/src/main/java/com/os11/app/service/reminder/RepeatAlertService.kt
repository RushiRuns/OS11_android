package com.os11.app.service.reminder

import com.os11.app.data.repository.SettingsRepository
import com.os11.app.data.repository.TaskRepository
import com.os11.app.platform.alarms.AlarmScheduler
import com.os11.app.platform.notifications.NotificationPlatformDispatcher
import com.os11.app.platform.notifications.OS11NotificationChannels
import com.os11.app.service.notification.NotificationService
import com.os11.app.service.task.repeatMoment
import com.os11.domain.time.Clock
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reminds the user when a repeating task with a time appears (SYNC.md, "Repeating tasks with a time"). Nothing is
 * stored as a reminder row: each device works it out from the task, so the two never make the same row twice.
 */
@Singleton
class RepeatAlertService @Inject constructor(
    private val taskRepository: TaskRepository,
    private val settingsRepository: SettingsRepository,
    private val alarmScheduler: AlarmScheduler,
    private val notificationPlatformDispatcher: NotificationPlatformDispatcher,
    private val notificationService: NotificationService,
    private val clock: Clock,
) {
    private val lock = Mutex()

    /** Reminds for every time reached since the last look, then sets the alarm for the next one. */
    suspend fun reconcile() = lock.withLock {
        val repeats = taskRepository.observeTimedRepeats().first().mapNotNull { task ->
            task.repeatMoment()?.let { task to it.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
        }
        if (repeats.isEmpty()) {
            alarmScheduler.cancelRepeatAlarm()
            return@withLock
        }

        val now = clock.wallMs()
        val last = settingsRepository.get(CHECKED_AT)?.toLongOrNull() ?: now
        // A phone that was off catches up on the last day only
        val since = maxOf(minOf(last, now), now - ONE_DAY_MS)
        settingsRepository.save(CHECKED_AT, now.toString())

        for ((task, at) in repeats) {
            // A time that was set after it had already passed is not news
            if (at <= since || at > now || changedAfter(task.updatedAt, at)) continue
            notificationPlatformDispatcher.postNotification(
                channelId = OS11NotificationChannels.CHANNEL_REMINDERS,
                notificationId = "repeat:${task.id}".hashCode(),
                title = task.title,
                content = "This repeating task is due now.",
                taskId = task.id,
            )
            notificationService.recordReminderFired(task.id, task.title)
        }

        val next = repeats.map { it.second }.filter { it > now }.minOrNull()
        if (next != null) alarmScheduler.scheduleRepeatAlarm(next) else alarmScheduler.cancelRepeatAlarm()
    }

    /** Sets the alarm again whenever such a task changes, including changes that arrive from the computer. */
    suspend fun watch() {
        taskRepository.observeTimedRepeats().distinctUntilChanged().collect { reconcile() }
    }

    private fun changedAfter(updatedAt: String, at: Long): Boolean =
        runCatching { Instant.parse(updatedAt).toEpochMilli() > at }.getOrDefault(false)

    private companion object {
        const val CHECKED_AT = "repeat_alerts_checked_at"
        const val ONE_DAY_MS = 24L * 60 * 60 * 1000
    }
}
