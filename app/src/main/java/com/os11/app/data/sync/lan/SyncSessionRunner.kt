package com.os11.app.data.sync.lan

import com.os11.domain.logic.sync.Bye
import com.os11.domain.logic.sync.ErrorFrame
import com.os11.domain.logic.sync.SyncEndpoint
import com.os11.domain.logic.sync.SyncFrame
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

/**
 * Drives one [SyncEndpoint] (a session, behind the auth gate) over one [SyncConnection]: sends what the endpoint
 * produces, feeds it what arrives, and supplies the timers the pure state machine does not have (SYNC.md section 10).
 *
 * - while something is unanswered, [Config.retryEveryMs] sends it again (duplicates are harmless);
 * - a local write ([run]'s `localWrites`) is pushed after [Config.pushDebounceMs] of quiet;
 * - a short session ([Config.stopWhenIdle]) ends with a `bye` once the endpoint has nothing left to send or wait for
 *   and the peer has been quiet for [Config.quietMs]. A long foreground session sets `stopWhenIdle = false`.
 *
 * The endpoint is not thread-safe, so every call into it goes through one lock.
 */
class SyncSessionRunner(
    private val endpoint: SyncEndpoint,
    private val connection: SyncConnection,
    private val config: Config = Config(),
) {
    data class Config(
        val tickMs: Long = 250,
        val retryEveryMs: Long = 5_000,
        val quietMs: Long = 1_500,
        val pushDebounceMs: Long = 2_000,
        val stopWhenIdle: Boolean = true,
    )

    sealed interface Outcome {
        /** Both sides are done (or one said bye): everything either side had to send has been acknowledged. */
        data object Ended : Outcome

        /** Authentication, the version check or the peer said no. [code] is the frame's code, e.g. `auth_failed`. */
        data class Refused(val code: String, val message: String) : Outcome

        /** The connection dropped or failed ([cause] is null for a clean close without a `bye`). */
        data class Disconnected(val cause: TransportException?) : Outcome
    }

    private val lock = Mutex()
    private val quietForMs = AtomicLong()
    private val sinceRetryMs = AtomicLong()

    /**
     * Runs until the session ends. Cancelling the caller closes the connection. [onSettled] is called each time the
     * two sides reach "nothing left to send or wait for" (again after every later exchange, on a session that stays).
     */
    suspend fun run(localWrites: Flow<Unit> = emptyFlow(), onSettled: suspend () -> Unit = {}): Outcome =
        coroutineScope {
            val done = CompletableDeferred<Outcome>()
            val scope = this
            try {
                sendAll(lock.withLock { endpoint.start() })
                launch { read(done) }
                launch { tick(done, onSettled) }
                launch { push(localWrites) }
                done.await()
            } finally {
                connection.close()
                scope.coroutineContext.cancelChildren()
            }
        }

    private suspend fun read(done: CompletableDeferred<Outcome>) {
        try {
            for (frame in connection.incoming) {
                quietForMs.set(0)
                val replies = lock.withLock { endpoint.receive(frame) }
                sendAll(replies)
                if (frame is Bye) {
                    done.complete(Outcome.Ended)
                } else if (lock.withLock { endpoint.finished }) {
                    done.complete(refusal(frame, replies))
                }
            }
            done.complete(Outcome.Disconnected(null))
        } catch (e: TransportException) {
            done.complete(Outcome.Disconnected(e))
        }
    }

    private suspend fun tick(done: CompletableDeferred<Outcome>, onSettled: suspend () -> Unit) {
        var wasSettled = false
        while (true) {
            delay(config.tickMs)
            val quiet = quietForMs.addAndGet(config.tickMs)
            val sinceRetry = sinceRetryMs.addAndGet(config.tickMs)
            val idle = lock.withLock { endpoint.isIdle() }
            // The wait for an answer starts when something is unanswered, not when the session started.
            if (idle) {
                sinceRetryMs.set(0)
            } else if (sinceRetry >= config.retryEveryMs) {
                sinceRetryMs.set(0)
                sendAll(lock.withLock { endpoint.retry() })
            }
            val settled = idle && quiet >= config.quietMs
            if (settled && !wasSettled) onSettled()
            wasSettled = settled
            // Decide first, then say bye: a fast peer closes the moment it hears bye, and that close must not be
            // recorded as a disconnect. complete() is true only for the call that decided the outcome.
            if (settled && config.stopWhenIdle && done.complete(Outcome.Ended)) connection.send(Bye)
        }
    }

    private suspend fun push(localWrites: Flow<Unit>) {
        localWrites.collectLatest {
            delay(config.pushDebounceMs)
            sendAll(lock.withLock { endpoint.poll() })
        }
    }

    private fun sendAll(frames: List<SyncFrame>) {
        frames.forEach { connection.send(it) }
    }

    /** The endpoint finished without a `bye`: find the error code, whether the peer sent it or this side did. */
    private fun refusal(received: SyncFrame, sent: List<SyncFrame>): Outcome {
        val error = (listOf(received) + sent).filterIsInstance<ErrorFrame>().firstOrNull()
        return if (error != null) Outcome.Refused(error.code, error.message) else Outcome.Ended
    }
}
