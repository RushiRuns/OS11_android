package com.os11.app.data.sync

import com.os11.app.data.db.OS11Database
import com.os11.app.data.db.entities.AttachmentEntity
import com.os11.app.data.files.AttachmentStorageManager
import com.os11.app.di.IoDispatcher
import com.os11.domain.logic.sync.BlobPort
import com.os11.domain.logic.sync.BlobProtocol
import com.os11.domain.logic.sync.ServeResult
import com.os11.domain.logic.sync.WantedBlob
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Removes the files of attachments that a computer deleted (SYNC.md section 7, "Delete"): the attachment, or a task
 * with
 * all its attachments. Never throws; a file that cannot be removed now is only wasted space.
 */
interface AttachmentFiles {
    suspend fun deleteFile(taskId: String, id: String, filename: String)

    suspend fun deleteTaskFiles(taskId: String)
}

@Singleton
class StorageAttachmentFiles @Inject constructor(private val storage: AttachmentStorageManager) : AttachmentFiles {
    override suspend fun deleteFile(taskId: String, id: String, filename: String) {
        runCatching { storage.deleteAttachmentFile(taskId, filename, id) }
    }

    override suspend fun deleteTaskFiles(taskId: String) {
        // a task id that is not safe to make a path from has no folder here
        if (BlobProtocol.isSafeId(taskId)) runCatching { storage.deleteTaskAttachments(taskId) }
    }
}

/** What the phone's side of the file transfer needs besides the files themselves. */
interface ThumbnailMaker {
    fun make(taskId: String, id: String, file: File)
}

/**
 * The disk and the `attachments` table behind the file transfer (SYNC.md section 7, "Attachment blobs"). A file lives
 * at
 * `<attachments folder>/<task id>/<attachment id><extension>`; the name the computer sent is never used as a path, and
 * a
 * task or attachment id that is not made of letters, digits, `_` and `-` is never asked for. `blob_state` is local: it
 * is
 * `pending` for a row that arrived without its file, `present` once the file is here and checked, `missing` when the
 * computer has no file for it or the check failed.
 */
@Singleton
@Suppress("TooManyFunctions")
class AttachmentBlobPort(
    private val db: OS11Database,
    private val root: File,
    private val io: CoroutineDispatcher,
    private val thumbnails: ThumbnailMaker? = null,
    maxMb: Int = BlobProtocol.DEFAULT_MAX_MB,
) : BlobPort {
    @Inject
    constructor(
        db: OS11Database,
        storage: AttachmentStorageManager,
        @IoDispatcher io: CoroutineDispatcher,
    ) : this(
        db,
        storage.getAttachmentsBaseDir(),
        io,
        object : ThumbnailMaker {
            override fun make(taskId: String, id: String, file: File) {
                storage.createThumbnail(taskId, id, file)
            }
        },
    )

    override val maxBytes: Long = maxMb.toLong() * 1024 * 1024

    private class Hashed(val size: Long, val modified: Long, val sha256: String)

    private val hashes = ConcurrentHashMap<String, Hashed>()

    private fun fileOf(row: AttachmentEntity): File? =
        BlobProtocol.relativePath(row.taskId, row.id, row.filename)?.let { File(root, it) }

    /**
     * A file made on this phone is `<id>.<ext>` under its task, which is the same place; an older name is still found.
     */
    private fun existingFile(row: AttachmentEntity): File? {
        val derived = fileOf(row)?.takeIf { it.isFile }
        return derived ?: ownNamedFile(row)?.takeIf { it.isFile }
    }

    private fun ownNamedFile(row: AttachmentEntity): File? {
        val plainName = row.filename.isNotEmpty() && row.filename == File(row.filename).name && ".." !in row.filename
        return if (plainName && BlobProtocol.isSafeId(row.taskId)) File(File(root, row.taskId), row.filename) else null
    }

    override suspend fun wanted(skip: Set<String>): WantedBlob? = withContext(io) {
        val candidates = db.attachmentDao().getNotPresent().filter {
            it.id !in skip && it.sizeBytes in 0..maxBytes && fileOf(it) != null
        }
        val (here, missing) = candidates.partition { existingFile(it) != null }
        // The file is here although the row says it is not (an earlier run was cut off after the move).
        here.forEach { db.attachmentDao().setBlobState(it.id, "present") }
        missing.firstOrNull()?.let { WantedBlob(it.id, it.taskId, it.sizeBytes) }
    }

    override suspend fun describe(attachmentId: String): ServeResult = withContext(io) {
        val row = db.attachmentDao().getById(attachmentId)
        val file = row?.takeIf { !it.isLink }?.let(::existingFile)
        when {
            file == null -> ServeResult.Missing
            file.length() > maxBytes -> ServeResult.TooLarge
            else -> {
                val known = hashes[attachmentId]
                val sha = if (known != null && known.size == file.length() && known.modified == file.lastModified()) {
                    known.sha256
                } else {
                    sha256Of(file).also { hashes[attachmentId] = Hashed(file.length(), file.lastModified(), it) }
                }
                ServeResult.Ok(file.length(), sha)
            }
        }
    }

    override suspend fun read(attachmentId: String, offset: Long, length: Int): ByteArray = withContext(io) {
        val row = checkNotNull(db.attachmentDao().getById(attachmentId)) { "No such attachment" }
        val file = checkNotNull(existingFile(row)) { "No file for this attachment" }
        RandomAccessFile(file, "r").use { input ->
            input.seek(offset)
            val buffer = ByteArray(length)
            var read = 0
            while (read < length) {
                val n = input.read(buffer, read, length - read)
                if (n < 0) break
                read += n
            }
            if (read == length) buffer else buffer.copyOf(read)
        }
    }

    private suspend fun partFile(attachmentId: String): File? =
        db.attachmentDao().getById(attachmentId)?.let(::fileOf)?.let { File("${it.path}.part") }

    override suspend fun partialLength(attachmentId: String): Long = withContext(io) {
        partFile(attachmentId)?.takeIf { it.isFile }?.length() ?: 0L
    }

    override suspend fun append(attachmentId: String, offset: Long, data: ByteArray): Boolean = withContext(io) {
        val part = partFile(attachmentId) ?: return@withContext false
        val length = if (part.isFile) part.length() else 0L
        if (length != offset) return@withContext false
        part.parentFile?.mkdirs()
        part.appendBytes(data)
        true
    }

    override suspend fun discard(attachmentId: String) {
        withContext(io) { partFile(attachmentId)?.delete() }
    }

    @Suppress("ReturnCount")
    override suspend fun finish(attachmentId: String, sizeBytes: Long, sha256: String): Boolean = withContext(io) {
        val row = db.attachmentDao().getById(attachmentId) ?: return@withContext false
        val target = fileOf(row) ?: return@withContext false
        val part = File("${target.path}.part")
        if (sizeBytes == 0L && !part.isFile) {
            // an empty file has no chunks, so nothing was ever written
            part.parentFile?.mkdirs()
            part.createNewFile()
        }
        if (!part.isFile || part.length() != sizeBytes || sha256Of(part) != sha256) return@withContext false
        target.delete()
        if (!part.renameTo(target)) return@withContext false
        db.attachmentDao().setBlobState(attachmentId, "present")
        if (row.mimeType.startsWith("image/", ignoreCase = true)) thumbnails?.make(row.taskId, row.id, target)
        true
    }

    override suspend fun markMissing(attachmentId: String) {
        withContext(io) {
            val row = db.attachmentDao().getById(attachmentId)
            if (row != null && row.blobState != "present") db.attachmentDao().setBlobState(attachmentId, "missing")
        }
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(HASH_BLOCK)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val HASH_BLOCK = 64 * 1024
    }
}

/** The phone's side of the file transfer for one session; null where files are not transferred (most tests). */
fun interface BlobPortProvider {
    fun get(): BlobPort?

    companion object {
        val None = BlobPortProvider { null }
    }
}

@Singleton
class AppBlobPortProvider @Inject constructor(private val port: AttachmentBlobPort) : BlobPortProvider {
    override fun get(): BlobPort = port
}
