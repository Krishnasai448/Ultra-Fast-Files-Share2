package com.ultrafast.filesshare.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * One finished (or failed/cancelled) file transfer, as shown in History.
 * [direction] is "SEND" or "RECEIVE"; [status] is "SUCCESS", "FAILED" or "CANCELLED".
 */
data class TransferRecord(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val sizeBytes: Long,
    val direction: String,
    val status: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val remoteDeviceName: String? = null,
    val localUri: String? = null,
    val mimeType: String = "application/octet-stream",
    val sha256Hex: String? = null,
    val durationMs: Long? = null
)

/**
 * On-device transfer history stored as JSON in the app's private files dir.
 * No account, no cloud, no analytics — deleting the app deletes the history.
 */
class TransferHistoryRepository(context: Context) {
    private val appContext: Context = context.applicationContext
    private val file = File(appContext.filesDir, "transfer_history.json")
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _records = MutableStateFlow<List<TransferRecord>>(emptyList())
    val records: StateFlow<List<TransferRecord>> = _records.asStateFlow()

    init {
        scope.launch {
            _records.value = loadFromDisk()
        }
    }

    suspend fun add(record: TransferRecord) {
        mutex.withLock {
            val updated = (listOf(record) + _records.value).take(MAX_RECORDS)
            _records.value = updated
            saveToDisk(updated)
        }
    }

    suspend fun clear() {
        mutex.withLock {
            _records.value = emptyList()
            withContext(Dispatchers.IO) {
                if (file.exists()) file.delete()
            }
        }
    }

    private fun loadFromDisk(): List<TransferRecord> {
        return try {
            if (!file.exists()) return emptyList()
            val array = JSONArray(file.readText())
            val result = mutableListOf<TransferRecord>()
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                result += TransferRecord(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    fileName = o.optString("fileName", "file"),
                    sizeBytes = o.optLong("sizeBytes", 0L),
                    direction = o.optString("direction", "SEND"),
                    status = o.optString("status", "FAILED"),
                    timestampMs = o.optLong("timestampMs", 0L),
                    remoteDeviceName = o.optString("remoteDeviceName", "").ifBlank { null },
                    localUri = o.optString("localUri", "").ifBlank { null },
                    mimeType = o.optString("mimeType", "application/octet-stream"),
                    sha256Hex = o.optString("sha256Hex", "").ifBlank { null },
                    durationMs = if (o.has("durationMs") && !o.isNull("durationMs")) o.optLong("durationMs") else null
                )
            }
            result.sortedByDescending { it.timestampMs }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private suspend fun saveToDisk(records: List<TransferRecord>) {
        withContext(Dispatchers.IO) {
            try {
                val array = JSONArray()
                records.forEach { r ->
                    val o = JSONObject()
                        .put("id", r.id)
                        .put("fileName", r.fileName)
                        .put("sizeBytes", r.sizeBytes)
                        .put("direction", r.direction)
                        .put("status", r.status)
                        .put("timestampMs", r.timestampMs)
                        .putOpt("remoteDeviceName", r.remoteDeviceName)
                        .putOpt("localUri", r.localUri)
                        .put("mimeType", r.mimeType)
                        .putOpt("sha256Hex", r.sha256Hex)
                    if (r.durationMs != null) o.put("durationMs", r.durationMs)
                    array.put(o)
                }
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(array.toString())
                if (!tmp.renameTo(file)) {
                    file.writeText(array.toString())
                    tmp.delete()
                }
            } catch (e: Exception) {
                // History is best-effort; a failed write must never break a transfer.
            }
        }
    }

    private companion object {
        const val MAX_RECORDS = 500
    }
}
