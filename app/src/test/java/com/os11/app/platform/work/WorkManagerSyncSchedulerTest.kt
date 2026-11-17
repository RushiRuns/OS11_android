package com.os11.app.platform.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.OutOfQuotaPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.TimeUnit

/**
 * What the scheduler hands to WorkManager (SYNC.md section 10). WorkManager itself is not started here: its own
 * database keeps a background thread alive that Robolectric's reset leaves behind, and the next test class then fails
 * with an exception that is not its own (seen twice in a row). Where the jobs are queued (the unique names, `UPDATE`,
 * `APPEND_OR_REPLACE`) is plain arguments in the scheduler, and was read from the system's job list on a phone.
 */
@RunWith(RobolectricTestRunner::class)
class WorkManagerSyncSchedulerTest {
    private val scheduler = WorkManagerSyncScheduler(ApplicationProvider.getApplicationContext<Context>())

    @Test
    fun `the periodic job runs every 15 minutes and only on a network that is not metered`() {
        val spec = scheduler.periodicRequest().workSpec

        assertEquals(NetworkType.UNMETERED, spec.constraints.requiredNetworkType)
        assertEquals(TimeUnit.MINUTES.toMillis(15), spec.intervalDuration)
    }

    @Test
    fun `a request for a session also needs a network that is not metered`() {
        val spec = scheduler.soonRequest(expedited = false).workSpec

        assertEquals(NetworkType.UNMETERED, spec.constraints.requiredNetworkType)
        assertFalse(spec.expedited)
    }

    @Test
    fun `an expedited request falls back to a normal job when the system's quota is used up`() {
        val spec = scheduler.soonRequest(expedited = true).workSpec

        assertTrue(spec.expedited)
        assertEquals(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST, spec.outOfQuotaPolicy)
        assertEquals(NetworkType.UNMETERED, spec.constraints.requiredNetworkType)
    }

    @Test
    fun `no request carries a battery, charging or idle requirement, only the network`() {
        listOf(scheduler.periodicRequest().workSpec, scheduler.soonRequest(expedited = false).workSpec).forEach {
            assertFalse(it.constraints.requiresCharging())
            assertFalse(it.constraints.requiresBatteryNotLow())
            assertFalse(it.constraints.requiresDeviceIdle())
        }
    }
}
