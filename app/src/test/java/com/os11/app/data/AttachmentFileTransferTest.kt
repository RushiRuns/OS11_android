@file:Suppress("ktlint:standard:max-line-length", "MaxLineLength")

package com.os11.app.data

import com.os11.app.data.db.entities.AttachmentEntity
import com.os11.app.data.db.entities.TaskEntity
import com.os11.app.data.sync.AttachmentFiles
import com.os11.app.service.attachment.AttachmentItem
import com.os11.domain.id.DeterministicIds
import com.os11.domain.logic.sync.BlobChunk
import com.os11.domain.logic.sync.BlobCodec
import com.os11.domain.logic.sync.BlobEngine
import com.os11.domain.logic.sync.SyncCodec
import com.os11.domain.logic.sync.SyncFrame
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.random.Random

/**
 * Attachment files between two devices, on two real databases and two real folders (SYNC.md section 7, "Attachment blobs"):
 * the row arrives by sync first and its file after, the file is checked, the path never comes from what the other device
 * sent, and a deleted attachment takes its file with it.
 */
@RunWith(RobolectricTestRunner::class)
class AttachmentFileTransferTest {
    private val ws = DeterministicIds.defaultWorkspaceId()
    private val now = "2025-10-09T10:00:00.000Z"

    private class RecordingFiles : AttachmentFiles {
        val deletedFiles = mutableListOf<Triple<String, String, String>>()
        val deletedTasks = mutableListOf<String>()

        override suspend fun deleteFile(taskId: String, id: String, filename: String) {
            deletedFiles += Triple(taskId, id, filename)
        }

        override suspend fun deleteTaskFiles(taskId: String) {
            deletedTasks += taskId
        }
    }

    private val files = RecordingFiles()
    private lateinit var computer: RoomDevice
    private lateinit var phone: RoomDevice

    @Before
    fun setUp() {
        computer = RoomDevice("bbbb0002")
        phone = RoomDevice("aaaa0001", files = files)
        computer.pairWith(phone)
        phone.pairWith(computer)
    }

    @After
    fun tearDown() {
        computer.close()
        phone.close()
    }

    private fun task(id: String) =
        TaskEntity(id = id, title = "With a file", workspaceId = ws, sortOrder = 1.0, createdAt = now, updatedAt = now)

    private fun attachment(id: String, taskId: String, filename: String, size: Int, isLink: Boolean = false) =
        AttachmentEntity(
            id = id,
            taskId = taskId,
            filename = filename,
            originalName = "Report.pdf",
            mimeType = "application/pdf",
            sizeBytes = size.toLong(),
            isLink = isLink,
            linkUrl = if (isLink) "https://example.com/docs" else null,
            blobState = "present",
            createdAt = now,
        )

    /** A task and an attachment with its file on [owner]; the row reaches [other] by sync, the file does not. */
    private fun attach(
        owner: RoomDevice,
        other: RoomDevice,
        id: String,
        content: ByteArray,
        filename: String = "$id.pdf",
        taskId: String = "task-1",
    ): File {
        runBlocking {
            owner.writer.writeTask(task(taskId))
            owner.writer.writeAttachment(attachment(id, taskId, filename, content.size))
        }
        val file =
            File(
                owner.attachmentsRoot,
                "$taskId/$id${if (filename.contains('.')) "." + filename.substringAfterLast('.') else ""}",
            )
        file.parentFile?.mkdirs()
        file.writeBytes(content)
        sync(other, owner)
        return file
    }

    private fun row(d: RoomDevice, id: String) = runBlocking { d.db.attachmentDao().getById(id) }

    private fun wire(frame: SyncFrame): SyncFrame = if (frame is BlobChunk) {
        checkNotNull(
            BlobCodec.decode(BlobCodec.encode(frame)),
        )
    } else {
        SyncCodec.decode(SyncCodec.encode(frame))
    }

    /** Both devices run their file engines against each other until nothing is left to ask. */
    private fun transfer(a: RoomDevice, b: RoomDevice) = runBlocking {
        val engineA = BlobEngine(a.blobs, ready = { true })
        val engineB = BlobEngine(b.blobs, ready = { true })
        val toA = ArrayDeque<SyncFrame>(engineB.poll())
        val toB = ArrayDeque<SyncFrame>(engineA.poll())
        var steps = 0
        while ((toA.isNotEmpty() || toB.isNotEmpty()) && steps++ < 20_000) {
            toB.removeFirstOrNull()?.let { toA += engineB.receive(wire(it)).map(::wire) }
            toA.removeFirstOrNull()?.let { toB += engineA.receive(wire(it)).map(::wire) }
        }
        assertTrue("both sides finished", engineA.isIdle() && engineB.isIdle())
    }

    private fun pathOf(d: RoomDevice, taskId: String, name: String) = File(d.attachmentsRoot, "$taskId/$name")

    @Test
    fun `the row arrives first as pending, then the file arrives, is checked, and the row says present`() {
        val content = Random(3).nextBytes(2_300_000)
        attach(computer, phone, "att-1", content)
        assertEquals("pending", row(phone, "att-1")?.blobState)
        assertFalse(pathOf(phone, "task-1", "att-1.pdf").exists())

        transfer(phone, computer)

        assertArrayEquals(content, pathOf(phone, "task-1", "att-1.pdf").readBytes())
        assertEquals("present", row(phone, "att-1")?.blobState)
        assertFalse(pathOf(phone, "task-1", "att-1.pdf.part").exists())
        assertNull(runBlocking { phone.blobs.wanted(emptySet()) })
    }

    @Test
    fun `a file made on the phone reaches the computer`() {
        val content = Random(4).nextBytes(150_000)
        attach(phone, computer, "att-2", content)

        transfer(phone, computer)

        assertArrayEquals(content, pathOf(computer, "task-1", "att-2.pdf").readBytes())
        assertEquals("present", row(computer, "att-2")?.blobState)
        // the row on the phone was never touched by the transfer: it is not a change to send back
        assertTrue(
            runBlocking { phone.db.syncQueueDao().getAfter(0, 1_000) }.none {
                it.entity == "attachments" &&
                    it.entityId == "att-2" &&
                    it.payload.contains("blob")
            },
        )
    }

    @Test
    fun `the name the computer sent decides nothing but the extension`() {
        val content = Random(5).nextBytes(2_000)
        attach(computer, phone, "att-3", content, filename = "../../evil.EXE")

        transfer(phone, computer)

        assertArrayEquals(content, pathOf(phone, "task-1", "att-3.EXE").readBytes())
        assertFalse(File(phone.attachmentsRoot.parentFile, "evil.EXE").exists())
        assertFalse(File(phone.attachmentsRoot, "evil.EXE").exists())
    }

    @Test
    fun `a row whose ids are not safe to make a path from is never asked for`() {
        runBlocking {
            phone.writer.writeTask(task("task-1"))
            phone.db.attachmentDao().upsert(attachment("a.b", "task-1", "x.txt", 10).copy(blobState = "pending"))
            phone.db.attachmentDao().upsert(attachment("att-ok", "task-1", "x.txt", 10).copy(blobState = "pending"))
        }
        assertEquals("att-ok", runBlocking { phone.blobs.wanted(emptySet()) }?.id)
        assertNull(runBlocking { phone.blobs.wanted(setOf("att-ok")) })
    }

    @Test
    fun `a link has no file and arrives as present`() {
        runBlocking {
            computer.writer.writeTask(task("task-1"))
            computer.writer.writeAttachment(
                attachment("att-link", "task-1", "https://example.com/docs", 0, isLink = true),
            )
        }
        sync(phone, computer)

        assertEquals("present", row(phone, "att-link")?.blobState)
        assertNull(runBlocking { phone.blobs.wanted(emptySet()) })
    }

    @Test
    fun `when the computer has no file the row says missing and nothing is asked again in this session`() {
        attach(computer, phone, "att-4", Random(6).nextBytes(1_000)).delete()

        transfer(phone, computer)

        assertEquals("missing", row(phone, "att-4")?.blobState)
        assertFalse(pathOf(phone, "task-1", "att-4.pdf").exists())
        val item = item("att-4")
        assertEquals("Not available on the other device", item.stateLabel)
    }

    @Test
    fun `a file over the limit stays a row, is not asked for, and the strip says why`() {
        val small = RoomDevice("cccc0003", maxAttachmentMb = 1)
        small.pairWith(computer)
        computer.pairWith(small)
        val content = Random(7).nextBytes(1_200_000)
        attach(computer, small, "att-5", content)

        assertNull(runBlocking { small.blobs.wanted(emptySet()) })
        transfer(small, computer)
        assertFalse(pathOf(small, "task-1", "att-5.pdf").exists())
        small.close()

        val big =
            AttachmentItem("a", "t", "a.pdf", "A.pdf", "application/pdf", 30L * 1024 * 1024, false, null, "pending", now)
        assertEquals("Too large to sync (limit 25 MB)", big.stateLabel)
    }

    @Test
    fun `an attachment deleted on the computer takes its file with it on the phone, and so does a deleted task`() {
        attach(computer, phone, "att-6", Random(8).nextBytes(3_000), taskId = "task-a")
        runBlocking {
            computer.writer.writeTask(task("task-b"))
            computer.writer.writeAttachment(attachment("att-7", "task-b", "att-7.pdf", 10))
        }
        sync(phone, computer)

        runBlocking { computer.writer.deleteAttachment("att-6") }
        sync(phone, computer)
        assertEquals(listOf(Triple("task-a", "att-6", "att-6.pdf")), files.deletedFiles)

        runBlocking { computer.writer.deleteTask("task-b") }
        sync(phone, computer)
        assertTrue(files.deletedTasks.contains("task-b"))
    }

    @Test
    fun `the label on a card says what is wrong, and nothing when the file is here`() {
        val base = AttachmentItem("a", "t", "a.pdf", "A.pdf", "application/pdf", 1000, false, null, "present", now)
        assertNull(base.stateLabel)
        assertEquals("Not downloaded yet", base.copy(blobState = "pending").stateLabel)
        assertEquals("Not available on the other device", base.copy(blobState = "missing").stateLabel)
        assertNull(base.copy(isLink = true, blobState = "pending").stateLabel)
    }

    private fun item(id: String): AttachmentItem {
        val e = checkNotNull(row(phone, id))
        return AttachmentItem(e.id, e.taskId, e.filename, e.originalName, e.mimeType, e.sizeBytes, e.isLink, e.linkUrl, e.blobState, e.createdAt)
    }

    @Test
    fun `the path of a file is made from the two ids and a plain extension only`() {
        assertNotNull(com.os11.domain.logic.sync.BlobProtocol.relativePath("task-1", "att-1", "report.PDF"))
        assertEquals(
            "task-1/att-1.PDF",
            com.os11.domain.logic.sync.BlobProtocol.relativePath("task-1", "att-1", "report.PDF"),
        )
        assertNull(com.os11.domain.logic.sync.BlobProtocol.relativePath("../x", "att-1", "a.pdf"))
        assertNull(com.os11.domain.logic.sync.BlobProtocol.relativePath("task-1", "a/b", "a.pdf"))
    }
}
