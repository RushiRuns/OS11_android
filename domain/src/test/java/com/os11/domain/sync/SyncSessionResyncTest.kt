@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.domain.sync

import com.os11.domain.logic.sync.Ack
import com.os11.domain.logic.sync.Change
import com.os11.domain.logic.sync.Changes
import com.os11.domain.logic.sync.ErrorFrame
import com.os11.domain.logic.sync.FieldWrite
import com.os11.domain.logic.sync.Hello
import com.os11.domain.logic.sync.HelloAck
import com.os11.domain.logic.sync.Operation
import com.os11.domain.logic.sync.ResyncRequest
import com.os11.domain.logic.sync.SyncCodec
import com.os11.domain.logic.sync.SyncItem
import com.os11.domain.logic.sync.SyncPeerStore
import com.os11.domain.logic.sync.SyncProtocol
import com.os11.domain.logic.sync.SyncSession
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The resync request and the cursor check at the session level (SYNC.md section 8). */
class SyncSessionResyncTest {
    /** An outbox that can queue a snapshot; [canResync] false is a store from before snapshots existed. */
    private class Store(private val canResync: Boolean) : SyncPeerStore {
        override val deviceId = "desktop-1"
        val outbox = mutableListOf<SyncItem>()
        val log = mutableListOf<String>()
        var covers: String? = null

        override suspend fun outboxAfter(afterSeq: Long, limit: Int) = outbox.filter { it.seq > afterSeq }.take(limit)

        override suspend fun cursorFrom(peerId: String) = 0L

        override suspend fun applyFromPeer(peerId: String, items: List<SyncItem>, throughSeq: Long) = Unit

        override suspend fun recordAcked(peerId: String, seq: Long) = Unit

        override suspend fun ensureOutboxCovers(peerId: String, peerCursor: Long): String? {
            log += "covers:$peerCursor"
            return covers
        }

        override suspend fun resyncFor(peerId: String, reason: String): String? {
            if (!canResync) return null
            log += "resync:$reason"
            outbox += SyncItem(
                outbox.size + 1L,
                Change("c${outbox.size}", Operation.UPSERT, "tasks", "t${outbox.size}", mapOf("title" to FieldWrite(JsonPrimitive("x"), "0000000000001-0000-aaaa0001"))),
            )
            return "snapshot queued"
        }
    }

    private fun hello(cursor: Long) = Hello("phone-1", SyncProtocol.PROTOCOL_VERSION, SyncProtocol.SYNC_SCHEMA_VERSION, cursor)

    @Test
    fun `a request is answered with a snapshot sent as an ordinary batch`() = runSuspend {
        val store = Store(canResync = true)
        val session = SyncSession(store, "phone-1")
        session.receive(hello(0))

        val answer = session.receive(ResyncRequest("user_asked"))

        assertEquals(listOf("covers:0", "resync:user_asked"), store.log)
        assertTrue(answer.single() is Changes)
    }

    @Test
    fun `a request with no reason is accepted`() = runSuspend {
        val store = Store(canResync = true)
        val session = SyncSession(store, "phone-1")
        session.receive(hello(0))
        // the desktop sends {"t":"resync_request"} without a reason
        val frame = SyncCodec.decode("""{"t":"resync_request"}""")
        assertEquals(ResyncRequest(""), frame)
        assertTrue(session.receive(frame).single() is Changes)
    }

    @Test
    fun `a store that cannot make a snapshot answers resync_unsupported`() = runSuspend {
        val session = SyncSession(Store(canResync = false), "phone-1")
        session.receive(hello(0))
        val answer = session.receive(ResyncRequest("user_asked")).single()
        assertEquals("resync_unsupported", (answer as ErrorFrame).code)
    }

    @Test
    fun `the cursor check runs after the handshake on both sides and is told to the log`() = runSuspend {
        val notes = mutableListOf<String>()
        val responder = Store(canResync = true).also { it.covers = "snapshot queued (7 changes)" }
        val session = SyncSession(responder, "phone-1", note = { notes += it })
        session.receive(hello(41))
        assertEquals(listOf("covers:41"), responder.log)
        assertEquals(listOf("snapshot queued (7 changes)"), notes)

        val initiatorStore = Store(canResync = true)
        val initiator = SyncSession(initiatorStore, "desktop-1")
        initiator.start()
        initiator.receive(HelloAck("desktop-1", SyncProtocol.PROTOCOL_VERSION, SyncProtocol.SYNC_SCHEMA_VERSION, 9))
        assertEquals(listOf("covers:9"), initiatorStore.log)
    }

    @Test
    fun `asking for everything sends one request right after the handshake, once`() = runSuspend {
        val session = SyncSession(Store(canResync = true), "desktop-1", askForEverything = true)
        session.start()
        val first = session.receive(HelloAck("desktop-1", SyncProtocol.PROTOCOL_VERSION, SyncProtocol.SYNC_SCHEMA_VERSION, 0))
        assertEquals(ResyncRequest("user_asked"), first.first())

        // a repeated hello_ack (the first answer was seen twice) does not ask again, and a session that is not asking never does
        val again = session.receive(HelloAck("desktop-1", SyncProtocol.PROTOCOL_VERSION, SyncProtocol.SYNC_SCHEMA_VERSION, 0))
        assertTrue(again.none { it is ResyncRequest })
        val quiet = SyncSession(Store(canResync = true), "desktop-1")
        quiet.start()
        assertTrue(quiet.receive(HelloAck("desktop-1", SyncProtocol.PROTOCOL_VERSION, SyncProtocol.SYNC_SCHEMA_VERSION, 0)).none { it is ResyncRequest })
    }

    @Test
    fun `a snapshot reaches the peer through the normal ack`() = runSuspend {
        val store = Store(canResync = true)
        val session = SyncSession(store, "phone-1")
        session.receive(hello(0))
        val batch = session.receive(ResyncRequest("x")).single() as Changes
        assertNotNull(batch.items.firstOrNull())
        // an ack of the batch moves on (nothing more to send)
        assertTrue(session.receive(Ack(batch.batchId, batch.toSeq)).isEmpty())
    }
}
