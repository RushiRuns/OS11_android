package com.os11.domain.logic.sync

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.nio.ByteBuffer

/**
 * Attachment files over the sync connection (SYNC.md section 7, "Attachment blobs", and section 9). The desktop has the
 * same in `blob-protocol.ts`; both read the same text.
 */
object BlobProtocol {
    /** One chunk of a file on the wire. */
    const val CHUNK_BYTES = 64 * 1024

    /** What the sender sends for one request before it waits for the next one: the flow control. */
    const val WINDOW_BYTES = 1024 * 1024

    /** The default of `sync_attachment_max_mb`: a larger file is not transferred. */
    const val DEFAULT_MAX_MB = 25

    /** First byte of a chunk frame. A binary frame that starts with anything else is ignored. */
    const val CHUNK_MARKER: Byte = 0x01

    const val STATUS_OK = "ok"
    const val STATUS_MISSING = "missing"
    const val STATUS_TOO_LARGE = "too_large"

    private val safeId = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val extension = Regex("\\.([A-Za-z0-9]{1,10})$")

    /** Ids of tasks and attachments that may become part of a path: letters, digits, `_` and `-`, up to 64. */
    fun isSafeId(id: String): Boolean = safeId.matches(id)

    /** `.` and 1 to 10 letters or digits after the last dot of a file name, as written; empty when there is none. */
    fun safeExtension(filename: String): String = extension.find(filename)?.let { ".${it.groupValues[1]}" } ?: ""

    /**
     * Where the file of an attachment lives under the attachments folder: `<task id>/<attachment id><extension>`, or
     * null
     * when an id is not safe to make a path from. The file name the other device sent decides nothing but the
     * extension.
     */
    fun relativePath(taskId: String, id: String, filename: String): String? =
        if (isSafeId(taskId) && isSafeId(id)) "$taskId/$id${safeExtension(filename)}" else null
}

/** The frames of file transfer, which belong to the [BlobEngine] and never to the session. */
@Serializable
sealed interface BlobFrame : SyncFrame

/** Receiver to sender: send this file from byte [offset] (the length of what an interrupted transfer left, or 0). */
@Serializable
@SerialName("blob_request")
data class BlobRequest(val attachmentId: String, val offset: Long) : BlobFrame

/**
 * Sender to receiver, the answer to a [BlobRequest]. [status] is `ok`, `missing` (this device has no file for that row)
 * or `too_large`. With `ok`: [sizeBytes] and [sha256] (lowercase hex SHA-256 of the whole file) describe the file and
 * [length] bytes follow in chunks starting at [offset]. With any other status no bytes follow.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
@SerialName("blob_offer")
data class BlobOffer(
    val attachmentId: String,
    val status: String,
    @EncodeDefault val sizeBytes: Long = 0,
    @EncodeDefault val sha256: String = "",
    @EncodeDefault val offset: Long = 0,
    @EncodeDefault val length: Long = 0,
) : BlobFrame

/** Sender to receiver, after the last chunk of the file. */
@Serializable
@SerialName("blob_done")
data class BlobDone(val attachmentId: String, val sizeBytes: Long, val sha256: String) : BlobFrame

/**
 * One chunk of a file. It travels as a binary frame ([BlobCodec]), never as JSON: the serializer here only keeps the
 * sealed hierarchy of frames complete. Compare chunks with [sameAs], not `==` (it holds an array).
 */
@Serializable
@SerialName("blob_chunk")
class BlobChunk(val attachmentId: String, val offset: Long, val data: ByteArray) : BlobFrame {
    fun sameAs(other: BlobChunk): Boolean =
        attachmentId == other.attachmentId && offset == other.offset && data.contentEquals(other.data)
}

/**
 * The binary frame of a chunk: `0x01`, the id length (1 byte), the id (UTF-8), the offset (8 bytes, big-endian), the
 * data.
 */
object BlobCodec {
    private const val OFFSET_BYTES = 8
    private const val HEADER_FIXED = 2 + OFFSET_BYTES
    private const val ID_LENGTH_MAX = 255
    private const val BYTE_MASK = 0xFF

    fun encode(chunk: BlobChunk): ByteArray {
        val id = chunk.attachmentId.toByteArray(Charsets.UTF_8)
        require(id.size in 1..ID_LENGTH_MAX) { "The attachment id must be 1 to 255 bytes" }
        val buffer = ByteBuffer.allocate(HEADER_FIXED + id.size + chunk.data.size)
        buffer.put(BlobProtocol.CHUNK_MARKER).put(id.size.toByte()).put(id).putLong(chunk.offset).put(chunk.data)
        return buffer.array()
    }

    /** The chunk in a binary frame, or null for anything that is not a well-formed chunk (it is ignored). */
    fun decode(bytes: ByteArray): BlobChunk? {
        val idLength = if (bytes.size > 1) bytes[1].toInt() and BYTE_MASK else 0
        val dataStart = HEADER_FIXED + idLength
        val wellFormed = bytes.size > dataStart && bytes[0] == BlobProtocol.CHUNK_MARKER && idLength >= 1
        val id = if (wellFormed) String(bytes, 2, idLength, Charsets.UTF_8) else ""
        val offset = if (wellFormed) ByteBuffer.wrap(bytes, 2 + idLength, OFFSET_BYTES).long else -1L
        val acceptable = wellFormed && BlobProtocol.isSafeId(id) && offset >= 0 &&
            bytes.size - dataStart <= BlobProtocol.CHUNK_BYTES
        return if (acceptable) BlobChunk(id, offset, bytes.copyOfRange(dataStart, bytes.size)) else null
    }
}
