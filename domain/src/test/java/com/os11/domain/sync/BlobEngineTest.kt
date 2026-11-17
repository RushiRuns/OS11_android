@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.domain.sync

import com.os11.domain.logic.sync.BlobChunk
import com.os11.domain.logic.sync.BlobCodec
import com.os11.domain.logic.sync.BlobDone
import com.os11.domain.logic.sync.BlobEndpoint
import com.os11.domain.logic.sync.BlobEngine
import com.os11.domain.logic.sync.BlobOffer
import com.os11.domain.logic.sync.BlobPort
import com.os11.domain.logic.sync.BlobProtocol
import com.os11.domain.logic.sync.BlobRequest
import com.os11.domain.logic.sync.Bye
import com.os11.domain.logic.sync.ServeResult
import com.os11.domain.logic.sync.SyncCodec
import com.os11.domain.logic.sync.SyncEndpoint
import com.os11.domain.logic.sync.SyncFrame
import com.os11.domain.logic.sync.WantedBlob
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import kotlin.random.Random

/** An in-memory device: rows, the finished files, the downloads in progress. */
@Suppress("ReturnCount")
class MemoryBlobPort(override val maxBytes: Long = 25L * 1024 * 1024) : BlobPort {
    data class Row(val id: String, val taskId: String, val size: Long, val isLink: Boolean = false)

    val rows = mutableListOf<Row>()
    val files = mutableMapOf<String, ByteArray>()
    val parts = mutableMapOf<String, ByteArray>()
    val markedMissing = mutableSetOf<String>()

    fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun addFile(id: String, taskId: String, content: ByteArray, claimed: Long = content.size.toLong()): Row =
        Row(id, taskId, claimed).also {
            rows += it
            files[id] = content
        }

    fun addRowOnly(id: String, taskId: String, size: Long, isLink: Boolean = false): Row = Row(id, taskId, size, isLink).also { rows += it }

    override suspend fun wanted(skip: Set<String>): WantedBlob? = rows.firstOrNull {
        !it.isLink && it.id !in files && it.id !in skip && it.size <= maxBytes && BlobProtocol.isSafeId(it.id) && BlobProtocol.isSafeId(it.taskId)
    }?.let { WantedBlob(it.id, it.taskId, it.size) }

    override suspend fun describe(attachmentId: String): ServeResult {
        val row = rows.firstOrNull { it.id == attachmentId && !it.isLink } ?: return ServeResult.Missing
        val file = files[attachmentId] ?: return ServeResult.Missing
        return if (file.size > maxBytes) ServeResult.TooLarge else ServeResult.Ok(file.size.toLong(), sha(file)).also { check(row.id == attachmentId) }
    }

    override suspend fun read(attachmentId: String, offset: Long, length: Int): ByteArray {
        val file = files.getValue(attachmentId)
        return file.copyOfRange(offset.toInt(), minOf(file.size, offset.toInt() + length))
    }

    override suspend fun partialLength(attachmentId: String): Long = (parts[attachmentId]?.size ?: 0).toLong()

    override suspend fun append(attachmentId: String, offset: Long, data: ByteArray): Boolean {
        if (partialLength(attachmentId) != offset) return false
        parts[attachmentId] = (parts[attachmentId] ?: ByteArray(0)) + data
        return true
    }

    override suspend fun discard(attachmentId: String) {
        parts.remove(attachmentId)
    }

    override suspend fun finish(attachmentId: String, sizeBytes: Long, sha256: String): Boolean {
        val part = parts[attachmentId] ?: if (sizeBytes == 0L) ByteArray(0) else return false
        if (part.size.toLong() != sizeBytes || sha(part) != sha256) return false
        files[attachmentId] = part
        parts.remove(attachmentId)
        return true
    }

    override suspend fun markMissing(attachmentId: String) {
        markedMissing += attachmentId
    }
}

class BlobEngineTest {
    private class Side(val port: MemoryBlobPort, windowBytes: Int = BlobProtocol.WINDOW_BYTES, chunkBytes: Int = BlobProtocol.CHUNK_BYTES) {
        val received = mutableListOf<String>()
        val notes = mutableListOf<String>()
        var engine = make(windowBytes, chunkBytes)
        private fun make(w: Int, c: Int) = BlobEngine(port, ready = { true }, onReceived = { received += it }, note = { notes += it }, windowBytes = w, chunkBytes = c)
        fun restart() {
            engine = make(BlobProtocol.WINDOW_BYTES, BlobProtocol.CHUNK_BYTES)
        }
    }

    private fun bytes(n: Int, seed: Int = 7): ByteArray = Random(seed).nextBytes(n)

    /** What travels is text for the frames and the binary layout for a chunk, so the wire formats are exercised too. */
    private fun overTheWire(frame: SyncFrame): SyncFrame =
        if (frame is BlobChunk) checkNotNull(BlobCodec.decode(BlobCodec.encode(frame))) else SyncCodec.decode(SyncCodec.encode(frame))

    private class Result(val delivered: Int, val toA: List<SyncFrame>, val toB: List<SyncFrame>, val idle: Boolean)

    @Suppress("CyclomaticComplexMethod", "LongParameterList", "LongMethod")
    private fun link(a: Side, b: Side, seed: Int = 1, drop: Double = 0.0, duplicate: Double = 0.0, reorder: Double = 0.0, corruptFirstChunk: Boolean = false, cutAfter: Int? = null): Result = runSuspend {
        val random = Random(seed)
        val queueToA = ArrayDeque<SyncFrame>()
        val queueToB = ArrayDeque<SyncFrame>()
        val seenByA = mutableListOf<SyncFrame>()
        val seenByB = mutableListOf<SyncFrame>()
        var delivered = 0
        var corrupted = false
        fun send(queue: ArrayDeque<SyncFrame>, frames: List<SyncFrame>) {
            for (original in frames) {
                if (random.nextDouble() < drop) continue
                var frame = overTheWire(original)
                if (corruptFirstChunk && !corrupted && frame is BlobChunk) {
                    val damaged = frame.data.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0xFF).toByte() }
                    frame = BlobChunk(frame.attachmentId, frame.offset, damaged)
                    corrupted = true
                }
                if (random.nextDouble() < reorder && queue.isNotEmpty()) queue.add(queue.size - 1, frame) else queue.addLast(frame)
                if (random.nextDouble() < duplicate) queue.addLast(frame)
            }
        }
        send(queueToB, a.engine.poll())
        send(queueToA, b.engine.poll())
        var idle = false
        repeat(3_000) {
            while (queueToA.isNotEmpty() || queueToB.isNotEmpty()) {
                if (cutAfter != null && delivered >= cutAfter) return@runSuspend Result(delivered, seenByA, seenByB, false)
                if (queueToB.isNotEmpty()) {
                    val frame = queueToB.removeFirst()
                    seenByB += frame
                    delivered++
                    send(queueToA, b.engine.receive(frame))
                }
                if (queueToA.isNotEmpty()) {
                    val frame = queueToA.removeFirst()
                    seenByA += frame
                    delivered++
                    send(queueToB, a.engine.receive(frame))
                }
            }
            if (!idle && a.engine.isIdle() && b.engine.isIdle()) idle = true
            if (!idle) {
                send(queueToB, a.engine.retry())
                send(queueToA, b.engine.retry())
            }
        }
        Result(delivered, seenByA, seenByB, idle)
    }

    private fun pair(): Pair<Side, Side> = Side(MemoryBlobPort()) to Side(MemoryBlobPort())

    /** A file on [owner], and a row for it (without the file) on [other]. */
    private fun share(owner: Side, other: Side, id: String, content: ByteArray, task: String = "task-1") {
        owner.port.addFile(id, task, content)
        other.port.addRowOnly(id, task, content.size.toLong())
    }

    @Test
    fun `a chunk round-trips through its binary frame`() {
        val chunk = BlobChunk("att-1", 4_294_967_303L, byteArrayOf(1, 2, 3, 4, 5))
        val bytes = BlobCodec.encode(chunk)
        assertEquals(BlobProtocol.CHUNK_MARKER, bytes[0])
        assertEquals(5, bytes[1].toInt())
        assertTrue(chunk.sameAs(checkNotNull(BlobCodec.decode(bytes))))
    }

    @Test
    fun `what is not a well-formed chunk is refused`() {
        val good = BlobCodec.encode(BlobChunk("att-1", 0, byteArrayOf(9)))
        assertNull(BlobCodec.decode(byteArrayOf(0x02) + good.copyOfRange(1, good.size)))
        assertNull(BlobCodec.decode(good.copyOfRange(0, good.size - 1))) // no data left
        assertNull(BlobCodec.decode(good.copyOfRange(0, 5)))
        assertNull(BlobCodec.decode(ByteArray(0)))
        assertNull(BlobCodec.decode(BlobCodec.encode(BlobChunk("att-1", 0, ByteArray(BlobProtocol.CHUNK_BYTES + 1)))))
        assertNull(BlobCodec.decode(BlobCodec.encode(BlobChunk("../x", 0, byteArrayOf(1)))))
        val zero = good.copyOf().also { it[1] = 0 }
        assertNull(BlobCodec.decode(zero))
    }

    @Test
    fun `only letters digits underscore and hyphen may become part of a path, and only a plain extension is kept`() {
        assertTrue(BlobProtocol.isSafeId("3f2a-9b_C"))
        listOf("", "a.b", "../x", "a/b", "a\\b", "a b", "x".repeat(65)).forEach { assertFalse(it, BlobProtocol.isSafeId(it)) }
        assertEquals(".JPG", BlobProtocol.safeExtension("photo.JPG"))
        assertEquals(".gz", BlobProtocol.safeExtension("archive.tar.gz"))
        assertEquals("", BlobProtocol.safeExtension("../../evil"))
        assertEquals("", BlobProtocol.safeExtension("x.a/b"))
        assertEquals("", BlobProtocol.safeExtension("x." + "a".repeat(11)))
    }

    @Test
    fun `the offer is written with all its fields even when they are zero, as the desktop reads them`() {
        val text = SyncCodec.encode(BlobOffer("a", "ok", 0, "", 0, 0))
        assertTrue(text, text.contains("\"offset\":0") && text.contains("\"length\":0") && text.contains("\"sizeBytes\":0"))
        assertEquals(BlobOffer("a", "missing"), SyncCodec.decode("""{"t":"blob_offer","attachmentId":"a","status":"missing"}"""))
    }

    @Test
    fun `a file reaches the other device byte for byte, one window per request`() {
        val (computer, phone) = pair()
        val content = bytes((2.5 * 1024 * 1024).toInt())
        share(computer, phone, "att-1", content)

        val result = link(computer, phone)

        assertTrue(result.idle)
        assertArrayEquals(content, phone.port.files["att-1"])
        assertEquals(listOf("att-1"), phone.received)
        val requests = result.toA.filterIsInstance<BlobRequest>()
        assertEquals(listOf(0L, BlobProtocol.WINDOW_BYTES.toLong(), 2L * BlobProtocol.WINDOW_BYTES), requests.map { it.offset })
        assertTrue(phone.port.parts.isEmpty())
    }

    @Test
    fun `an empty file arrives too, and several come one after the other`() {
        val (computer, phone) = pair()
        share(computer, phone, "att-empty", ByteArray(0))
        share(computer, phone, "att-2", bytes(70_000, 1))
        share(computer, phone, "att-3", bytes(5, 2))
        assertTrue(link(computer, phone).idle)
        assertEquals(0, phone.port.files.getValue("att-empty").size)
        assertArrayEquals(computer.port.files["att-2"], phone.port.files["att-2"])
        assertArrayEquals(computer.port.files["att-3"], phone.port.files["att-3"])
        assertEquals(3, phone.received.size)
        assertEquals(0, link(computer, phone).delivered) // nothing is asked twice
    }

    @Test
    fun `survives a link that loses, repeats and reorders frames`() {
        for (seed in 1..8) {
            val (computer, phone) = pair()
            val content = bytes(250_000 + seed * 1000, seed)
            share(computer, phone, "att-$seed", content)
            val result = link(computer, phone, seed = seed, drop = 0.15, duplicate = 0.2, reorder = 0.2)
            assertTrue("seed $seed", result.idle)
            assertArrayEquals("seed $seed", content, phone.port.files["att-$seed"])
        }
    }

    @Test
    fun `a file changed in transit fails its check, is thrown away, and arrives right on the next try`() {
        val (computer, phone) = pair()
        val content = bytes(150_000, 9)
        share(computer, phone, "att-1", content)

        val result = link(computer, phone, corruptFirstChunk = true)

        assertTrue(result.idle)
        assertTrue(phone.notes.any { it.contains("checksum") })
        assertArrayEquals(content, phone.port.files["att-1"])
        assertEquals(listOf("att-1"), phone.received)
        assertTrue(phone.port.markedMissing.contains("att-1")) // the row said so while it was wrong; the next try fixed the file
    }

    @Test
    fun `a transfer cut in the middle continues from what is on disk`() {
        val (computer, phone) = pair()
        val content = bytes(900_000, 5)
        share(computer, phone, "att-1", content)
        val cut = link(computer, phone, cutAfter = 6)
        assertFalse(cut.idle)
        val partial = phone.port.parts.getValue("att-1").size
        assertTrue(partial in 1 until content.size)

        phone.restart()
        computer.restart()
        val result = link(computer, phone)

        assertTrue(result.idle)
        assertEquals(partial.toLong(), result.toA.filterIsInstance<BlobRequest>().first().offset)
        assertArrayEquals(content, phone.port.files["att-1"])
    }

    @Test
    fun `a file over the limit is neither asked for nor sent`() {
        val small = Side(MemoryBlobPort(maxBytes = 1_000_000))
        val other = Side(MemoryBlobPort(maxBytes = 1_000_000))
        share(small, other, "att-1", bytes(1_200_000, 4))

        assertNull(runSuspend { other.port.wanted(emptySet()) })
        assertEquals(0, link(small, other).delivered)
        val answer = runSuspend { small.engine.receive(BlobRequest("att-1", 0)) }
        assertEquals(listOf<SyncFrame>(BlobOffer("att-1", "too_large", 0, "", 0, 0)), answer)
    }

    @Test
    fun `a request for a file this side does not have is answered missing and the asker gives up for this connection`() {
        val (computer, phone) = pair()
        share(computer, phone, "att-1", bytes(1000))
        computer.port.files.clear() // gone from the sender

        val result = link(computer, phone)

        assertTrue(result.idle)
        assertNull(phone.port.files["att-1"])
        assertTrue(phone.notes.any { it.contains("no file") })
        assertTrue(phone.port.markedMissing.contains("att-1"))
        assertEquals(0, link(computer, phone).delivered)
    }

    @Test
    fun `answers a request from the middle of a file, and one beyond the end starts again`() {
        val (computer, phone) = pair()
        val content = bytes(100_000, 8)
        share(computer, phone, "att-1", content)
        val sha = computer.port.sha(content)

        val middle = runSuspend { computer.engine.receive(BlobRequest("att-1", 70_000)) }
        assertEquals(BlobOffer("att-1", "ok", 100_000, sha, 70_000, 30_000), middle.first())
        assertEquals(BlobDone("att-1", 100_000, sha), middle.last())
        val beyond = runSuspend { computer.engine.receive(BlobRequest("att-1", 999_999)) }
        assertEquals(BlobOffer("att-1", "ok", 100_000, sha, 0, 100_000), beyond.first())
    }

    @Test
    fun `ignores a request with an id that is not safe, an answer nobody asked for, and a chunk out of turn`() {
        val (computer, _) = pair()
        val sha = "a".repeat(64)
        assertTrue(runSuspend { computer.engine.receive(BlobRequest("../../secret", 0)) }.isEmpty())
        assertTrue(runSuspend { computer.engine.receive(BlobOffer("nobody", "ok", 1, sha, 0, 1)) }.isEmpty())
        assertTrue(runSuspend { computer.engine.receive(BlobDone("nobody", 1, sha)) }.isEmpty())
        assertTrue(runSuspend { computer.engine.receive(BlobChunk("nobody", 0, byteArrayOf(1))) }.isEmpty())
        assertTrue(runSuspend { computer.engine.receive(Bye) }.isEmpty())
    }

    // --- next to the session ------------------------------------------------------------------------------------------

    private class StubEndpoint(var idle: Boolean = true) : SyncEndpoint {
        val received = mutableListOf<SyncFrame>()
        override val finished = false

        override suspend fun start() = emptyList<SyncFrame>()

        override suspend fun receive(frame: SyncFrame): List<SyncFrame> {
            received += frame
            return emptyList()
        }

        override suspend fun retry() = emptyList<SyncFrame>()

        override suspend fun poll() = emptyList<SyncFrame>()

        override suspend fun isIdle() = idle
    }

    @Test
    fun `blob frames go to the engine and everything else to the session, and a file is asked for as soon as the session is idle`() = runSuspend {
        val port = MemoryBlobPort().also { it.addRowOnly("att-1", "task-1", 10) }
        val stub = StubEndpoint(idle = false)
        val endpoint = BlobEndpoint(stub, BlobEngine(port, ready = { stub.idle }))

        assertTrue(endpoint.receive(Bye).isEmpty()) // the session is busy: no file is asked for yet
        assertEquals(listOf<SyncFrame>(Bye), stub.received)
        stub.idle = true
        val replies = endpoint.receive(Bye)
        assertEquals(listOf<SyncFrame>(BlobRequest("att-1", 0)), replies)

        // blob frames never reach the session
        endpoint.receive(BlobOffer("att-1", "missing"))
        assertEquals(listOf<SyncFrame>(Bye, Bye), stub.received)
        // the connection counts as busy while a file is wanted or on its way, and idle when there is nothing left
        assertTrue(endpoint.isIdle())
    }

    @Test
    fun `the endpoint is not idle while a file is wanted`() = runSuspend {
        val port = MemoryBlobPort().also { it.addRowOnly("att-1", "task-1", 10) }
        val endpoint = BlobEndpoint(StubEndpoint(), BlobEngine(port, ready = { true }))
        assertFalse(endpoint.isIdle())
        assertNotNull(endpoint.poll().filterIsInstance<BlobRequest>().firstOrNull())
        assertFalse(endpoint.isIdle())
    }
}
