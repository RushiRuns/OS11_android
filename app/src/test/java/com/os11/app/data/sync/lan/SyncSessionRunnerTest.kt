package com.os11.app.data.sync.lan

import com.os11.app.data.sync.lan.SyncSessionRunner.Config
import com.os11.app.data.sync.lan.SyncSessionRunner.Outcome
import com.os11.domain.logic.sync.Bye
import com.os11.domain.logic.sync.ErrorFrame
import com.os11.domain.logic.sync.Ping
import com.os11.domain.logic.sync.Pong
import com.os11.domain.logic.sync.SyncEndpoint
import com.os11.domain.logic.sync.SyncFrame
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeConnection : SyncConnection {
    val channel = Channel<SyncFrame>(Channel.UNLIMITED)
    val sent = mutableListOf<SyncFrame>()
    var closed = false

    override val incoming: ReceiveChannel<SyncFrame> get() = channel

    override fun send(frame: SyncFrame): Boolean {
        sent += frame
        return true
    }

    override fun close(reason: String) {
        closed = true
        channel.close()
    }
}

private class ScriptedEndpoint : SyncEndpoint {
    var idle = false
    override var finished = false
    var starts = 0
    var retries = 0
    var polls = 0
    val received = mutableListOf<SyncFrame>()

    override suspend fun start(): List<SyncFrame> {
        starts++
        return listOf(Ping)
    }

    override suspend fun receive(frame: SyncFrame): List<SyncFrame> {
        received += frame
        if (frame is ErrorFrame) finished = true
        return if (frame is Ping) listOf(Pong) else emptyList()
    }

    override suspend fun retry(): List<SyncFrame> {
        retries++
        return listOf(Ping)
    }

    override suspend fun poll(): List<SyncFrame> {
        polls++
        return emptyList()
    }

    override suspend fun isIdle() = idle
}

@OptIn(ExperimentalCoroutinesApi::class)
class SyncSessionRunnerTest {
    private val config = Config(tickMs = 100, retryEveryMs = 1_000, quietMs = 500, pushDebounceMs = 300)

    private fun setUp() = Triple(ScriptedEndpoint(), FakeConnection(), config)

    @Test
    fun `the endpoint's first frames go out and what arrives is answered`() = runTest {
        val (endpoint, conn, config) = setUp()
        val result = async(start = CoroutineStart.UNDISPATCHED) { SyncSessionRunner(endpoint, conn, config).run() }
        runCurrent()
        assertEquals(listOf<SyncFrame>(Ping), conn.sent)

        conn.channel.trySend(Ping)
        runCurrent()
        assertEquals(listOf(Ping, Pong), conn.sent)
        conn.channel.close()
        advanceTimeBy(1)
        assertEquals(Outcome.Disconnected(null), result.await())
    }

    @Test
    fun `an unanswered frame is sent again every retry interval, and not once the endpoint is idle`() = runTest {
        val (endpoint, conn, config) = setUp()
        val result = async { SyncSessionRunner(endpoint, conn, config.copy(stopWhenIdle = false)).run() }
        advanceTimeBy(3_050)
        assertEquals(3, endpoint.retries)

        endpoint.idle = true
        advanceTimeBy(5_000)
        assertEquals(3, endpoint.retries)
        result.cancel()
    }

    @Test
    fun `a short session says bye once idle and the peer has been quiet`() = runTest {
        val (endpoint, conn, config) = setUp()
        endpoint.idle = true
        val result = async { SyncSessionRunner(endpoint, conn, config).run() }

        advanceTimeBy(400)
        assertFalse(conn.sent.contains(Bye))
        advanceTimeBy(200)
        assertEquals(Outcome.Ended, result.await())
        assertTrue(conn.sent.contains(Bye))
        assertTrue(conn.closed)
    }

    @Test
    fun `a frame from the peer restarts the quiet window`() = runTest {
        val (endpoint, conn, config) = setUp()
        endpoint.idle = true
        val result = async { SyncSessionRunner(endpoint, conn, config).run() }
        advanceTimeBy(400)
        conn.channel.trySend(Pong)
        advanceTimeBy(400)
        assertFalse("only 400 ms since the last frame", conn.sent.contains(Bye))
        advanceTimeBy(200)
        assertEquals(Outcome.Ended, result.await())
        assertTrue(currentTime >= 900)
    }

    @Test
    fun `a long session stays open while idle`() = runTest {
        val (endpoint, conn, config) = setUp()
        endpoint.idle = true
        val result = async { SyncSessionRunner(endpoint, conn, config.copy(stopWhenIdle = false)).run() }
        advanceTimeBy(60_000)
        assertFalse(result.isCompleted)
        assertFalse(conn.closed)
        result.cancel()
    }

    @Test
    fun `settling is reported once, and again after the next exchange`() = runTest {
        val (endpoint, conn, config) = setUp()
        endpoint.idle = true
        var settled = 0
        val result = async { SyncSessionRunner(endpoint, conn, config.copy(stopWhenIdle = false)).run { settled++ } }

        advanceTimeBy(400)
        assertEquals("not quiet for long enough yet", 0, settled)
        advanceTimeBy(5_000)
        assertEquals(1, settled)

        conn.channel.trySend(Pong)
        advanceTimeBy(1_000)
        assertEquals(2, settled)
        result.cancel()
    }

    @Test
    fun `local writes are pushed once after the debounce`() = runTest {
        val (endpoint, conn, config) = setUp()
        val writes = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        val result = async { SyncSessionRunner(endpoint, conn, config.copy(stopWhenIdle = false)).run(writes) }
        runCurrent()

        writes.tryEmit(Unit)
        advanceTimeBy(200)
        writes.tryEmit(Unit)
        advanceTimeBy(200)
        assertEquals("the second write restarted the wait", 0, endpoint.polls)
        advanceTimeBy(150)
        assertEquals(1, endpoint.polls)
        result.cancel()
    }

    @Test
    fun `an error from the peer ends the session as a refusal with its code`() = runTest {
        val (endpoint, conn, config) = setUp()
        val result = async { SyncSessionRunner(endpoint, conn, config).run() }
        runCurrent()
        conn.channel.trySend(ErrorFrame("auth_failed", "Wrong answer"))
        assertEquals(Outcome.Refused("auth_failed", "Wrong answer"), result.await())
        assertTrue(conn.closed)
    }

    @Test
    fun `a peer that closes the instant it hears bye still leaves the outcome Ended`() = runBlocking {
        // The fake closes the connection from inside send(Bye) and holds the sending thread while the reader, on
        // another thread, sees the close. If the runner recorded "ended" only after sending bye, the reader would win.
        val endpoint = ScriptedEndpoint().apply { idle = true }
        val conn = object : SyncConnection {
            val channel = Channel<SyncFrame>(Channel.UNLIMITED)
            override val incoming: ReceiveChannel<SyncFrame> get() = channel

            override fun send(frame: SyncFrame): Boolean {
                if (frame is Bye) {
                    channel.close()
                    Thread.sleep(150)
                }
                return true
            }

            override fun close(reason: String) = channel.close().let { }
        }
        val outcome = withContext(Dispatchers.Default) {
            withTimeout(10_000) { SyncSessionRunner(endpoint, conn, Config(tickMs = 10, quietMs = 50)).run() }
        }
        assertEquals(Outcome.Ended, outcome)
    }

    @Test
    fun `a bye from the peer ends the session`() = runTest {
        val (endpoint, conn, config) = setUp()
        val result = async { SyncSessionRunner(endpoint, conn, config).run() }
        runCurrent()
        conn.channel.trySend(Bye)
        assertEquals(Outcome.Ended, result.await())
    }

    @Test
    fun `a failed connection is reported with its cause`() = runTest {
        val (endpoint, conn, config) = setUp()
        val result = async { SyncSessionRunner(endpoint, conn, config).run() }
        runCurrent()
        val failure = TransportException(TransportException.Kind.TIMEOUT, "no pong")
        conn.channel.close(failure)
        val outcome = result.await() as Outcome.Disconnected
        assertEquals(failure, outcome.cause)
    }

    @Test
    fun `cancelling the caller closes the connection`() = runTest {
        val (endpoint, conn, config) = setUp()
        val job = launch { SyncSessionRunner(endpoint, conn, config.copy(stopWhenIdle = false)).run() }
        runCurrent()
        job.cancel()
        runCurrent()
        assertTrue(conn.closed)
        assertNull(endpoint.received.firstOrNull())
    }
}
