package com.os11.app.ui.features.settings.sync

import com.os11.app.data.sync.pairing.PairedDesktop
import com.os11.app.data.sync.pairing.PairedDesktopStore
import com.os11.app.data.sync.pairing.PairingMessages
import com.os11.app.data.sync.pairing.PairingResult
import com.os11.app.data.sync.pairing.QrPairing
import com.os11.domain.logic.sync.PairedPeer
import com.os11.domain.result.AppResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeStore(initial: List<PairedDesktop> = emptyList()) : PairedDesktopStore {
    val desktops = MutableStateFlow(initial)

    override fun observe(): Flow<List<PairedDesktop>> = desktops

    override suspend fun save(peer: PairedPeer) = AppResult.ok(Unit)

    override suspend fun secretOf(deviceId: String): ByteArray? = null

    override suspend fun find(deviceId: String): PairedDesktop? = null

    override suspend fun remove(deviceId: String) = Unit

    override suspend fun markConnected(deviceId: String) = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsSyncViewModelTest {
    private val desk = PairedDesktop("desk-1", "Krishna's PC", "192.168.1.20", 7411, "ab".repeat(32), null)
    private val calls = mutableListOf<String>()
    private var answer = CompletableDeferred<PairingResult>()

    private val pairing = QrPairing { text ->
        calls += text
        answer.await()
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(store: FakeStore = FakeStore()) = SettingsSyncViewModel(pairing, store)

    @Test
    fun `a code is ignored unless the camera is open`() {
        val vm = viewModel()
        vm.onCode("anything")
        assertEquals(PairUiState.Idle, vm.state.value)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun `a scanned code goes to pairing and ends with the desktop's name`() {
        val vm = viewModel()
        vm.startScan()
        assertEquals(PairUiState.Scanning, vm.state.value)

        vm.onCode("code-1")
        assertEquals(PairUiState.Pairing, vm.state.value)

        answer.complete(PairingResult.Paired(desk))
        assertEquals(PairUiState.Done("Krishna's PC"), vm.state.value)
        assertEquals(listOf("code-1"), calls)
    }

    @Test
    fun `the camera keeps delivering the same code but pairing starts once`() {
        val vm = viewModel()
        vm.startScan()

        repeat(5) { vm.onCode("code-1") }
        answer.complete(PairingResult.Paired(desk))
        vm.onCode("code-1")

        assertEquals(listOf("code-1"), calls)
        assertEquals(PairUiState.Done("Krishna's PC"), vm.state.value)
    }

    @Test
    fun `a bad code and a failed pairing become plain messages`() {
        val vm = viewModel()
        vm.startScan()
        vm.onCode("x")
        answer.complete(PairingResult.BadCode("not_json"))
        assertEquals(PairUiState.Problem(PairingMessages.forBadCode("not_json")), vm.state.value)

        answer = CompletableDeferred()
        vm.dismiss()
        assertEquals(PairUiState.Idle, vm.state.value)
        vm.startScan()
        vm.onCode("y")
        answer.complete(PairingResult.Failed("otp_expired"))
        assertEquals(PairUiState.Problem(PairingMessages.forFailure("otp_expired")), vm.state.value)
    }

    @Test
    fun `cancelling closes the scanner and a denied camera explains itself`() {
        val vm = viewModel()
        vm.startScan()
        vm.cancel()
        assertEquals(PairUiState.Idle, vm.state.value)

        vm.cameraDenied()
        val problem = vm.state.value as PairUiState.Problem
        assertTrue(problem.message.contains("camera", ignoreCase = true))
    }

    @Test
    fun `the paired computers follow the store`() = runTest {
        val store = FakeStore()
        val vm = viewModel(store)
        // Eager, so the screen's subscription exists before the store changes (a queued collector would not yet).
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.desktops.collect { } }
        assertTrue(vm.desktops.value.isEmpty())

        store.desktops.value = listOf(desk)

        assertEquals(listOf(desk), vm.desktops.value)
    }
}
