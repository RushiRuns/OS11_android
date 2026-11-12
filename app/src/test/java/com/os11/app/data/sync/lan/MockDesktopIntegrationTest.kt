package com.os11.app.data.sync.lan

import com.os11.app.data.sync.lan.SyncSessionRunner.Config
import com.os11.app.data.sync.lan.SyncSessionRunner.Outcome
import com.os11.app.data.sync.lan.TransportException.Kind
import com.os11.domain.logic.sync.ClientAuthGate
import com.os11.domain.logic.sync.DeviceAuth
import com.os11.domain.logic.sync.PairedPeer
import com.os11.domain.logic.sync.PairingOutcome
import com.os11.domain.logic.sync.PairingPayload
import com.os11.domain.logic.sync.SyncSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * The phone's real pairing, pinned-TLS transport, auth gate and session runner against the Node mock desktop
 * (`tools/mock-desktop`), which is a second, independent implementation of SYNC.md. A misreading that both sides of a
 * Kotlin-only test would share (the HMAC input, a field name, the order of frames) shows up here. Skipped when Node or
 * the mock's packages (`npm install` in that folder) are not there.
 */
class MockDesktopIntegrationTest {
    private val mockDir = File("../tools/mock-desktop")
    private val events = CopyOnWriteArrayList<JsonObject>()
    private var process: Process? = null

    private class Desk(val host: String, val port: Int, val fingerprint: String, val deviceId: String)

    private lateinit var desk: Desk

    @Before
    fun startMock() {
        assumeTrue("the mock desktop is not in this checkout", File(mockDir, "src/server.js").exists())
        assumeTrue("run npm install in tools/mock-desktop", File(mockDir, "node_modules/ws").exists())
        val nodeWorks = runCatching {
            ProcessBuilder("node", "--version").redirectErrorStream(true).start().waitFor(10, TimeUnit.SECONDS)
        }.getOrDefault(false)
        assumeTrue("Node is not on the PATH", nodeWorks)

        val state = Files.createTempDirectory("os11-mock-desktop").toFile()
        val started = ProcessBuilder(
            "node", "src/server.js", "--json", "--port", "0", "--host", "127.0.0.1",
            "--state", state.absolutePath, "--fresh", "--outbox", "3",
        ).directory(mockDir).redirectErrorStream(true).start()
        process = started
        thread(isDaemon = true) {
            started.inputStream.bufferedReader().forEachLine { line ->
                runCatching { Json.parseToJsonElement(line).jsonObject }.getOrNull()?.let { events += it }
            }
        }
        val listening = waitFor("listening")
        desk = Desk(
            "127.0.0.1",
            listening.getValue("port").jsonPrimitive.int,
            listening.getValue("fingerprint").jsonPrimitive.content,
            listening.getValue("deviceId").jsonPrimitive.content,
        )
    }

    @After
    fun stopMock() {
        process?.destroyForcibly()?.waitFor(10, TimeUnit.SECONDS)
    }

    private fun named(name: String) = events.filter { it["event"]?.jsonPrimitive?.content == name }

    /** The first event called [name] after the first [skip] of them. */
    private fun waitFor(name: String, skip: Int = 0, timeoutMs: Long = 20_000): JsonObject {
        val until = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < until) {
            named(name).getOrNull(skip)?.let { return it }
            Thread.sleep(25)
        }
        error("The mock desktop never reported '$name'. Saw: ${events.map { it["event"] }}")
    }

    private fun currentToken(skip: Int = 0) =
        waitFor("pairing", skip).getValue("payload").jsonObject.getValue("otp").jsonPrimitive.content

    private fun payload(otp: String) =
        PairingPayload(1, desk.host, desk.port, desk.fingerprint, otp, desk.deviceId, "Mock")

    private fun transport(fingerprint: String = desk.fingerprint) =
        LanWebSocketTransport(desk.host, desk.port, fingerprint)

    private fun real(block: suspend () -> Unit) = runBlocking {
        withContext(Dispatchers.Default) { withTimeout(60_000) { block() } }
    }

    private suspend fun pair(phoneId: String = "phone-1", otp: String = currentToken()): PairingOutcome =
        PairingRunner().pair(transport(), payload(otp), phoneId, "Pixel")

    private suspend fun sync(store: MemoryPeerStore, peer: PairedPeer, secret: ByteArray = peer.secret): Outcome {
        val gate = ClientAuthGate(SyncSession(store, peer.deviceId), store.deviceId, secret)
        return SyncSessionRunner(gate, transport().connect(), Config(tickMs = 20, quietMs = 400)).run()
    }

    @Test
    fun `pairing then a session moves changes both ways against the Node desktop`() = real {
        val paired = (pair() as PairingOutcome.Paired).peer
        assertEquals(desk.deviceId, paired.deviceId)
        assertEquals(DeviceAuth.SECRET_BYTES, paired.secret.size)
        waitFor("paired")

        val phone = MemoryPeerStore("phone-1", listOf("from the phone"))
        assertEquals(Outcome.Ended, sync(phone, paired))

        assertEquals(listOf("Mock task 1", "Mock task 2", "Mock task 3"), phone.appliedTitles())
        assertEquals(1L, phone.acked[desk.deviceId])
        val applied = waitFor("applied")
        assertEquals(listOf("from the phone"), applied.getValue("titles").jsonArray.map { it.jsonPrimitive.content })
        waitFor("authenticated")
    }

    @Test
    fun `a second session resumes from the cursors and moves nothing again`() = real {
        val paired = (pair() as PairingOutcome.Paired).peer
        val phone = MemoryPeerStore("phone-1", listOf("only once"))
        assertEquals(Outcome.Ended, sync(phone, paired))
        waitFor("applied")

        assertEquals(Outcome.Ended, sync(phone, paired))
        delay(300)

        assertEquals("the desktop's three tasks arrived once", 3, phone.applied.size)
        assertEquals("the phone's change arrived once", 1, named("applied").size)
    }

    @Test
    fun `a token pairs one phone and then a fresh token is shown`() = real {
        val first = currentToken()
        assertTrue(pair(otp = first) is PairingOutcome.Paired)

        val second = currentToken(skip = 1)
        assertNotEquals(first, second)
        val reused = pair(phoneId = "phone-2", otp = first) as PairingOutcome.Failed
        assertEquals("otp_invalid", reused.code)
        assertTrue(pair(phoneId = "phone-2", otp = second) is PairingOutcome.Paired)
    }

    @Test
    fun `a wrong device secret is refused by the Node desktop and nothing is applied`() = real {
        val paired = (pair() as PairingOutcome.Paired).peer
        val phone = MemoryPeerStore("phone-1", listOf("must not arrive"))

        val outcome = sync(phone, paired, secret = DeviceAuth.newSecret())

        assertEquals("auth_failed", (outcome as Outcome.Refused).code)
        assertTrue(phone.applied.isEmpty())
        assertTrue(named("applied").isEmpty())
    }

    @Test
    fun `a phone that never paired is refused at hello`() = real {
        val stranger = PairedPeer(desk.deviceId, "Mock", desk.host, desk.port, desk.fingerprint, DeviceAuth.newSecret())
        val outcome = sync(MemoryPeerStore("never-paired", listOf("x")), stranger)
        assertEquals("unknown_peer", (outcome as Outcome.Refused).code)
    }

    @Test
    fun `another certificate is refused against the real OpenSSL certificate`() = real {
        val failure = try {
            transport(fingerprint = "00".repeat(32)).connect().close()
            null
        } catch (e: TransportException) {
            e
        }
        assertEquals(Kind.CERTIFICATE_MISMATCH, failure?.kind)
        assertTrue("the token was never presented", named("paired").isEmpty())
    }

    @Test
    fun `the pairing payload has exactly the fields the phone parses`() = real {
        // The pairing payload the mock prints is what a QR code would carry: exactly the fields the phone parses.
        val listing = named("pairing").first().getValue("payload").jsonObject
        assertEquals(setOf("v", "host", "port", "fp", "otp", "dev", "name"), listing.keys)
        assertEquals(64, listing.getValue("fp").jsonPrimitive.content.length)
    }
}
