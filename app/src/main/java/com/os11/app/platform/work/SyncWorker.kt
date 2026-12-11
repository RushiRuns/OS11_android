package com.os11.app.platform.work

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.os11.app.data.sync.BackgroundSync
import com.os11.app.data.sync.SyncScheduler
import com.os11.app.service.reminder.ReminderService
import com.os11.domain.logic.sync.SyncTriggerPolicy
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs one short sync session with every paired computer (SYNC.md section 10). Used for the periodic job and for the
 * one-time requests. A failure is recorded where the Sync screen shows it, and the next trigger is the retry; except
 * for a session that was cut off after the computer was reached, WorkManager is told "success", because its own
 * backoff would only repeat a failed search for a sleeping PC (see [BackgroundSync.shouldRetry]).
 * No foreground service and no wake lock: the job runs only while the system lets it.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface SyncWorkerEntryPoint {
        fun backgroundSync(): BackgroundSync
        fun reminderService(): ReminderService
    }

    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(applicationContext, SyncWorkerEntryPoint::class.java)
        val results = entryPoint.backgroundSync().runAll()
        // Changes from the computer can move the next reminder or repeat time
        entryPoint.reminderService().reconcileAlarms()
        // Only a session that was cut off is tried again (WorkManager's own backoff, 30 s and doubling, at most 3
        // times); everything else is a success as far as WorkManager is concerned.
        return if (BackgroundSync.shouldRetry(results.values, runAttemptCount)) Result.retry() else Result.success()
    }

    companion object {
        const val PERIODIC_NAME = "os11_sync_periodic"
        const val SOON_NAME = "os11_sync_soon"
    }
}

/** [SyncScheduler] on WorkManager. Every request needs a network that is not metered. */
@Singleton
class WorkManagerSyncScheduler @Inject constructor(@param:ApplicationContext private val context: Context) :
    SyncScheduler {
    private val unmetered = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()

    /** The 15-minute job, as it is handed to WorkManager. Separate so that a test can read it without WorkManager. */
    internal fun periodicRequest(): PeriodicWorkRequest =
        PeriodicWorkRequestBuilder<SyncWorker>(SyncTriggerPolicy.PERIODIC_MINUTES, TimeUnit.MINUTES)
            .setConstraints(unmetered)
            .build()

    /**
     * One short session as soon as there is a network that is not metered. Expedited only where it needs no
     * foreground service (Android 12 and later); older phones run it as a normal job. If the system's quota for
     * expedited jobs is used up it runs as a normal job too.
     */
    internal fun soonRequest(expedited: Boolean): OneTimeWorkRequest {
        val builder = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(unmetered)
        if (expedited) builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        return builder.build()
    }

    override fun schedulePeriodic() {
        // UPDATE, not KEEP: a new version of the app can change the job, and an already-scheduled one keeps its timing.
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(SyncWorker.PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, periodicRequest())
    }

    override fun requestSoon() {
        val request = soonRequest(expedited = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        // Appended, never replacing: a request made while a session runs waits for it instead of cutting it off.
        WorkManager.getInstance(context)
            .enqueueUniqueWork(SyncWorker.SOON_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    override fun cancelAll() {
        val work = WorkManager.getInstance(context)
        work.cancelUniqueWork(SyncWorker.PERIODIC_NAME)
        work.cancelUniqueWork(SyncWorker.SOON_NAME)
    }
}
