package com.ultrafast.filesshare.transfer

import android.net.Uri

enum class TransferDirection { SEND, RECEIVE }

enum class FileStatus {
    QUEUED,
    PREPARING,
    TRANSFERRING,
    VERIFYING,
    COMPLETED,
    FAILED,
    CANCELLED;

    val isTerminal: Boolean
        get() = this == COMPLETED || this == FAILED || this == CANCELLED
}

/** A file the user picked via the system document picker (SAF Uri, not yet copied). */
data class SelectedFile(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long, // may be -1 when the provider does not report a size
    val mimeType: String
)

/** UI model for one file in an active/finished transfer session. */
data class FileTransferItem(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val transferredBytes: Long = 0,
    val speedBytesPerSec: Double = 0.0,
    val status: FileStatus = FileStatus.QUEUED,
    val errorMessage: String? = null,
    val localUri: String? = null,
    val sha256Hex: String? = null,
    val startedAtMs: Long? = null
) {
    val progress: Float
        get() = when {
            sizeBytes <= 0L -> if (status == FileStatus.COMPLETED) 1f else 0f
            else -> (transferredBytes.toFloat() / sizeBytes.toFloat()).coerceIn(0f, 1f)
        }
}

/** Whole-session UI state: per-file items plus aggregate progress/speed/ETA. */
data class TransferUiState(
    val items: List<FileTransferItem> = emptyList(),
    val isTransferring: Boolean = false,
    val direction: TransferDirection? = null,
    val remoteDeviceName: String? = null,
    val sessionStartedAtMs: Long? = null
) {
    val totalBytes: Long get() = items.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    val transferredBytes: Long get() = items.sumOf { it.transferredBytes.coerceAtLeast(0L) }

    val overallProgress: Float
        get() = if (totalBytes <= 0L) 0f
        else (transferredBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)

    val overallSpeedBytesPerSec: Double
        get() = items.filter { it.status == FileStatus.TRANSFERRING }
            .sumOf { it.speedBytesPerSec }

    val etaSeconds: Long?
        get() {
            val speed = overallSpeedBytesPerSec
            val remaining = totalBytes - transferredBytes
            return if (speed > 0 && remaining > 0) (remaining / speed).toLong() else null
        }

    val completedCount: Int get() = items.count { it.status == FileStatus.COMPLETED }
    val failedCount: Int get() = items.count { it.status == FileStatus.FAILED }
    val cancelledCount: Int get() = items.count { it.status == FileStatus.CANCELLED }

    val isFinished: Boolean
        get() = items.isNotEmpty() && !isTransferring && items.all { it.status.isTerminal }
}

/** Session-level events emitted by the transfer engine for toasts/banners. */
sealed interface TransferEvent {
    data class Finished(
        val completed: Int,
        val failed: Int,
        val cancelled: Int,
        val wasCancelled: Boolean
    ) : TransferEvent

    data class Message(val text: String) : TransferEvent
}
