package com.os11.app.ui.features.settings.sync

import com.os11.app.data.sync.FakeActivity
import com.os11.app.data.sync.FakeLiveConnection
import com.os11.app.data.sync.ManualSync
import com.os11.app.data.sync.MemoryStatusStore
import com.os11.app.data.sync.SyncAttempt
import com.os11.app.data.sync.SyncResult
import com.os11.app.data.sync.pairing.Located
import com.os11.app.data.sync.pairing.PairedDesktop
import com.os11.app.data.sync.pairing.PairedDesktopStore
import com.os11.app.data.sync.pairing.PairingMessages
import com.os11.app.data.sync.pairing.PairingResult
import com.os11.app.data.sync.pairing.QrPairing
import com.os11.domain.logic.sync.AddressSource
import com.os11.domain.logic.sync.CandidateAddress
import com.os11.domain.logic.sync.DesktopAddress
import com.os11.domain.logic.sync.PairedPeer
import com.os11.domain.result.AppResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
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

    val removed = mutableListOf<String>()

    override suspend fun remove(deviceId: String) {
        removed += deviceId
    }

    override suspend fun markConnected(deviceId: String) = Unit

    override suspend fun updateAddress(deviceId: String, host: String, port: Int) = AppResult.ok(Unit)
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

    private var located: suspend (PairedDesktop) -> Located = { Located(emptyList()) }

    private var syncResult: suspend (String) -> SyncResult = { SyncResult.Synced(0, 0) }

    private val status = MemoryStatusStore()
    private var queued = 0
    private val activity = FakeActivity()
    private val live = FakeLiveConnection()

    // The real one runs in a scope of its own; here that scope is the test's main dispatcher.
    private val manualSync = ManualSync { id -> CoroutineScope(Dispatchers.Main).launch { syncResult(id) } }

    private fun viewModel(store: FakeStore = FakeStore()) =
        SettingsSyncViewModel(pairing, { located(it) }, manualSync, store, status, activity, { queued }, live = live)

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

    private fun seen(host: String, port: Int) =
        CandidateAddress(DesktopAddress(host, port), AddressSource.DISCOVERED, claimsThisDesktop = true)

    private fun saved() = CandidateAddress(DesktopAddress(desk.host, desk.port), AddressSource.LAST_KNOWN, false)

    @Test
    fun `looking for a computer says searching, then where the network showed it`() {
        val answer = CompletableDeferred<Located>()
        located = { answer.await() }
        val vm = viewModel()

        vm.lookFor(listOf(desk))
        assertEquals(mapOf("desk-1" to Lookup.Searching), vm.lookups.value)

        answer.complete(Located(listOf(seen("192.168.1.40", 8000), saved())))
        assertEquals(Lookup.Found("192.168.1.40", 8000), vm.lookups.value["desk-1"])
    }

    @Test
    fun `a computer the network did not show falls back to the address saved at pairing`() {
        located = { Located(listOf(saved())) }
        val vm = viewModel()

        vm.lookFor(listOf(desk))

        assertEquals(Lookup.NotFound("192.168.1.20", 7411), vm.lookups.value["desk-1"])
    }

    @Test
    fun `a new search replaces one that is still running and the old answer is ignored`() {
        val first = CompletableDeferred<Located>()
        val second = CompletableDeferred<Located>()
        var calls = 0
        located = { if (calls++ == 0) first.await() else second.await() }
        val vm = viewModel()

        vm.lookFor(listOf(desk))
        vm.lookFor(listOf(desk))
        second.complete(Located(listOf(saved())))
        first.complete(Located(listOf(seen("10.0.0.1", 1))))

        assertEquals(Lookup.NotFound("192.168.1.20", 7411), vm.lookups.value["desk-1"])
    }

    @Test
    fun `every paired computer is looked for on its own`() {
        val other = desk.copy(deviceId = "desk-2", name = "Laptop", host = "192.168.1.6")
        located =
            { if (it.deviceId == "desk-2") Located(listOf(seen("192.168.1.61", 7411))) else Located(listOf(saved())) }
        val vm = viewModel()

        vm.lookFor(listOf(desk, other))

        assertEquals(Lookup.NotFound("192.168.1.20", 7411), vm.lookups.value["desk-1"])
        assertEquals(Lookup.Found("192.168.1.61", 7411), vm.lookups.value["desk-2"])
    }

    /** What the real stack does around a sync: shows it as active, ends in a recorded attempt. */
    private fun realisticSync(answer: suspend (String) -> SyncResult): suspend (String) -> SyncResult = { id ->
        calls += "sync $id"
        activity.current.value = id
        val result = answer(id)
        status.record(id, SyncAttempt(RECORDED_AT, result))
        activity.current.value = null
        result
    }

    private fun TestScope.watchSyncStates(vm: SettingsSyncViewModel) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.syncStates.collect { } }
    }

    @Test
    fun `sync now shows running, then what the sync ended in`() = runTest {
        val answer = CompletableDeferred<SyncResult>()
        syncResult = realisticSync { answer.await() }
        val vm = viewModel()
        watchSyncStates(vm)

        vm.syncNow(desk)
        assertEquals(SyncUi.Running, vm.syncStates.value["desk-1"])

        answer.complete(SyncResult.Synced(3, 1))
        assertEquals(SyncUi.Done(SyncAttempt(RECORDED_AT, SyncResult.Synced(3, 1))), vm.syncStates.value["desk-1"])
    }

    @Test
    fun `pressing sync now again while one runs starts nothing new`() = runTest {
        val answer = CompletableDeferred<SyncResult>()
        syncResult = realisticSync { answer.await() }
        val vm = viewModel()
        watchSyncStates(vm)

        repeat(3) { vm.syncNow(desk) }
        answer.complete(SyncResult.Synced(0, 0))
        vm.syncNow(desk)

        assertEquals("two runs: the first, and the one after it finished", 2, calls.count { it.startsWith("sync") })
    }

    @Test
    fun `a failed sync is kept so the screen can say why`() = runTest {
        syncResult = realisticSync { SyncResult.NotReached(null) }
        val vm = viewModel()
        watchSyncStates(vm)

        vm.syncNow(desk)

        assertEquals(
            SyncUi.Done(SyncAttempt(RECORDED_AT, SyncResult.NotReached(null))),
            vm.syncStates.value["desk-1"],
        )
    }

    @Test
    fun `a failure that happened in the background is there when the screen opens`() = runTest {
        val attempt = SyncAttempt(RECORDED_AT, SyncResult.NotReached(null))
        status.record("desk-1", attempt)
        val vm = viewModel(FakeStore(listOf(desk)))
        watchSyncStates(vm)

        assertEquals(SyncUi.Done(attempt), vm.syncStates.value["desk-1"])
    }

    @Test
    fun `a sync running in the background shows as running here too`() = runTest {
        status.record("desk-1", SyncAttempt(RECORDED_AT, SyncResult.Failed))
        val vm = viewModel(FakeStore(listOf(desk)))
        watchSyncStates(vm)

        activity.current.value = "desk-1"
        assertEquals(SyncUi.Running, vm.syncStates.value["desk-1"])

        activity.current.value = null
        assertEquals(SyncUi.Done(SyncAttempt(RECORDED_AT, SyncResult.Failed)), vm.syncStates.value["desk-1"])
    }

    @Test
    fun `an open connection shows as connected, and as running while it is being set up`() = runTest {
        status.record("desk-1", SyncAttempt(RECORDED_AT, SyncResult.Failed))
        val vm = viewModel(FakeStore(listOf(desk)))
        watchSyncStates(vm)

        activity.current.value = "desk-1"
        assertEquals(SyncUi.Running, vm.syncStates.value["desk-1"])

        live.current.value = "desk-1"
        activity.current.value = null
        assertEquals(SyncUi.Connected, vm.syncStates.value["desk-1"])

        live.current.value = null
        assertEquals(SyncUi.Done(SyncAttempt(RECORDED_AT, SyncResult.Failed)), vm.syncStates.value["desk-1"])
    }

    @Test
    fun `pressing sync now while the background job syncs that computer starts nothing new`() = runTest {
        syncResult = realisticSync { SyncResult.Synced(0, 0) }
        val vm = viewModel()
        activity.current.value = "desk-1"

        vm.syncNow(desk)

        assertTrue(calls.none { it.startsWith("sync") })
    }

    @Test
    fun `unpairing forgets the computer and its status`() = runTest {
        val store = FakeStore(listOf(desk))
        located = { Located(emptyList()) }
        status.record("desk-1", SyncAttempt(RECORDED_AT, SyncResult.Failed))
        val vm = viewModel(store)
        watchSyncStates(vm)
        vm.lookFor(listOf(desk))
        assertTrue(vm.syncStates.value.containsKey("desk-1"))

        vm.unpair("desk-1")

        assertEquals(listOf("desk-1"), store.removed)
        assertEquals(null, vm.syncStates.value["desk-1"])
        assertEquals(null, vm.lookups.value["desk-1"])
    }

    private companion object {
        const val RECORDED_AT = 1_760_000_000_000L
    }
}
