package com.os11.app.ui.features.settings.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

/** What the screen says about finding one paired computer on the network right now. */
sealed interface Lookup {
    data object Searching : Lookup

    /** The network showed it at this address. */
    data class Found(val host: String, val port: Int) : Lookup

    /** The network showed nothing; the address saved at pairing will be tried. */
    data class NotFound(val savedHost: String, val savedPort: Int) : Lookup
}

@HiltViewModel
class SettingsSyncViewModel @Inject constructor(
    private val pairing: QrPairing,
    private val locate: LocateDesktop,
    store: PairedDesktopStore,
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

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
