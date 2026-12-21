package com.ultrafast.filesshare.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.ultrafast.filesshare.connection.FileHeader
import com.ultrafast.filesshare.data.SettingsRepository
import com.ultrafast.filesshare.utils.FileUtils
import com.ultrafast.filesshare.utils.toHex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

data class SavedReceivedFile(
    val uri: Uri,
    val sizeBytes: Long,
    val sha256Hex: String,
    val mimeType: String
)

/**
 * Publishes a verified received file to its destination.
 *
 * Default destination is `Downloads/UltraFastFilesShare` via MediaStore
 * (works on Android 10+ with no storage permission). If the user picked a
 * custom folder in Settings (Storage Access Framework tree Uri), the file is
 * written there instead. In both cases the file is only published after its
 * size and SHA-256 have been verified against the sender's header; failed
 * copies are deleted so no corrupt/incomplete file is left behind.
 */
class FileStorageManager(
    context: Context,
    private val settingsRepository: SettingsRepository
) {
    private val appContext: Context = context.applicationContext

    companion object {
        const val DEFAULT_RELATIVE_PATH = "Download/UltraFastFilesShare"
        const val DEFAULT_FOLDER_LABEL = "Downloads/UltraFastFilesShare"
    }

    suspend fun saveReceivedFile(sourceFile: File, header: FileHeader): SavedReceivedFile =
        withContext(Dispatchers.IO) {
            val treeUriString = settingsRepository.settings.first().destinationTreeUri
            if (!treeUriString.isNullOrBlank()) {
                saveToDocumentTree(sourceFile, header, Uri.parse(treeUriString))
            } else {
                saveToMediaStore(sourceFile, header)
            }
        }

    fun folderLabel(treeUriString: String?): String =
        if (treeUriString.isNullOrBlank()) DEFAULT_FOLDER_LABEL else "Custom folder (chosen in Settings)"

    // ---------- MediaStore (default) ----------

    private fun saveToMediaStore(sourceFile: File, header: FileHeader): SavedReceivedFile {
        val resolver = appContext.contentResolver
        val safeName = FileUtils.sanitizeFileName(header.name)
        val displayName = uniqueMediaStoreDisplayName(safeName)
        val mime = header.mimeType.ifBlank { "application/octet-stream" }

        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, DEFAULT_RELATIVE_PATH)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Could not create the file in $DEFAULT_FOLDER_LABEL.")

        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var copied = 0L
            val out = resolver.openOutputStream(uri, "w")
                ?: throw IOException("Could not open the destination file.")
            out.use { output ->
                sourceFile.inputStream().use { input ->
                    copied = FileUtils.copyStream(input, output, digest)
                }
            }
            val sha = digest.digest().toHex()
            verify(copied, sha, header)

            val done = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
            return SavedReceivedFile(uri, copied, sha, mime)
        } catch (e: Exception) {
            try {
                resolver.delete(uri, null, null)
            } catch (ignored: Exception) {
                // best effort cleanup
            }
            throw e
        }
    }

    /** Appends " (1)", " (2)", ... until the name is free in the destination folder. */
    private fun uniqueMediaStoreDisplayName(name: String): String {
        val resolver = appContext.contentResolver
        val ext = FileUtils.extensionOf(name)
        val base = if (ext.isEmpty()) name else name.dropLast(ext.length + 1)
        var candidate = name
        var n = 1
        while (mediaStoreNameExists(candidate)) {
            candidate = if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext"
            n++
        }
        return candidate
    }

    private fun mediaStoreNameExists(displayName: String): Boolean {
        val resolver = appContext.contentResolver
        val projection = arrayOf(MediaStore.Downloads._ID)
        val selection = "${MediaStore.Downloads.DISPLAY_NAME}=? AND ${MediaStore.Downloads.RELATIVE_PATH}=?"
        val args = arrayOf(displayName, DEFAULT_RELATIVE_PATH)
        return try {
            resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, selection, args, null)?.use { it.count > 0 }
                ?: false
        } catch (e: Exception) {
            false
        }
    }

    // ---------- SAF tree (user-chosen folder) ----------

    private fun saveToDocumentTree(
        sourceFile: File,
        header: FileHeader,
        treeUri: Uri
    ): SavedReceivedFile {
        val tree = DocumentFile.fromTreeUri(appContext, treeUri)
            ?: throw IOException("The selected folder is no longer available. Pick it again in Settings.")
        if (!tree.canWrite()) {
            throw IOException("The selected folder is not writable anymore. Pick it again in Settings or use the default folder.")
        }
        val safeName = FileUtils.sanitizeFileName(header.name)
        val mime = header.mimeType.ifBlank { "application/octet-stream" }
        // DocumentFile.createFile uniquifies the name ("name (1).ext") when needed.
        val doc = tree.createFile(mime, safeName)
            ?: throw IOException("Could not create the file in the selected folder.")

        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var copied = 0L
            val out = appContext.contentResolver.openOutputStream(doc.uri, "w")
                ?: throw IOException("Could not open the destination file.")
            out.use { output ->
                sourceFile.inputStream().use { input ->
                    copied = FileUtils.copyStream(input, output, digest)
                }
            }
            val sha = digest.digest().toHex()
            verify(copied, sha, header)
            return SavedReceivedFile(doc.uri, copied, sha, mime)
        } catch (e: Exception) {
            try {
                doc.delete()
            } catch (ignored: Exception) {
                // best effort cleanup
            }
            throw e
        }
    }

    // ---------- integrity ----------

    private fun verify(copiedBytes: Long, sha256Hex: String, header: FileHeader) {
        if (header.sizeBytes > 0 && copiedBytes != header.sizeBytes) {
            throw IOException(
                "Received file is incomplete: $copiedBytes of ${header.sizeBytes} bytes arrived."
            )
        }
        if (header.sha256.isNotBlank() && !header.sha256.equals(sha256Hex, ignoreCase = true)) {
            throw IOException("Integrity check failed: the received file differs from what the sender sent (SHA-256 mismatch).")
        }
    }
}
