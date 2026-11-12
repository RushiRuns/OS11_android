package com.os11.app.ui.features.settings.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.os11.app.data.sync.pairing.PairedDesktop
import com.os11.app.data.sync.pairing.PairedDesktopStore
import com.os11.app.data.sync.pairing.PairingMessages
import com.os11.app.data.sync.pairing.PairingResult
import com.os11.app.data.sync.pairing.QrPairing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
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

@HiltViewModel
class SettingsSyncViewModel @Inject constructor(private val pairing: QrPairing, store: PairedDesktopStore) :
    ViewModel() {

    val desktops: StateFlow<List<PairedDesktop>> =
        store.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private val mutableState = MutableStateFlow<PairUiState>(PairUiState.Idle)
    val state: StateFlow<PairUiState> = mutableState.asStateFlow()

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
