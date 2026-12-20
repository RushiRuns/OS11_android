package com.os11.app.ui.features.settings.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.os11.app.data.sync.LiveConnection
import com.os11.app.data.sync.ManualSync
import com.os11.app.data.sync.QueueSnapshot
import com.os11.app.data.sync.ResyncRequests
import com.os11.app.data.sync.SnapshotMarks
import com.os11.app.data.sync.SyncActivity
import com.os11.app.data.sync.SyncAttempt
import com.os11.app.data.sync.SyncStatusStore
import com.os11.app.data.sync.pairing.LocateDesktop
import com.os11.app.data.sync.pairing.PairedDesktop
import com.os11.app.data.sync.pairing.PairedDesktopStore
import com.os11.app.data.sync.pairing.PairingMessages
import com.os11.app.data.sync.pairing.PairingResult
import com.os11.app.data.sync.pairing.QrPairing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the pairing part of the Sync screen shows. */
sealed interface PairUiState {
    data object Idle : PairUiState

    /** The camera is open and looking for a code. */
    data object Scanning : PairUiState

    /** A code was read and the phone is talking to the computer. */
    data object Pairing : PairUiState

    data class Done(val desktopName: String) : PairUiState

    /** Something went wrong; [message] says what and what to do, in plain words. */
    data class Problem(val message: String) : PairUiState
}

/** Where syncing with one paired computer stands: running now (by anyone), or how the latest attempt ended. */
sealed interface SyncUi {
    data object Running : SyncUi

    /** The app is connected to this computer: changes move as they are made. */
    data object Connected : SyncUi

    data class Done(val attempt: SyncAttempt) : SyncUi
}

/** What the screen says about finding one paired computer on the network right now. */
sealed interface Lookup {
    data object Searching : Lookup

    /** The network showed it at this address. */
    data class Found(val host: String, val port: Int) : Lookup

    /** The network showed nothing; the address saved at pairing will be tried. */
    data class NotFound(val savedHost: String, val savedPort: Int) : Lookup
}

@HiltViewModel
@Suppress("TooManyFunctions") // one function per button on the screen
class SettingsSyncViewModel @Inject constructor(
    private val pairing: QrPairing,
    private val locate: LocateDesktop,
    private val manualSync: ManualSync,
    private val store: PairedDesktopStore,
    private val status: SyncStatusStore,
    private val activity: SyncActivity,
    private val snapshot: QueueSnapshot,
    private val resync: ResyncRequests = ResyncRequests.None,
    private val snapshotMarks: SnapshotMarks? = null,
    private val live: LiveConnection = LiveConnection.None,
) : ViewModel() {

    val desktops: StateFlow<List<PairedDesktop>> =
        store.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private val mutableState = MutableStateFlow<PairUiState>(PairUiState.Idle)
    val state: StateFlow<PairUiState> = mutableState.asStateFlow()

    private val mutableLookups = MutableStateFlow<Map<String, Lookup>>(emptyMap())
    val lookups: StateFlow<Map<String, Lookup>> = mutableLookups.asStateFlow()
    private var lookupJob: Job? = null

    /** Looks for each paired computer on the network (a few seconds), replacing any search still running. */
    fun lookFor(computers: List<PairedDesktop>) {
        lookupJob?.cancel()
        mutableLookups.value = computers.associate { it.deviceId to Lookup.Searching }
        lookupJob = viewModelScope.launch {
            computers.forEach { computer ->
                launch {
                    val found = locate.locate(computer).discovered?.address
                    val result = if (found != null) {
                        Lookup.Found(found.host, found.port)
                    } else {
                        Lookup.NotFound(computer.host, computer.port)
                    }
                    mutableLookups.update { it + (computer.deviceId to result) }
                }
            }
        }
    }

    /** Called once the camera permission is in hand. */
    fun startScan() {
        mutableState.value = PairUiState.Scanning
    }

    fun cancel() {
        mutableState.value = PairUiState.Idle
    }

    fun cameraDenied() {
        mutableState.value = PairUiState.Problem(
            "The camera is needed only to scan the pairing code. " +
                "Allow it for OS11 in your phone's settings, then try again.",
        )
    }

    /**
     * A frame held a QR code. The camera keeps delivering frames, so only the first one while scanning counts: the
     * state change is atomic, which also makes it safe to call from the camera's thread.
     */
    fun onCode(text: String) {
        if (!mutableState.compareAndSet(PairUiState.Scanning, PairUiState.Pairing)) return
        viewModelScope.launch {
            mutableState.value = when (val result = pairing.pair(text)) {
                is PairingResult.Paired -> PairUiState.Done(result.desktop.name)
                is PairingResult.BadCode -> PairUiState.Problem(PairingMessages.forBadCode(result.reason))
                is PairingResult.Failed -> PairUiState.Problem(PairingMessages.forFailure(result.code))
            }
        }
    }

    fun dismiss() {
        mutableState.value = PairUiState.Idle
    }

    /**
     * What each computer's line says: running if any sync with it is in progress (a press of Sync now or the
     * background job), connected if the app holds an open connection to it, otherwise how the latest attempt ended.
     * The attempts are kept on the phone, so a failure in the background is still here when the screen opens.
     */
    val syncStates: StateFlow<Map<String, SyncUi>> =
        combine(activity.active, live.connected, status.observe()) { active, connected, attempts ->
            buildMap<String, SyncUi> {
                attempts.forEach { (id, attempt) -> put(id, SyncUi.Done(attempt)) }
                if (connected != null) put(connected, SyncUi.Connected)
                if (active != null) put(active, SyncUi.Running)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    /**
     * Starts one sync with [desktop] now; the outcome is recorded where [syncStates] reads it. It runs in the app's
     * scope, so leaving this screen does not cut it off.
     */
    fun syncNow(desktop: PairedDesktop) {
        if (activity.active.value == desktop.deviceId) return
        manualSync.start(desktop.deviceId)
    }

    private val mutableSnapshotMessage = MutableStateFlow<String?>(null)

    /** What the last "Send everything" did, in plain words; null until one was started or after it was dismissed. */
    val snapshotMessage: StateFlow<String?> = mutableSnapshotMessage.asStateFlow()

    /**
     * Queues every row on this phone again and syncs with [desktop] now (SYNC.md section 8, first pairing). For a
     * computer that never received what was on the phone before it was paired. Sending twice changes nothing.
     */
    fun sendEverything(desktop: PairedDesktop) {
        viewModelScope.launch {
            mutableSnapshotMessage.value = runCatching { snapshot.queue() }.fold(
                onSuccess = { count ->
                    manualSync.start(desktop.deviceId)
                    "Sending everything on this phone to ${desktop.name}: $count items."
                },
                onFailure = { "Could not prepare everything for sending. Nothing was changed. Try again." },
            )
        }
    }

    /**
     * The other direction: asks [desktop] to send everything it has (SYNC.md section 8, `resync_request`) and syncs
     * now.
     * For a phone that lost data, or that was paired after the computer's outbox was cleaned up. Nothing is deleted,
     * and
     * what is already the same changes nothing.
     */
    fun getEverything(desktop: PairedDesktop) {
        resync.request(desktop.deviceId)
        manualSync.start(desktop.deviceId)
        mutableSnapshotMessage.value = "Asking ${desktop.name} to send everything it has. This can take a minute."
    }

    fun dismissSnapshotMessage() {
        mutableSnapshotMessage.value = null
    }

    /** Forgets a computer: its row, its secret and its cursors. The data already received stays on this phone. */
    fun unpair(deviceId: String) {
        viewModelScope.launch {
            store.remove(deviceId)
            status.forget(deviceId)
            snapshotMarks?.clear(deviceId)
            mutableLookups.update { it - deviceId }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
