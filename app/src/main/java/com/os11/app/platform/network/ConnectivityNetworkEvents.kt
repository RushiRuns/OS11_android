package com.os11.app.platform.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.os11.app.data.sync.NetworkEvents
import com.os11.app.data.sync.UnmeteredNetwork
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tells the sync triggers that a network that is not metered has appeared (SYNC.md section 10). The request asks
 * only for "not metered": a home Wi-Fi without internet is still a place the computer can be, and a phone hotspot
 * (metered) is not. The callback is registered only while someone collects, and removed when they stop. It lives
 * and dies with the app's process; the periodic job covers the time the process is gone.
 */
@Singleton
class ConnectivityNetworkEvents @Inject constructor(@param:ApplicationContext private val context: Context) :
    NetworkEvents,
    UnmeteredNetwork {
    @Suppress("TooGenericExceptionCaught")
    override fun isUp(): Boolean = try {
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == false
    } catch (_: RuntimeException) {
        false
    }

    override fun unmeteredAvailable(): Flow<Unit> = callbackFlow {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(Unit)
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            .build()
        val registered = manager != null && register(manager, request, callback)
        // A phone that cannot be watched is not an error: the periodic job still runs.
        if (!registered) close()
        awaitClose { if (registered) unregister(manager, callback) }
    }.conflate()

    @Suppress("TooGenericExceptionCaught")
    private fun register(
        manager: ConnectivityManager,
        request: NetworkRequest,
        callback: ConnectivityManager.NetworkCallback,
    ): Boolean = try {
        manager.registerNetworkCallback(request, callback)
        true
    } catch (_: RuntimeException) {
        false
    }

    @Suppress("TooGenericExceptionCaught")
    private fun unregister(manager: ConnectivityManager?, callback: ConnectivityManager.NetworkCallback) {
        try {
            manager?.unregisterNetworkCallback(callback)
        } catch (_: RuntimeException) {
            // Already unregistered.
        }
    }
}
