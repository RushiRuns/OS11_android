package com.os11.app.platform.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.annotation.RequiresApi
import com.os11.domain.logic.sync.DiscoveredService
import com.os11.domain.logic.sync.DiscoveryProtocol
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The real discovery: Android's `NsdManager` browsing for `_os11-sync._tcp.` (the desktop's `bonjour-service`
 * advertisement). No permission is needed beyond the network ones already declared. Nothing here is trusted: a result
 * is only an address, and the connection checks the pinned certificate.
 */
@Singleton
class NsdDesktopDiscovery @Inject constructor(@param:ApplicationContext private val context: Context) :
    DesktopDiscovery {

    override fun discover(): Flow<DiscoveredService> = callbackFlow {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        if (nsd == null) {
            close(DiscoveryException("This phone has no network service discovery"))
            return@callbackFlow
        }
        val resolver = ServiceResolver(nsd, { ownNetworks() }) { trySend(it) }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType.orEmpty().contains(
                        SERVICE_NAME,
                        ignoreCase = true,
                    )
                ) {
                    resolver.resolve(serviceInfo)
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit

            override fun onDiscoveryStopped(serviceType: String) = Unit

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                close(DiscoveryException("The system could not start discovery (error $errorCode)"))
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        try {
            nsd.discoverServices(DiscoveryProtocol.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: IllegalArgumentException) {
            close(DiscoveryException(e.message ?: "Discovery was refused"))
        }
        awaitClose {
            // Stopping a search that never started throws; there is nothing to stop then.
            runCatching { nsd.stopServiceDiscovery(listener) }
            resolver.close()
        }
    }

    /** The networks this phone is on right now, so that addresses on its own subnet are tried first. */
    private fun ownNetworks(): List<IpNetwork> = runCatching {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        connectivity.getLinkProperties(connectivity.activeNetwork)?.linkAddresses.orEmpty()
            .map { IpNetwork(it.address, it.prefixLength) }
    }.getOrDefault(emptyList())

    private companion object {
        const val SERVICE_NAME = "_os11-sync"
    }
}

/**
 * Resolves a found service to an address and its TXT record. From Android 14 the system offers a callback that does
 * this for any number of services at once. Before that `resolveService` allows one resolve at a time (a second one
 * fails as "already active"), so they run one after another on one thread, each given a few seconds.
 */
private class ServiceResolver(
    private val nsd: NsdManager,
    private val ownNetworks: () -> List<IpNetwork>,
    private val deliver: (DiscoveredService) -> Unit,
) {
    private val queue = Executors.newSingleThreadExecutor()
    private val direct = Executor { it.run() }

    // Registered from Android 14 on and removed when they report; the ones still open when the search ends (the network
    // changed or dropped before the service answered) are removed in close(), or the system would keep them.
    private val registered: MutableSet<Any> = Collections.newSetFromMap(ConcurrentHashMap())

    fun resolve(info: NsdServiceInfo) {
        if (Build.VERSION.SDK_INT >=
            Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        ) {
            resolveWithCallback(info)
        } else {
            resolveInTurn(info)
        }
    }

    fun close() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) unregisterAll()
        queue.shutdownNow()
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun unregisterAll() {
        registered.toList().forEach { callback ->
            registered.remove(callback)
            runCatching { nsd.unregisterServiceInfoCallback(callback as NsdManager.ServiceInfoCallback) }
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun resolveWithCallback(info: NsdServiceInfo) {
        val callback = object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit

            override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                toServices(serviceInfo).forEach(deliver)
                if (registered.remove(this)) runCatching { nsd.unregisterServiceInfoCallback(this) }
            }

            override fun onServiceLost() = Unit

            override fun onServiceInfoCallbackUnregistered() = Unit
        }
        registered += callback
        if (runCatching { nsd.registerServiceInfoCallback(info, direct, callback) }.isFailure) registered -= callback
    }

    @Suppress("DEPRECATION") // resolveService is the only way before Android 14
    private fun resolveInTurn(info: NsdServiceInfo) {
        queue.execute {
            val done = CountDownLatch(1)
            val listener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = done.countDown()

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    toServices(serviceInfo).forEach(deliver)
                    done.countDown()
                }
            }
            runCatching {
                nsd.resolveService(info, listener)
                done.await(RESOLVE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            }
        }
    }

    /**
     * Reads what the network sent. These callbacks run on a system thread, so an exception thrown here would end the
     * whole app. A record that cannot be read is simply not a candidate: the saved address is still tried.
     */
    @Suppress("DEPRECATION", "TooGenericExceptionCaught") // `host` is the single-address form before Android 14
    private fun toServices(info: NsdServiceInfo): List<DiscoveredService> = try {
        val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses
        } else {
            listOfNotNull(info.host)
        }
        toDiscoveredServices(info.serviceName.orEmpty(), addresses, info.port, info.attributes, ownNetworks())
    } catch (_: RuntimeException) {
        emptyList()
    }

    private companion object {
        const val RESOLVE_TIMEOUT_SECONDS = 3L
    }
}
