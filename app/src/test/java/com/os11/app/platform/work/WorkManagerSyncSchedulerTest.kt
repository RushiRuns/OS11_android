package com.os11.app.platform.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Never finishes, so a job stays queued or running whatever the test environment's network says. */
private class NeverEndingWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = awaitCancellation()
}

private class NeverEndingWorkerFactory : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker = NeverEndingWorker(appContext, workerParameters)
}

/** The real WorkManager (under Robolectric), asked what the scheduler left in it. */
@RunWith(RobolectricTestRunner::class)
class WorkManagerSyncSchedulerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scheduler = WorkManagerSyncScheduler(context)
    private val work get() = WorkManager.getInstance(context)

    @Before
    fun setUp() {
        // Unit tests have no startup provider, so WorkManager is started here, with a worker that does nothing.
        WorkManager.initialize(
            context,
            Configuration.Builder()
                .setExecutor(Executors.newSingleThreadExecutor())
                .setWorkerFactory(NeverEndingWorkerFactory())
                .build(),
        )
    }

    private fun infos(name: String): List<WorkInfo> = work.getWorkInfosForUniqueWork(name).get()

    private fun pending(name: String) = infos(name).filter { !it.state.isFinished }

    // One test on purpose: WorkManager is a process-wide singleton that does not survive Robolectric's per-test reset.
    @Test
    fun `the scheduler leaves the jobs SYNC md describes and removes them again`() {
        scheduler.schedulePeriodic()
        val periodic = pending(SyncWorker.PERIODIC_NAME).single()
        val unmetered = NetworkType.UNMETERED
        assertEquals("only when not metered", unmetered, periodic.constraints.requiredNetworkType)
        assertEquals("every 15 minutes", TimeUnit.MINUTES.toMillis(15), periodic.periodicityInfo?.repeatIntervalMillis)

        scheduler.schedulePeriodic()
        assertEquals("scheduling again leaves one job, not two", 1, pending(SyncWorker.PERIODIC_NAME).size)

        scheduler.requestSoon()
        val soon = pending(SyncWorker.SOON_NAME).first()
        assertEquals("a request too", unmetered, soon.constraints.requiredNetworkType)

        scheduler.cancelAll()
        assertTrue(pending(SyncWorker.PERIODIC_NAME).isEmpty())
        assertTrue(pending(SyncWorker.SOON_NAME).isEmpty())
    }
}
