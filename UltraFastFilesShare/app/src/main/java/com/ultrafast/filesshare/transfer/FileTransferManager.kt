package com.ultrafast.filesshare.transfer

import android.content.Context
import android.util.Log
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.ultrafast.filesshare.connection.ConnectionState
import com.ultrafast.filesshare.connection.FileHeader
import com.ultrafast.filesshare.connection.NearbyConnectionManager
import com.ultrafast.filesshare.connection.PayloadBytes
import com.ultrafast.filesshare.connection.ReceivedFile
import com.ultrafast.filesshare.connection.TransferProtocol
import com.ultrafast.filesshare.data.TransferHistoryRepository
import com.ultrafast.filesshare.data.TransferRecord
import com.ultrafast.filesshare.storage.FileStorageManager
import com.ultrafast.filesshare.utils.FileUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Drives file transfers over an established Nearby connection.
 *
 * Sending: each picked file is streamed (SAF Uri -> temp cache file) while its
 * SHA-256 is computed, then sent as a Nearby *file payload* preceded by a
 * small header payload (name/size/MIME/SHA-256). Files are sent one at a time
 * so per-file progress is exact and a failure never poisons the rest of the
 * queue. Nothing is ever loaded fully into RAM.
 *
 * Receiving: header payloads announce each file; Nearby writes the bytes to a
 * temp file. Only after the payload reports SUCCESS is the file copied to its
 * final destination and verified (size + SHA-256). Failed verifications are
 * deleted and reported — a file is never shown as received unless it verified.
 *
 * Pause/resume: Nearby file payloads do not support it. Cancelling restarts
 * that file from byte 0 on retry; the UI says so honestly.
 */
class FileTransferManager(
    context: Context,
    private val connectionManager: NearbyConnectionManager,
    private val storageManager: FileStorageManager,
    private val historyRepository: TransferHistoryRepository
) {
    private val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(TransferUiState())
    val state: StateFlow<TransferUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<TransferEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<TransferEvent> = _events.asSharedFlow()

    // ----- sending -----
    private var sendJob: Job? = null
    @Volatile private var sendCancelRequested = false
    @Volatile private var currentSendPayloadId: Long? = null
    private val sendOutcomes = ConcurrentHashMap<Long, CompletableDeferred<SendOutcome>>()
    private val sendItemsByPayload = ConcurrentHashMap<Long, String>()
    private val sendSpeedByPayload = ConcurrentHashMap<Long, SpeedTracker>()
    private enum class SendOutcome { SUCCESS, FAILED, CANCELLED }

    // ----- receiving -----
    private data class PendingReceive(val itemId: String, val header: FileHeader, val announcedAtMs: Long)

    private val receiveLock = Any()
    private val pendingHeaders = ArrayDeque<PendingReceive>()
    private val receiveItemsByPayload = ConcurrentHashMap<Long, String>()
    private val receiveFinalStatus = ConcurrentHashMap<Long, Int>()
    private val receiveSpeedByPayload = ConcurrentHashMap<Long, SpeedTracker>()
    private val verifyJobs = ConcurrentHashMap<Long, Job>()
    @Volatile private var receiveFinishedEmitted = false

    private class SpeedTracker {
        @Volatile private var lastBytes: Long = -1L
        @Volatile private var lastTimeMs: Long = 0L
        @Volatile private var speed: Double = 0.0

        @Synchronized
        fun update(transferredBytes: Long, nowMs: Long = System.currentTimeMillis()): Double {
            if (lastBytes < 0L) {
                lastBytes = transferredBytes
                lastTimeMs = nowMs
                return speed
            }
            val deltaBytes = transferredBytes - lastBytes
            val deltaMs = nowMs - lastTimeMs
            if (deltaBytes < 0) {
                lastBytes = transferredBytes
                lastTimeMs = nowMs
                speed = 0.0
            } else if (deltaMs >= 50 && deltaBytes > 0) {
                val instant = deltaBytes * 1000.0 / deltaMs
                speed = if (speed == 0.0) instant else speed * 0.7 + instant * 0.3
                lastBytes = transferredBytes
                lastTimeMs = nowMs
            }
            return speed
        }
    }

    init {
        scope.launch {
            connectionManager.payloadUpdates.collect { (_, update) -> handlePayloadUpdate(update) }
        }
        scope.launch {
            connectionManager.bytesPayloads.collect { handleBytesPayload(it) }
        }
        scope.launch {
            connectionManager.filePayloads.collect { handleReceivedFile(it) }
        }
        scope.launch {
            connectionManager.disconnected.collect { handleDisconnected() }
        }
        scope.launch {
            connectionManager.state.collect { s ->
                if (s is ConnectionState.Connected) {
                    _state.update { st ->
                        st.copy(remoteDeviceName = s.remoteName.ifBlank { st.remoteDeviceName })
                    }
                }
            }
        }
    }

    // ---------- session control ----------

    fun beginReceiveSession(remoteDeviceName: String) {
        sendJob?.cancel()
        sendJob = null
        verifyJobs.values.forEach { it.cancel() }
        verifyJobs.clear()
        synchronized(receiveLock) {
            pendingHeaders.clear()
            receiveFinishedEmitted = false
        }
        receiveItemsByPayload.clear()
        receiveFinalStatus.clear()
        _state.value = TransferUiState(
            direction = TransferDirection.RECEIVE,
            remoteDeviceName = remoteDeviceName.ifBlank { null },
            sessionStartedAtMs = System.currentTimeMillis()
        )
    }

    /** Clears all session UI state (called when the user taps Done). Does not touch the connection. */
    fun resetSession() {
        sendJob?.cancel()
        sendJob = null
        verifyJobs.values.forEach { it.cancel() }
        verifyJobs.clear()
        synchronized(receiveLock) {
            pendingHeaders.clear()
            receiveFinishedEmitted = false
        }
        receiveItemsByPayload.clear()
        receiveFinalStatus.clear()
        sendItemsByPayload.clear()
        sendOutcomes.clear()
        currentSendPayloadId = null
        _state.value = TransferUiState()
    }

    fun isSendActive(): Boolean = sendJob?.isActive == true

    // ---------- sending ----------

    fun startSend(endpointId: String, files: List<SelectedFile>, senderDeviceName: String, remoteDeviceName: String) {
        if (sendJob?.isActive == true || files.isEmpty()) return
        sendCancelRequested = false
        sendJob = scope.launch {
            runSend(endpointId, files, senderDeviceName, remoteDeviceName)
        }
    }

    fun cancelSend() {
        sendCancelRequested = true
        currentSendPayloadId?.let { connectionManager.cancelPayloadSafe(it) }
        sendJob?.cancel(CancellationException("Transfer cancelled by user"))
    }

    private suspend fun runSend(
        endpointId: String,
        files: List<SelectedFile>,
        senderDeviceName: String,
        remoteDeviceName: String
    ) {
        val startedAt = System.currentTimeMillis()
        var completed = 0
        var failed = 0
        var cancelled = 0
        var aborted = false

        _state.value = TransferUiState(
            items = files.map {
                FileTransferItem(
                    id = it.uri.toString(),
                    name = it.name,
                    sizeBytes = it.sizeBytes,
                    mimeType = it.mimeType
                )
            },
            isTransferring = true,
            direction = TransferDirection.SEND,
            remoteDeviceName = remoteDeviceName.ifBlank { null },
            sessionStartedAtMs = startedAt
        )

        connectionManager.sendBytesPayload(endpointId, TransferProtocol.helloPayload(senderDeviceName))
        val sendDir = File(appContext.cacheDir, "send_tmp").apply { mkdirs() }

        for (file in files) {
            val itemId = file.uri.toString()
            if (aborted || sendCancelRequested) {
                updateItem(itemId) { it.copy(status = FileStatus.CANCELLED, speedBytesPerSec = 0.0) }
                cancelled++
                continue
            }
            val fileStartedAt = System.currentTimeMillis()
            updateItem(itemId) { it.copy(status = FileStatus.PREPARING, startedAtMs = fileStartedAt) }

            var tempFile: File? = null
            var payloadId: Long? = null
            var authoritativeSize = file.sizeBytes
            var sha256 = ""
            try {
                val tmp = FileUtils.uniqueFileIn(sendDir, file.name)
                tempFile = tmp
                val copy = withContext(Dispatchers.IO) {
                    FileUtils.copyUriToFile(appContext, file.uri, tmp)
                }
                // The copied byte count is authoritative (SAF providers occasionally
                // report stale sizes); the receiver verifies against this header.
                authoritativeSize = copy.bytesCopied
                sha256 = copy.sha256Hex
                updateItem(itemId) {
                    it.copy(
                        sizeBytes = authoritativeSize,
                        sha256Hex = sha256,
                        status = FileStatus.TRANSFERRING,
                        transferredBytes = 0
                    )
                }

                val header = FileHeader(file.name, authoritativeSize, file.mimeType, sha256)
                connectionManager.sendBytesPayload(endpointId, TransferProtocol.fileHeaderPayload(header))
                if (sendCancelRequested) throw CancellationException("cancelled")

                val payload = Payload.fromFile(tmp)
                payloadId = payload.id
                currentSendPayloadId = payload.id
                val outcome = CompletableDeferred<SendOutcome>()
                sendOutcomes[payload.id] = outcome
                sendItemsByPayload[payload.id] = itemId
                sendSpeedByPayload[payload.id] = SpeedTracker()

                connectionManager.sendFilePayload(endpointId, payload)
                when (outcome.await()) {
                    SendOutcome.SUCCESS -> {
                        updateItem(itemId) {
                            it.copy(
                                status = FileStatus.COMPLETED,
                                transferredBytes = authoritativeSize,
                                speedBytesPerSec = 0.0
                            )
                        }
                        completed++
                        historyRepository.add(
                            TransferRecord(
                                fileName = file.name,
                                sizeBytes = authoritativeSize,
                                direction = TransferDirection.SEND.name,
                                status = "SUCCESS",
                                timestampMs = System.currentTimeMillis(),
                                remoteDeviceName = remoteDeviceName.ifBlank { null },
                                localUri = file.uri.toString(),
                                mimeType = file.mimeType,
                                sha256Hex = sha256,
                                durationMs = System.currentTimeMillis() - fileStartedAt
                            )
                        )
                    }
                    SendOutcome.FAILED -> {
                        updateItem(itemId) {
                            it.copy(
                                status = FileStatus.FAILED,
                                speedBytesPerSec = 0.0,
                                errorMessage = "Transfer failed. The connection may have dropped."
                            )
                        }
                        failed++
                        historyRepository.add(
                            TransferRecord(
                                fileName = file.name,
                                sizeBytes = authoritativeSize,
                                direction = TransferDirection.SEND.name,
                                status = "FAILED",
                                timestampMs = System.currentTimeMillis(),
                                remoteDeviceName = remoteDeviceName.ifBlank { null },
                                localUri = file.uri.toString(),
                                mimeType = file.mimeType,
                                sha256Hex = sha256,
                                durationMs = System.currentTimeMillis() - fileStartedAt
                            )
                        )
                    }
                    SendOutcome.CANCELLED -> {
                        updateItem(itemId) { it.copy(status = FileStatus.CANCELLED, speedBytesPerSec = 0.0) }
                        cancelled++
                        aborted = true
                    }
                }
            } catch (e: CancellationException) {
                payloadId?.let { connectionManager.cancelPayloadSafe(it) }
                updateItem(itemId) { it.copy(status = FileStatus.CANCELLED, speedBytesPerSec = 0.0) }
                cancelled++
                aborted = true
                sendCancelRequested = true
                withContext(NonCancellable) {
                    historyRepository.add(
                        TransferRecord(
                            fileName = file.name,
                            sizeBytes = authoritativeSize.coerceAtLeast(0),
                            direction = TransferDirection.SEND.name,
                            status = "CANCELLED",
                            timestampMs = System.currentTimeMillis(),
                            remoteDeviceName = remoteDeviceName.ifBlank { null },
                            localUri = file.uri.toString(),
                            mimeType = file.mimeType,
                            sha256Hex = sha256.ifBlank { null },
                            durationMs = System.currentTimeMillis() - fileStartedAt
                        )
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Sending ${file.name} failed", e)
                updateItem(itemId) {
                    it.copy(
                        status = FileStatus.FAILED,
                        speedBytesPerSec = 0.0,
                        errorMessage = e.message ?: "Transfer failed."
                    )
                }
                failed++
                historyRepository.add(
                    TransferRecord(
                        fileName = file.name,
                        sizeBytes = authoritativeSize.coerceAtLeast(0),
                        direction = TransferDirection.SEND.name,
                        status = "FAILED",
                        timestampMs = System.currentTimeMillis(),
                        remoteDeviceName = remoteDeviceName.ifBlank { null },
                        localUri = file.uri.toString(),
                        mimeType = file.mimeType,
                        sha256Hex = sha256.ifBlank { null },
                        durationMs = System.currentTimeMillis() - fileStartedAt
                    )
                )
            } finally {
                payloadId?.let { id ->
                    sendOutcomes.remove(id)
                    sendItemsByPayload.remove(id)
                    sendSpeedByPayload.remove(id)
                    if (currentSendPayloadId == id) currentSendPayloadId = null
                }
                try { tempFile?.delete() } catch (ignored: Exception) { }
            }
        }

        try {
            connectionManager.sendBytesPayload(endpointId, TransferProtocol.donePayload())
        } catch (ignored: Exception) {
            // Receiver also finalizes from payload outcomes/disconnect.
        }
        _state.update { it.copy(isTransferring = false) }
        _events.tryEmit(
            TransferEvent.Finished(
                completed = completed,
                failed = failed,
                cancelled = cancelled,
                wasCancelled = sendCancelRequested || cancelled > 0
            )
        )
    }

    // ---------- receiving ----------

    fun cancelReceive() {
        receiveItemsByPayload.keys.toList().forEach { connectionManager.cancelPayloadSafe(it) }
        verifyJobs.values.forEach { it.cancel() }
        _state.update { st ->
            st.copy(
                isTransferring = false,
                items = st.items.map { item ->
                    if (item.status.isTerminal) item
                    else item.copy(status = FileStatus.CANCELLED, speedBytesPerSec = 0.0)
                }
            )
        }
    }

    private fun handleBytesPayload(payload: PayloadBytes) {
        val hello = TransferProtocol.parseHello(payload.bytes)
        if (hello != null) {
            _state.update { it.copy(remoteDeviceName = hello) }
            return
        }
        if (TransferProtocol.isDone(payload.bytes)) {
            finalizeReceiveSession()
            return
        }
        val header = TransferProtocol.parseFileHeader(payload.bytes) ?: return
        val itemId = "recv-" + UUID.randomUUID()
        val now = System.currentTimeMillis()
        synchronized(receiveLock) {
            pendingHeaders.addLast(PendingReceive(itemId, header, now))
            receiveFinishedEmitted = false
        }
        _state.update { st ->
            st.copy(
                direction = TransferDirection.RECEIVE,
                isTransferring = true,
                sessionStartedAtMs = st.sessionStartedAtMs ?: now,
                items = st.items + FileTransferItem(
                    id = itemId,
                    name = header.name,
                    sizeBytes = header.sizeBytes,
                    mimeType = header.mimeType,
                    status = FileStatus.TRANSFERRING,
                    startedAtMs = now
                )
            )
        }
    }

    private fun handleReceivedFile(received: ReceivedFile) {
        val pending = synchronized(receiveLock) {
            if (pendingHeaders.isEmpty()) null else pendingHeaders.removeFirst()
        }
        val itemId: String
        val header: FileHeader
        val announcedAt: Long
        if (pending != null) {
            itemId = pending.itemId
            header = pending.header
            announcedAt = pending.announcedAtMs
        } else {
            // Header payload raced/lost: fall back to what Nearby gives us.
            // Size is verified against the actual temp file; SHA-256 is skipped.
            itemId = "recv-" + UUID.randomUUID()
            header = FileHeader(
                name = sanitizeReceivedName(received.file.name),
                sizeBytes = received.file.length(),
                mimeType = "application/octet-stream",
                sha256 = ""
            )
            announcedAt = System.currentTimeMillis()
            _state.update { st ->
                st.copy(
                    direction = TransferDirection.RECEIVE,
                    isTransferring = true,
                    sessionStartedAtMs = st.sessionStartedAtMs ?: announcedAt,
                    items = st.items + FileTransferItem(
                        id = itemId,
                        name = header.name,
                        sizeBytes = header.sizeBytes,
                        mimeType = header.mimeType,
                        status = FileStatus.TRANSFERRING,
                        startedAtMs = announcedAt
                    )
                )
            }
        }

        receiveItemsByPayload[received.payloadId] = itemId
        receiveSpeedByPayload[received.payloadId] = SpeedTracker()
        val job = scope.launch {
            verifyAndSaveReceivedFile(received, itemId, header, announcedAt)
        }
        verifyJobs[received.payloadId] = job
    }

    private fun sanitizeReceivedName(name: String): String =
        FileUtils.sanitizeFileName(name.ifBlank { "received_file" })

    private suspend fun verifyAndSaveReceivedFile(
        received: ReceivedFile,
        itemId: String,
        header: FileHeader,
        announcedAtMs: Long
    ) {
        try {
            // Wait until Nearby reports this payload finished (SUCCESS/FAILURE/CANCELLED),
            // the item is marked terminal elsewhere (disconnect/cancel), or we are cancelled.
            var finalStatus: Int? = null
            while (true) {
                val s = receiveFinalStatus[received.payloadId]
                if (s != null) {
                    finalStatus = s
                    break
                }
                val item = _state.value.items.firstOrNull { it.id == itemId }
                if (item == null || item.status.isTerminal) break
                delay(120)
            }

            when (finalStatus) {
                PayloadTransferUpdate.Status.SUCCESS -> {
                    updateItem(itemId) { it.copy(status = FileStatus.VERIFYING, speedBytesPerSec = 0.0) }
                    try {
                        val saved = withContext(Dispatchers.IO) {
                            storageManager.saveReceivedFile(received.file, header)
                        }
                        updateItem(itemId) {
                            it.copy(
                                status = FileStatus.COMPLETED,
                                transferredBytes = saved.sizeBytes,
                                sizeBytes = saved.sizeBytes,
                                speedBytesPerSec = 0.0,
                                localUri = saved.uri.toString(),
                                sha256Hex = saved.sha256Hex
                            )
                        }
                        historyRepository.add(
                            TransferRecord(
                                fileName = header.name,
                                sizeBytes = saved.sizeBytes,
                                direction = TransferDirection.RECEIVE.name,
                                status = "SUCCESS",
                                timestampMs = System.currentTimeMillis(),
                                remoteDeviceName = _state.value.remoteDeviceName,
                                localUri = saved.uri.toString(),
                                mimeType = saved.mimeType,
                                sha256Hex = saved.sha256Hex,
                                durationMs = System.currentTimeMillis() - announcedAtMs
                            )
                        )
                    } catch (e: CancellationException) {
                        updateItem(itemId) { it.copy(status = FileStatus.CANCELLED, speedBytesPerSec = 0.0) }
                        withContext(NonCancellable) {
                            addReceiveHistory(header, "CANCELLED", null, null, announcedAtMs)
                        }
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Verifying/saving ${header.name} failed", e)
                        updateItem(itemId) {
                            it.copy(
                                status = FileStatus.FAILED,
                                speedBytesPerSec = 0.0,
                                errorMessage = e.message ?: "Could not save the received file."
                            )
                        }
                        addReceiveHistory(header, "FAILED", null, null, announcedAtMs)
                    }
                }
                PayloadTransferUpdate.Status.FAILURE -> {
                    updateItem(itemId) {
                        it.copy(
                            status = FileStatus.FAILED,
                            speedBytesPerSec = 0.0,
                            errorMessage = "Receiving failed. The connection may have dropped."
                        )
                    }
                    addReceiveHistory(header, "FAILED", null, null, announcedAtMs)
                }
                PayloadTransferUpdate.Status.CANCELED -> {
                    updateItem(itemId) { it.copy(status = FileStatus.CANCELLED, speedBytesPerSec = 0.0) }
                    addReceiveHistory(header, "CANCELLED", null, null, announcedAtMs)
                }
                else -> {
                    // Item reached a terminal state via disconnect/cancel handling;
                    // that path owns the final status (and any history we add here would race it).
                    val item = _state.value.items.firstOrNull { it.id == itemId }
                    if (item != null && !item.status.isTerminal) {
                        updateItem(itemId) {
                            it.copy(
                                status = FileStatus.FAILED,
                                speedBytesPerSec = 0.0,
                                errorMessage = "Transfer ended before this file completed."
                            )
                        }
                        addReceiveHistory(header, "FAILED", null, null, announcedAtMs)
                    }
                }
            }
        } finally {
            receiveItemsByPayload.remove(received.payloadId)
            receiveFinalStatus.remove(received.payloadId)
            receiveSpeedByPayload.remove(received.payloadId)
            verifyJobs.remove(received.payloadId)
            try { received.file.delete() } catch (ignored: Exception) { }
            finalizeReceiveSession()
        }
    }

    private suspend fun addReceiveHistory(
        header: FileHeader,
        status: String,
        localUri: String?,
        sha256Hex: String?,
        announcedAtMs: Long
    ) {
        historyRepository.add(
            TransferRecord(
                fileName = header.name,
                sizeBytes = header.sizeBytes.coerceAtLeast(0),
                direction = TransferDirection.RECEIVE.name,
                status = status,
                timestampMs = System.currentTimeMillis(),
                remoteDeviceName = _state.value.remoteDeviceName,
                localUri = localUri,
                mimeType = header.mimeType,
                sha256Hex = sha256Hex,
                durationMs = System.currentTimeMillis() - announcedAtMs
            )
        )
    }

    /**
     * Emits the session-finished event exactly once. Items still being verified
     * (payload complete, copy in flight) defer finalization until their job ends.
     */
    private fun finalizeReceiveSession() {
        synchronized(receiveLock) {
            if (receiveFinishedEmitted) return
        }
        val activeItemIds = receiveItemsByPayload.values.toSet()
        var hasActiveItem = false
        _state.update { st ->
            val mapped = st.items.map { item ->
                when {
                    item.status.isTerminal -> item
                    item.id in activeItemIds -> {
                        hasActiveItem = true
                        item
                    }
                    else -> item.copy(
                        status = FileStatus.FAILED,
                        speedBytesPerSec = 0.0,
                        errorMessage = "Transfer ended before this file completed."
                    )
                }
            }
            st.copy(isTransferring = false, items = mapped)
        }
        if (hasActiveItem) return
        synchronized(receiveLock) {
            if (receiveFinishedEmitted) return
            receiveFinishedEmitted = true
        }
        val snapshot = _state.value
        if (snapshot.items.isEmpty()) return
        _events.tryEmit(
            TransferEvent.Finished(
                completed = snapshot.completedCount,
                failed = snapshot.failedCount,
                cancelled = snapshot.cancelledCount,
                wasCancelled = snapshot.cancelledCount > 0
            )
        )
    }

    // ---------- shared payload updates ----------

    private fun handlePayloadUpdate(update: PayloadTransferUpdate) {
        val payloadId = update.payloadId

        sendItemsByPayload[payloadId]?.let { itemId ->
            val tracker = sendSpeedByPayload.getOrPut(payloadId) { SpeedTracker() }
            val speed = tracker.update(update.bytesTransferred)
            when (update.status) {
                PayloadTransferUpdate.Status.IN_PROGRESS -> updateItem(itemId) {
                    it.copy(
                        status = FileStatus.TRANSFERRING,
                        transferredBytes = update.bytesTransferred,
                        speedBytesPerSec = speed
                    )
                }
                PayloadTransferUpdate.Status.SUCCESS -> {
                    updateItem(itemId) {
                        it.copy(
                            transferredBytes = update.totalBytes.coerceAtLeast(it.transferredBytes),
                            speedBytesPerSec = 0.0
                        )
                    }
                    sendOutcomes[payloadId]?.complete(SendOutcome.SUCCESS)
                }
                PayloadTransferUpdate.Status.FAILURE -> {
                    updateItem(itemId) { it.copy(speedBytesPerSec = 0.0) }
                    sendOutcomes[payloadId]?.complete(SendOutcome.FAILED)
                }
                PayloadTransferUpdate.Status.CANCELED -> {
                    updateItem(itemId) { it.copy(speedBytesPerSec = 0.0) }
                    sendOutcomes[payloadId]?.complete(SendOutcome.CANCELLED)
                }
                else -> Unit
            }
            return
        }

        receiveItemsByPayload[payloadId]?.let { itemId ->
            val tracker = receiveSpeedByPayload.getOrPut(payloadId) { SpeedTracker() }
            val speed = tracker.update(update.bytesTransferred)
            when (update.status) {
                PayloadTransferUpdate.Status.IN_PROGRESS -> updateItem(itemId) {
                    it.copy(
                        status = FileStatus.TRANSFERRING,
                        transferredBytes = update.bytesTransferred,
                        speedBytesPerSec = speed
                    )
                }
                PayloadTransferUpdate.Status.SUCCESS -> {
                    receiveFinalStatus[payloadId] = update.status
                    updateItem(itemId) {
                        it.copy(
                            status = FileStatus.VERIFYING,
                            transferredBytes = update.totalBytes.coerceAtLeast(it.transferredBytes),
                            speedBytesPerSec = 0.0
                        )
                    }
                }
                PayloadTransferUpdate.Status.FAILURE -> {
                    receiveFinalStatus[payloadId] = update.status
                    updateItem(itemId) { it.copy(speedBytesPerSec = 0.0) }
                }
                PayloadTransferUpdate.Status.CANCELED -> {
                    receiveFinalStatus[payloadId] = update.status
                    updateItem(itemId) { it.copy(speedBytesPerSec = 0.0) }
                }
                else -> Unit
            }
        }
    }

    private fun handleDisconnected() {
        // Unblock a sender waiting on its current file.
        val outcomes = sendOutcomes.values.toList()
        sendOutcomes.clear()
        outcomes.forEach { it.complete(SendOutcome.FAILED) }
        sendCancelRequested = true

        synchronized(receiveLock) { pendingHeaders.clear() }

        _state.update { st ->
            st.copy(
                isTransferring = false,
                items = st.items.map { item ->
                    if (item.status == FileStatus.TRANSFERRING ||
                        item.status == FileStatus.PREPARING ||
                        item.status == FileStatus.QUEUED
                    ) {
                        item.copy(
                            status = FileStatus.FAILED,
                            speedBytesPerSec = 0.0,
                            errorMessage = item.errorMessage ?: "Connection lost."
                        )
                    } else {
                        item
                    }
                }
            )
        }
        _events.tryEmit(TransferEvent.Message("Connection lost."))
        // Verification jobs (if any) finalize the receive session when they end.
        scope.launch { finalizeReceiveSession() }
    }

    private fun updateItem(itemId: String, transform: (FileTransferItem) -> FileTransferItem) {
        _state.update { st ->
            st.copy(items = st.items.map { if (it.id == itemId) transform(it) else it })
        }
    }

    companion object {
        private const val TAG = "FileTransfer"
    }
}
