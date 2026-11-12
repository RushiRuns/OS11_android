@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.domain.sync

import com.os11.domain.logic.sync.Auth
import com.os11.domain.logic.sync.Challenge
import com.os11.domain.logic.sync.ClientAuthGate
import com.os11.domain.logic.sync.DeviceAuth
import com.os11.domain.logic.sync.ErrorFrame
import com.os11.domain.logic.sync.Hello
import com.os11.domain.logic.sync.PairOk
import com.os11.domain.logic.sync.PairRequest
import com.os11.domain.logic.sync.PairingClient
import com.os11.domain.logic.sync.PairingOutcome
import com.os11.domain.logic.sync.PairingPayload
import com.os11.domain.logic.sync.PairingPayloadResult
import com.os11.domain.logic.sync.PairingPayloads
import com.os11.domain.logic.sync.ServerAuthGate
import com.os11.domain.logic.sync.SyncCodec
import com.os11.domain.logic.sync.SyncEndpoint
import com.os11.domain.logic.sync.SyncFrame
import com.os11.domain.logic.sync.SyncSession
import com.os11.domain.time.TestClock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@Serializable
private data class AuthVectorFile(val cases: List<AuthVector>)

@Serializable
private data class AuthVector(
    val id: String,
    val secretHex: String,
    val nonceHex: String,
    val deviceId: String,
    val macHex: String,
)

private const val FP = "ab12cd34ef56ab12cd34ef56ab12cd34ef56ab12cd34ef56ab12cd34ef56ab12"

private fun qr(
    v: Int = 1,
    host: String = "192.168.1.20",
    port: Int = 7411,
    fp: String = FP,
    otp: String = "tok-1",
    dev: String = "desk0001",
    name: String = "Krishna's PC",
) = """{"v":$v,"host":"$host","port":$port,"fp":"$fp","otp":"$otp","dev":"$dev","name":"$name"}"""

/** The desktop's side of first pairing, as the reference the desktop must match: a single-use token that expires. */
private class FakePairingHost(
    private val deviceId: String,
    private val otp: String,
    private val clock: TestClock,
    private val issuedAt: Long = clock.wallMs(),
) {
    var secret: ByteArray? = null
        private set
    private var used = false
    var pairedDevice: String? = null
        private set

    fun receive(frame: SyncFrame): List<SyncFrame> {
        if (frame !is PairRequest) return emptyList()
        return when {
            used || frame.otp != otp -> listOf(ErrorFrame("otp_invalid", "Unknown or used token"))
            clock.wallMs() - issuedAt > FIVE_MINUTES -> listOf(ErrorFrame("otp_expired", "Token expired"))
            else -> {
                used = true
                pairedDevice = frame.deviceId
                secret = DeviceAuth.newSecret()
                listOf(PairOk(deviceId, "Desk", DeviceAuth.toHex(secret!!)))
            }
        }
    }

    companion object {
        const val FIVE_MINUTES = 5 * 60 * 1000L
    }
}

class AuthPairingTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun device(name: String) = SimDevice(name, TestClock(1_760_000_000_000L))

    private fun title(v: String) = mapOf("title" to JsonPrimitive(v))

    // --- challenge-response -------------------------------------------------------------------------------------

    @Test
    fun `the answers match the vectors made by an independent implementation`() {
        val text = javaClass.classLoader!!.getResource("vectors/sync/auth_vectors.json")!!.readText()
        val file = json.decodeFromString(AuthVectorFile.serializer(), text)
        assertTrue(file.cases.size >= 5)
        file.cases.forEach {
            assertEquals(it.id, it.macHex, DeviceAuth.mac(DeviceAuth.fromHex(it.secretHex), it.nonceHex, it.deviceId))
            assertTrue(it.id, DeviceAuth.verify(DeviceAuth.fromHex(it.secretHex), it.nonceHex, it.deviceId, it.macHex))
            assertTrue(
                "upper case hex is the same answer",
                DeviceAuth.verify(DeviceAuth.fromHex(it.secretHex), it.nonceHex, it.deviceId, it.macHex.uppercase()),
            )
        }
    }

    @Test
    fun `a wrong secret, device id, nonce or malformed answer does not verify`() {
        val secret = DeviceAuth.newSecret()
        val nonce = DeviceAuth.newNonce()
        val good = DeviceAuth.mac(secret, nonce, "phone")
        assertTrue(DeviceAuth.verify(secret, nonce, "phone", good))
        assertFalse(DeviceAuth.verify(DeviceAuth.newSecret(), nonce, "phone", good))
        assertFalse(DeviceAuth.verify(secret, nonce, "phone2", good))
        assertFalse(DeviceAuth.verify(secret, DeviceAuth.newNonce(), "phone", good))
        assertFalse(DeviceAuth.verify(secret, nonce, "phone", "zz"))
        assertFalse(DeviceAuth.verify(secret, "not hex", "phone", good))
        assertFalse(DeviceAuth.verify(secret, nonce, "phone", ""))
        assertNotEquals(DeviceAuth.newNonce(), DeviceAuth.newNonce())
        assertEquals(64, DeviceAuth.newNonce().length)
    }

    // --- the QR payload -----------------------------------------------------------------------------------------

    @Test
    fun `a good QR text is read and its fingerprint normalised`() {
        val valid = PairingPayloads.parse(
            qr(fp = FP.uppercase().chunked(2).joinToString(":")),
        ) as PairingPayloadResult.Valid
        assertEquals(PairingPayload(1, "192.168.1.20", 7411, FP, "tok-1", "desk0001", "Krishna's PC"), valid.payload)
    }

    @Test
    fun `bad QR texts are refused with a reason`() {
        fun reason(text: String) = (PairingPayloads.parse(text) as PairingPayloadResult.Invalid).reason
        assertEquals("unsupported_version", reason(qr(v = 2)))
        assertEquals("bad_host", reason(qr(host = " ")))
        assertEquals("bad_host", reason(qr(host = "evil.example/x")))
        assertEquals("bad_port", reason(qr(port = 0)))
        assertEquals("bad_port", reason(qr(port = 70000)))
        assertEquals("bad_fingerprint", reason(qr(fp = "abcd")))
        assertEquals("bad_fingerprint", reason(qr(fp = "g".repeat(64))))
        assertEquals("bad_token", reason(qr(otp = " ")))
        assertEquals("bad_device", reason(qr(dev = "")))
        assertEquals("not_json", reason("https://example.com"))
        assertEquals("not_json", reason("""{"v":1}"""))
        assertEquals("too_long", reason("x".repeat(3000)))
    }

    // --- first pairing -------------------------------------------------------------------------------------------

    private fun payload() = (PairingPayloads.parse(qr()) as PairingPayloadResult.Valid).payload

    @Test
    fun `pairing hands the phone the desktop identity and a secret that then authenticates`() {
        val host = FakePairingHost("desk0001", "tok-1", TestClock(1_760_000_000_000L))
        val client = PairingClient(payload(), "phone001", "Pixel")

        val request = client.start().single() as PairRequest
        assertEquals(PairRequest("tok-1", "phone001", "Pixel"), request)
        val outcome = client.receive(SyncCodec.decode(SyncCodec.encode(host.receive(request).single())))

        val paired = (outcome as PairingOutcome.Paired).peer
        assertEquals("desk0001", paired.deviceId)
        assertEquals("192.168.1.20", paired.host)
        assertEquals(7411, paired.port)
        assertEquals(FP, paired.fingerprint)
        assertTrue(paired.secret.contentEquals(host.secret!!))
        assertEquals("phone001", host.pairedDevice)
        assertFalse("the secret never shows in logs", paired.toString().contains(DeviceAuth.toHex(paired.secret)))
        assertTrue(client.finished)
        assertEquals(null, client.receive(PairOk("desk0001", "Desk", DeviceAuth.toHex(DeviceAuth.newSecret()))))
    }

    @Test
    fun `a token works once and expires after five minutes`() {
        val clock = TestClock(1_760_000_000_000L)
        val host = FakePairingHost("desk0001", "tok-1", clock)
        val first = PairingClient(payload(), "phone001", "Pixel")
        assertTrue(first.receive(host.receive(first.start().single()).single()) is PairingOutcome.Paired)

        val second = PairingClient(payload(), "phone002", "Other")
        val reused = second.receive(host.receive(second.start().single()).single()) as PairingOutcome.Failed
        assertEquals("otp_invalid", reused.code)

        val late = FakePairingHost("desk0001", "tok-1", clock)
        clock.advanceBy(FakePairingHost.FIVE_MINUTES + 1)
        val expired = PairingClient(payload(), "phone003", "Late")
        assertEquals(
            "otp_expired",
            (expired.receive(late.receive(expired.start().single()).single()) as PairingOutcome.Failed).code,
        )
    }

    @Test
    fun `an answer from another desktop or with a bad secret is refused`() {
        val other = PairingClient(payload(), "phone001", "Pixel")
        val mismatch = other.receive(
            PairOk("impostor", "X", DeviceAuth.toHex(DeviceAuth.newSecret())),
        ) as PairingOutcome.Failed
        assertEquals("device_mismatch", mismatch.code)

        val short = PairingClient(payload(), "phone001", "Pixel")
        assertEquals("bad_secret", (short.receive(PairOk("desk0001", "Desk", "abcd")) as PairingOutcome.Failed).code)
        val notHex = PairingClient(payload(), "phone001", "Pixel")
        assertEquals(
            "bad_secret",
            (notHex.receive(PairOk("desk0001", "Desk", "zz".repeat(32))) as PairingOutcome.Failed).code,
        )
    }

    // --- authenticated sessions ----------------------------------------------------------------------------------

    /** Two endpoints joined by JSON text; [dropToServer] / [dropToClient] lose the n-th frame going that way (1-based). */
    private class Wire(
        private val client: SyncEndpoint,
        private val server: SyncEndpoint,
        private val dropToServer: Set<Int> = emptySet(),
        private val dropToClient: Set<Int> = emptySet(),
    ) {
        val toServerLog = mutableListOf<SyncFrame>()
        val toClientLog = mutableListOf<SyncFrame>()
        private var sentToServer = 0
        private var sentToClient = 0

        fun run(first: List<SyncFrame>) {
            val toServer = ArrayDeque(first)
            val toClient = ArrayDeque<SyncFrame>()
            while (toServer.isNotEmpty() || toClient.isNotEmpty()) {
                if (toServer.isNotEmpty()) {
                    val f = SyncCodec.decode(SyncCodec.encode(toServer.removeFirst()))
                    sentToServer++
                    toServerLog += f
                    if (sentToServer !in dropToServer) toClient += runSuspend { server.receive(f) }
                }
                if (toClient.isNotEmpty()) {
                    val f = SyncCodec.decode(SyncCodec.encode(toClient.removeFirst()))
                    sentToClient++
                    toClientLog += f
                    if (sentToClient !in dropToClient) toServer += runSuspend { client.receive(f) }
                }
            }
        }

        fun retry() = run(runSuspend { client.retry() })
    }

    private val secret = DeviceAuth.newSecret()

    private fun gates(
        a: SimDevice,
        b: SimDevice,
        clientSecret: ByteArray = secret,
    ): Pair<ClientAuthGate, ServerAuthGate> {
        val phone = ClientAuthGate(SyncSession(SimPeerStore(a), b.name), a.name, clientSecret)
        val desk = ServerAuthGate(SyncSession(SimPeerStore(b), a.name), { if (it == a.name) secret else null })
        return phone to desk
    }

    @Test
    fun `after the challenge the two devices exchange their changes`() {
        val a = device("phone001")
        val b = device("desk0001")
        a.upsert("tasks", "t1", title("from phone"))
        b.upsert("tasks", "t2", title("from desk"))
        val (phone, desk) = gates(a, b)
        val wire = Wire(phone, desk)

        wire.run(runSuspend { phone.start() })

        assertTrue(wire.toServerLog.first() is Hello)
        assertTrue(wire.toClientLog.first() is Challenge)
        assertTrue(wire.toServerLog[1] is Auth)
        assertTrue(a.has("tasks", "t2"))
        assertTrue(b.has("tasks", "t1"))
        assertEquals(a.snapshot(), b.snapshot())
        assertTrue(runSuspend { phone.isIdle() && desk.isIdle() })
    }

    @Test
    fun `a wrong secret is refused and nothing is applied`() {
        val a = device("phone001")
        val b = device("desk0001")
        a.upsert("tasks", "t1", title("secret work"))
        val (phone, desk) = gates(a, b, clientSecret = DeviceAuth.newSecret())
        val wire = Wire(phone, desk)

        wire.run(runSuspend { phone.start() })

        assertEquals("auth_failed", (wire.toClientLog.filterIsInstance<ErrorFrame>().single()).code)
        assertFalse(b.has("tasks", "t1"))
        assertTrue(desk.finished)
        assertTrue(phone.finished)
        assertTrue("a failed gate stays shut", runSuspend { desk.receive(Auth("00")) }.isEmpty())
    }

    @Test
    fun `an unpaired device is refused at hello`() {
        val a = device("phone001")
        val b = device("desk0001")
        val phone = ClientAuthGate(SyncSession(SimPeerStore(a), b.name), a.name, secret)
        val desk = ServerAuthGate(SyncSession(SimPeerStore(b), a.name), { null })
        val wire = Wire(phone, desk)

        wire.run(runSuspend { phone.start() })

        assertEquals("unknown_peer", wire.toClientLog.filterIsInstance<ErrorFrame>().single().code)
        assertTrue(wire.toClientLog.none { it is Challenge })
    }

    @Test
    fun `nothing but hello reaches the session before the answer`() {
        val a = device("phone001")
        val b = device("desk0001")
        a.upsert("tasks", "t1", title("x"))
        val (_, desk) = gates(a, b)

        val reply =
            runSuspend {
                desk.receive(
                    com.os11.domain.logic.sync.Changes(
                        "b",
                        1,
                        1,
                        SimPeerStore(a).let {
                            runSuspend { it.outboxAfter(0, 5) }
                        },
                    ),
                )
            }

        assertEquals("auth_required", (reply.single() as ErrorFrame).code)
        assertFalse(b.has("tasks", "t1"))
        assertEquals(
            "auth_required",
            (
                runSuspend {
                    gates(a, b).second.receive(Auth("aa"))
                }.single() as ErrorFrame
                ).code,
        )
    }

    @Test
    fun `a lost challenge, a lost answer and a lost hello ack all recover by retry`() {
        for ((toServer, toClient) in listOf(
            emptySet<Int>() to setOf(1),
            setOf(2) to emptySet(),
            emptySet<Int>() to setOf(2),
            setOf(1) to emptySet(),
        )) {
            val a = device("phone001")
            val b = device("desk0001")
            a.upsert("tasks", "t1", title("from phone"))
            val (phone, desk) = gates(a, b)
            val wire = Wire(phone, desk, dropToServer = toServer, dropToClient = toClient)

            wire.run(runSuspend { phone.start() })
            repeat(3) { wire.retry() }

            assertTrue("$toServer $toClient", b.has("tasks", "t1"))
            assertEquals("$toServer $toClient", a.snapshot(), b.snapshot())
            assertTrue(wire.toClientLog.none { it is ErrorFrame })
        }
    }

    @Test
    fun `a replayed old answer does not open a new connection`() {
        val a = device("phone001")
        val b = device("desk0001")
        val (phone, desk) = gates(a, b)
        val first = Wire(phone, desk)
        first.run(runSuspend { phone.start() })
        val oldAnswer = first.toServerLog.filterIsInstance<Auth>().single()

        // A new connection gets a new nonce, so the old answer no longer fits.
        val (_, freshDesk) = gates(a, b)
        runSuspend { freshDesk.receive(Hello("phone001", 1, 1, 0)) }
        val reply = runSuspend { freshDesk.receive(oldAnswer) }

        assertEquals("auth_failed", (reply.single() as ErrorFrame).code)
    }

    @Test
    fun `pairing and challenge frames round trip as json with a t field`() {
        val frames = listOf(
            PairRequest("tok", "phone001", "Pixel"),
            PairOk("desk0001", "Desk", "ab".repeat(32)),
            Challenge("cd".repeat(32)),
            Auth("ef".repeat(32)),
        )
        frames.forEach { assertEquals(it, SyncCodec.decode(SyncCodec.encode(it))) }
        assertTrue(SyncCodec.encode(frames[0]).contains("\"t\":\"pair\""))
        assertTrue(SyncCodec.encode(frames[1]).contains("\"t\":\"pair_ok\""))
        assertTrue(SyncCodec.encode(frames[2]).contains("\"t\":\"challenge\""))
        assertTrue(SyncCodec.encode(frames[3]).contains("\"t\":\"auth\""))
    }
}
