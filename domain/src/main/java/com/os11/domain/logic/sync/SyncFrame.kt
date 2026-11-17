package com.os11.domain.logic.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Numbers both devices must agree on before they exchange anything (SYNC.md section 8). */
object SyncProtocol {
    /** The shape of the frames and the session. */
    const val PROTOCOL_VERSION = 1

    /**
     * Bumps only when synced fields, entities or merge groups change; a different value refuses the session. Version 1
     * includes ADR-A18 (a deleted row keeps its data): sync has never shipped, so no earlier version exists.
     */
    const val SYNC_SCHEMA_VERSION = 1

    const val MAX_BATCH_ITEMS = 200
    const val MAX_BATCH_BYTES = 256 * 1024
}

/** One outbox entry on the wire: the sender's sequence number and the change. */
@Serializable
data class SyncItem(val seq: Long, val change: Change)

/**
 * The text frames of SYNC.md section 9, each a JSON object with a `t` field. Blob frames (S3) are added with their
 * phase.
 */
@Serializable
sealed interface SyncFrame

/** First frame of a session. [cursor] is the highest sequence number of the *peer's* outbox this device has applied. */
@Serializable
@SerialName("hello")
data class Hello(val deviceId: String, val protocolVersion: Int, val syncSchemaVersion: Int, val cursor: Long) :
    SyncFrame

/** Answer to [Hello], same content: the responder's identity, versions and cursor. */
@Serializable
@SerialName("hello_ack")
data class HelloAck(val deviceId: String, val protocolVersion: Int, val syncSchemaVersion: Int, val cursor: Long) :
    SyncFrame

/** A batch of the sender's outbox, in ascending sequence order. [batchId] is what the [Ack] names. */
@Serializable
@SerialName("changes")
data class Changes(val batchId: String, val fromSeq: Long, val toSeq: Long, val items: List<SyncItem>) : SyncFrame

/** Everything up to [upToSeq] of the sender's outbox in batch [batchId] is applied; the sender may move on. */
@Serializable
@SerialName("ack")
data class Ack(val batchId: String, val upToSeq: Long) : SyncFrame

/**
 * First pairing, client to server (SYNC.md section 9): the one-time token from the QR code and the client's own
 * identity. Sent instead of [Hello], on a connection that has not been paired yet.
 */
@Serializable
@SerialName("pair")
data class PairRequest(val otp: String, val deviceId: String, val deviceName: String) : SyncFrame

/** The server accepted the token: its identity and the long-lived [deviceSecret] (32 random bytes as lowercase hex). */
@Serializable
@SerialName("pair_ok")
data class PairOk(val deviceId: String, val deviceName: String, val deviceSecret: String) : SyncFrame

/** Server to client after [Hello]: a fresh random [nonce] (32 bytes as lowercase hex) the client must sign. */
@Serializable
@SerialName("challenge")
data class Challenge(val nonce: String) : SyncFrame

/** Client to server: `HMAC-SHA256(device_secret, nonce || client device id)` as lowercase hex (see [DeviceAuth]). */
@Serializable
@SerialName("auth")
data class Auth(val mac: String) : SyncFrame

/**
 * Either side asks the other for everything it has (SYNC.md section 8). The receiver queues a snapshot of its data and
 * sends it as ordinary batches. [reason] is free text for logs; a frame without it is accepted.
 */
@Serializable
@SerialName("resync_request")
data class ResyncRequest(val reason: String = "") : SyncFrame

@Serializable
@SerialName("error")
data class ErrorFrame(val code: String, val message: String) : SyncFrame

@Serializable
@SerialName("ping")
data object Ping : SyncFrame

@Serializable
@SerialName("pong")
data object Pong : SyncFrame

@Serializable
@SerialName("bye")
data object Bye : SyncFrame

/** Frames as JSON text; the discriminator is the `t` field. */
object SyncCodec {
    private val json = Json {
        classDiscriminator = "t"
        ignoreUnknownKeys = true
    }

    fun encode(frame: SyncFrame): String = json.encodeToString(SyncFrame.serializer(), frame)

    fun decode(text: String): SyncFrame = json.decodeFromString(SyncFrame.serializer(), text)

    /** The size of a change on the wire, for the batch size limit. */
    fun size(item: SyncItem): Int = json.encodeToString(SyncItem.serializer(), item).length
}
