package com.ultrafast.filesshare.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale

/** Pure helpers for file metadata, streaming copies (never whole-file in RAM) and formatting. */
object FileUtils {
    private const val BUFFER_SIZE = 64 * 1024

    // ---------- formatting ----------

    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "Unknown size"
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes / 1024.0
        var unit = 0
        while (value >= 1024.0 && unit < units.lastIndex) {
            value /= 1024.0
            unit++
        }
        return String.format(Locale.US, "%.1f %s", value, units[unit])
    }

    fun formatSpeed(bytesPerSecond: Double): String {
        if (!bytesPerSecond.isFinite() || bytesPerSecond <= 0) return "0 MB/s"
        val mb = bytesPerSecond / (1024.0 * 1024.0)
        return when {
            mb >= 1024.0 -> String.format(Locale.US, "%.2f GB/s", mb / 1024.0)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB/s", mb)
            else -> String.format(Locale.US, "%.0f KB/s", bytesPerSecond / 1024.0)
        }
    }

    fun formatEta(totalSeconds: Long?): String {
        if (totalSeconds == null || totalSeconds < 0) return "--:--"
        return formatDurationSeconds(totalSeconds)
    }

    fun formatDurationMs(ms: Long): String = formatDurationSeconds(ms / 1000)

    private fun formatDurationSeconds(totalSeconds: Long): String = when {
        totalSeconds < 60 -> "${totalSeconds}s"
        totalSeconds < 3600 -> "${totalSeconds / 60}m ${totalSeconds % 60}s"
        else -> "${totalSeconds / 3600}h ${(totalSeconds % 3600) / 60}m"
    }

    fun formatTimeAgo(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diff = (nowMs - timestampMs).coerceAtLeast(0)
        val minutes = diff / 60_000
        return when {
            minutes < 1 -> "just now"
            minutes < 60 -> "${minutes}m ago"
            minutes < 60 * 24 -> "${minutes / 60}h ago"
            else -> "${minutes / (60 * 24)}d ago"
        }
    }

    // ---------- names & metadata ----------

    /** Strips any path separators/control characters; result is safe to use as a file name. */
    fun sanitizeFileName(rawName: String): String {
        val base = rawName.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = base
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .trim()
            .trim('.', ' ')
        if (cleaned.isEmpty()) return "unnamed_file"
        if (cleaned.length <= 180) return cleaned
        val dot = cleaned.lastIndexOf('.')
        val ext = if (dot > 0 && cleaned.length - dot <= 12) cleaned.substring(dot) else ""
        return cleaned.take(180 - ext.length) + ext
    }

    fun queryDisplayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return sanitizeFileName(name)
                    }
                }
            }
        } catch (e: Exception) {
            // fall through to lastPathSegment
        }
        val fallback = uri.lastPathSegment?.let { Uri.decode(it).substringAfterLast(':') } ?: "file"
        return sanitizeFileName(fallback)
    }

    /** @return size in bytes, or -1 when the provider does not report it. */
    fun querySize(context: Context, uri: Uri): Long {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        val size = cursor.getLong(idx)
                        if (size >= 0) return size
                    }
                }
            }
        } catch (e: Exception) {
            // fall through
        }
        try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { pfd ->
                val size = pfd.length
                if (size > 0) return size
            }
        } catch (e: Exception) {
            // fall through
        }
        return -1L
    }

    fun mimeTypeFor(context: Context, uri: Uri, name: String): String {
        try {
            context.contentResolver.getType(uri)?.takeIf { it.isNotBlank() }?.let { return it }
        } catch (e: Exception) {
            // fall through to extension lookup
        }
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
    }

    fun extensionOf(name: String): String =
        name.substringAfterLast('.', "").lowercase(Locale.US).takeIf { it.isNotEmpty() && it.length <= 8 } ?: ""

    /** Returns a non-existing child file of [dir] for [name], adding " (1)", " (2)", ... if needed. */
    fun uniqueFileIn(dir: File, name: String): File {
        val safe = sanitizeFileName(name)
        val candidate = File(dir, safe)
        if (!candidate.exists()) return candidate
        val ext = extensionOf(safe)
        val base = if (ext.isEmpty()) safe else safe.dropLast(ext.length + 1)
        var n = 1
        while (true) {
            val f = File(dir, if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext")
            if (!f.exists()) return f
            n++
        }
    }

    // ---------- streaming copies & hashing ----------

    data class CopyResult(val bytesCopied: Long, val sha256Hex: String)

    /** Copies [input] to [output] in chunks, optionally feeding [digest]. Never loads the file into RAM. */
    fun copyStream(input: InputStream, output: OutputStream, digest: MessageDigest? = null): Long {
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > 0) {
                output.write(buffer, 0, read)
                digest?.update(buffer, 0, read)
                total += read
            }
        }
        output.flush()
        return total
    }

    /** Streams a SAF/MediaStore [uri] into a temp [dest] file while computing its SHA-256. */
    fun copyUriToFile(context: Context, uri: Uri, dest: File): CopyResult {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Could not open the selected file.")
        dest.parentFile?.mkdirs()
        val copied = input.use { ins ->
            dest.outputStream().use { outs -> copyStream(ins, outs, digest) }
        }
        return CopyResult(copied, digest.digest().toHex())
    }

    fun sha256Hex(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).toHex()

    // ---------- opening / sharing received files ----------

    fun openFile(context: Context, uri: Uri, mimeType: String): Boolean {
        val type = mimeType.ifBlank { "application/octet-stream" }
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: Exception) {
            false
        }
    }

    fun shareFile(context: Context, uri: Uri, mimeType: String) {
        val type = mimeType.ifBlank { "application/octet-stream" }
        val send = Intent(Intent.ACTION_SEND).apply {
            this.type = type
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "Share file")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.startActivity(chooser)
        } catch (e: Exception) {
            // No handler on this device; nothing sensible to do.
        }
    }
}

/** Lowercase hex encoding, used for SHA-256 digests. */
fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
