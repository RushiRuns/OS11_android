package com.os11.app.platform.network

import android.content.Context
import android.net.ConnectivityManager
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetwork

@RunWith(RobolectricTestRunner::class)
class ConnectivityNetworkEventsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    @Test
    fun `a network that is not metered appearing is passed on, and one request is registered`() = runTest {
        ConnectivityNetworkEvents(context).unmeteredAvailable().test {
            val callbacks = shadowOf(manager).networkCallbacks
            assertEquals(1, callbacks.size)

            callbacks.first().onAvailable(ShadowNetwork.newInstance(7))

            awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the callback is removed when nobody is listening any more`() = runTest {
        ConnectivityNetworkEvents(context).unmeteredAvailable().test {
            assertEquals(1, shadowOf(manager).networkCallbacks.size)
            cancelAndIgnoreRemainingEvents()
        }

        assertTrue(shadowOf(manager).networkCallbacks.isEmpty())
    }
}
