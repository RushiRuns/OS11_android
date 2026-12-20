package com.os11.app.data.sync

import com.os11.app.data.sync.pairing.PairedDesktop
import com.os11.app.data.sync.pairing.PairedDesktopStore
import com.os11.domain.logic.sync.PairedPeer
import com.os11.domain.result.AppResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A [LiveConnection] a test can set, counting how often it was interrupted. */
class FakeLiveConnection(private val onInterrupt: () -> Unit = {}) : LiveConnection {
    val current = MutableStateFlow<String?>(null)
    override val connected: StateFlow<String?> = current.asStateFlow()

    override suspend fun interrupt() {
        current.value = null
        onInterrupt()
    }
}

/** A [SyncStatusStore] in memory. */
class MemoryStatusStore : SyncStatusStore {
    private val state = MutableStateFlow<Map<String, SyncAttempt>>(emptyMap())
    val recorded = mutableListOf<Pair<String, SyncAttempt>>()

    override fun observe(): StateFlow<Map<String, SyncAttempt>> = state.asStateFlow()

    override suspend fun record(deviceId: String, attempt: SyncAttempt) {
        if (SyncAttemptCodec.encode(attempt) == null) return
        recorded += deviceId to attempt
        state.value = state.value + (deviceId to attempt)
    }

    override suspend fun forget(deviceId: String) {
        state.value = state.value - deviceId
    }
}

/** A [PairedDesktopStore] that only knows a list of desktops; the list can change while a test runs. */
class ListDesktopStore(initial: List<PairedDesktop> = emptyList()) : PairedDesktopStore {
    val desktops = MutableStateFlow(initial)

    override fun observe(): Flow<List<PairedDesktop>> = desktops

    override suspend fun save(peer: PairedPeer) = AppResult.ok(Unit)

    override suspend fun secretOf(deviceId: String): ByteArray? = null

    override suspend fun find(deviceId: String) = desktops.value.firstOrNull { it.deviceId == deviceId }

    override suspend fun remove(deviceId: String) {
        desktops.value = desktops.value.filterNot { it.deviceId == deviceId }
    }

    override suspend fun markConnected(deviceId: String) = Unit

    override suspend fun updateAddress(deviceId: String, host: String, port: Int) = AppResult.ok(Unit)
}

/** [SyncActivity] a test can set. */
class FakeActivity : SyncActivity {
    val current = MutableStateFlow<String?>(null)
    override val active: StateFlow<String?> = current.asStateFlow()
}
