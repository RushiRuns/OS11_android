package com.os11.app.service.attachment

/**
 * Service-level DTO representing an attachment.
 * Isolates Room AttachmentEntity from UI composables per clean architecture rules.
 */
data class AttachmentItem(
    val id: String,
    val taskId: String,
    val filename: String,
    val originalName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val isLink: Boolean,
    val linkUrl: String?,
    val blobState: String, // "present" | "missing" | "pending"
    val createdAt: String,
    val filePath: String? = null,
    val thumbnailPath: String? = null,
    val formattedSize: String = "",
) {
    /**
     * What the card says next to the size when the file is not on this phone: it came by sync before its file
     * (SYNC.md section 7), or it is too large to be sent, or the other device does not have it. Null when the file is
     * here.
     */
    val stateLabel: String?
        get() = when {
            isLink || blobState == "present" -> null
            sizeBytes > SYNC_MAX_BYTES -> "Too large to sync (limit 25 MB)"
            blobState == "pending" -> "Not downloaded yet"
            else -> "Not available on the other device"
        }

    val isImage: Boolean
        get() = !isLink && mimeType.startsWith("image/", ignoreCase = true)

    val isPdf: Boolean
        get() = !isLink &&
            (
                mimeType.equals("application/pdf", ignoreCase = true) ||
                    originalName.endsWith(".pdf", ignoreCase = true)
                )

    val isAudio: Boolean
        get() = !isLink && mimeType.startsWith("audio/", ignoreCase = true)

    val isVideo: Boolean
        get() = !isLink && mimeType.startsWith("video/", ignoreCase = true)
}

private const val SYNC_MAX_BYTES = 25L * 1024 * 1024
