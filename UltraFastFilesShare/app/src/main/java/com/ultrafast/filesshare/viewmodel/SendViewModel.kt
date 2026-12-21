package com.ultrafast.filesshare.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrafast.filesshare.AppContainer
import com.ultrafast.filesshare.connection.ConnectionState
import com.ultrafast.filesshare.data.AppSettings
import com.ultrafast.filesshare.qr.PairingCode
import com.ultrafast.filesshare.service.TransferForegroundService
import com.ultrafast.filesshare.service.TransferServiceState
import com.ultrafast.filesshare.transfer.SelectedFile
import com.ultrafast.filesshare.transfer.TransferEvent
import com.ultrafast.filesshare.utils.FileUtils
import com.ultrafast.filesshare.utils.NearbyPermissions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * State machine for the Send flow:
 * pick files (SAF) -> scan QR / enter code -> discover that exact receiver ->
 * user compares authentication digits on both phones -> accept -> files stream.
 *
 * The actual byte movement lives in FileTransferManager; this ViewModel only
 * orchestrates connection + transfer start/stop and exposes UI state.
 */
class SendViewModel(private val container: AppContainer) : ViewModel() {
    private val appContext = container.appContext
    private val connectionManager = container.connectionManager
    private val transferManager = container.transferManager

    val settings: StateFlow<AppSettings> = container.settingsRepository.settings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        AppSettings(deviceName = container.settingsRepository.defaultDeviceName())
    )
    val connectionState = connectionManager.state
    val transferState = transferManager.state

    private val _selectedFiles = MutableStateFlow<List<SelectedFile>>(emptyList())
    val selectedFiles: StateFlow<List<SelectedFile>> = _selectedFiles

    private val _connectingTo = MutableStateFlow<PairingCode?>(null)
    val connectingTo: StateFlow<PairingCode?> = _connectingTo

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private var deviceName: String = container.settingsRepository.defaultDeviceName()
    private var pendingSendFiles: List<SelectedFile>? = null
    private var sendStartedForEndpoint: String? = null

    init {
        viewModelScope.launch {
            container.settingsRepository.settings.collect { s ->
                deviceName = s.deviceName
                connectionManager.localDeviceName = s.deviceName
            }
        }
        viewModelScope.launch {
            connectionManager.state.collect { state ->
                when (state) {
                    is ConnectionState.Connected -> {
                        val files = pendingSendFiles
                        if (files != null && sendStartedForEndpoint != state.endpointId) {
                            sendStartedForEndpoint = state.endpointId
                            transferManager.startSend(
                                endpointId = state.endpointId,
                                files = files,
                                senderDeviceName = deviceName,
                                remoteDeviceName = state.remoteName
                            )
                            updateServiceText()
                        }
                    }
                    is ConnectionState.Failed -> {
                        _error.value = state.message
                        pendingSendFiles = null
                        sendStartedForEndpoint = null
                        _connectingTo.value = null
                    }
                    ConnectionState.Idle -> {
                        if (!transferManager.isSendActive()) sendStartedForEndpoint = null
                    }
                    else -> Unit
                }
            }
        }
        viewModelScope.launch {
            connectionManager.connectionFailed.collect { _error.value = it }
        }
        viewModelScope.launch {
            transferManager.events.collect { event ->
                when (event) {
                    is TransferEvent.Finished -> {
                        pendingSendFiles = null
                        stopService()
                        _message.value = finishedMessage(event)
                    }
                    is TransferEvent.Message -> _message.value = event.text
                }
            }
        }
        viewModelScope.launch {
            transferManager.state.collect { ts ->
                if (ts.isTransferring) updateServiceText(tsItems = ts.items.size)
            }
        }
    }

    // ---------- file selection ----------

    fun addFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val existing = _selectedFiles.value.map { it.uri }.toSet()
            val added = uris.filter { it !in existing }.map { uri ->
                withContext(Dispatchers.IO) {
                    val name = FileUtils.queryDisplayName(appContext, uri)
                    SelectedFile(
                        uri = uri,
                        name = name,
                        sizeBytes = FileUtils.querySize(appContext, uri),
                        mimeType = FileUtils.mimeTypeFor(appContext, uri, name)
                    )
                }
            }
            if (added.isNotEmpty()) {
                _selectedFiles.value = _selectedFiles.value + added
            }
        }
    }

    fun removeFile(uri: Uri) {
        _selectedFiles.value = _selectedFiles.value.filter { it.uri != uri }
    }

    fun clearSelectedFiles() {
        _selectedFiles.value = emptyList()
    }

    fun totalSelectedBytes(): Long =
        _selectedFiles.value.sumOf { it.sizeBytes.coerceAtLeast(0L) }

    fun hasUnknownSizes(): Boolean = _selectedFiles.value.any { it.sizeBytes < 0 }

    // ---------- connecting ----------

    fun onQrScanned(raw: String) {
        PairingCode.decode(raw).fold(
            onSuccess = { code -> connect(code) },
            onFailure = { _error.value = it.message ?: "Not a valid Ultra Fast Files Share QR code." }
        )
    }

    fun connectWithManualCode(raw: String) {
        if (_selectedFiles.value.isEmpty()) {
            _error.value = "Choose the files first, then connect to the receiver."
            return
        }
        PairingCode.parseManual(raw).fold(
            onSuccess = { code -> connect(code) },
            onFailure = { _error.value = it.message ?: "Invalid pairing code." }
        )
    }

    private fun connect(code: PairingCode) {
        _error.value = null
        _message.value = null
        if (!NearbyPermissions.hasAll(appContext)) {
            _error.value = "Nearby permissions are required before connecting. Grant them below, then try again."
            return
        }
        pendingSendFiles = _selectedFiles.value.ifEmpty { null }
        sendStartedForEndpoint = null
        connectionManager.localDeviceName = deviceName
        _connectingTo.value = code
        viewModelScope.launch {
            connectionManager.startDiscovery(code)
        }
    }

    fun confirmDigitsMatch() {
        viewModelScope.launch { connectionManager.acceptPendingConnection() }
    }

    fun rejectConnection() {
        pendingSendFiles = null
        sendStartedForEndpoint = null
        _connectingTo.value = null
        connectionManager.rejectPendingConnection()
    }

    fun cancelDiscovery() {
        pendingSendFiles = null
        sendStartedForEndpoint = null
        _connectingTo.value = null
        viewModelScope.launch { connectionManager.stopDiscoverySession() }
    }

    // ---------- transfer ----------

    /** Sends the currently selected files over the already-established connection ("Send more" flow). */
    fun sendNow() {
        val connected = connectionState.value as? ConnectionState.Connected ?: return
        val files = _selectedFiles.value
        if (files.isEmpty()) return
        _error.value = null
        _message.value = null
        pendingSendFiles = files
        sendStartedForEndpoint = connected.endpointId
        transferManager.startSend(
            endpointId = connected.endpointId,
            files = files,
            senderDeviceName = deviceName,
            remoteDeviceName = connected.remoteName
        )
        updateServiceText()
    }

    fun cancelTransfer() {
        transferManager.cancelSend()
    }

    fun finishAndDisconnect() {
        pendingSendFiles = null
        sendStartedForEndpoint = null
        _connectingTo.value = null
        _selectedFiles.value = emptyList()
        transferManager.resetSession()
        stopService()
        viewModelScope.launch { connectionManager.disconnect() }
    }

    /** Clears the finished transfer UI but keeps the connection open for more files. */
    fun prepareSendMore() {
        transferManager.resetSession()
        _selectedFiles.value = emptyList()
        _message.value = null
        _error.value = null
    }

    /** Stops a pending discovery when leaving the screen; never interrupts a live transfer. */
    fun leaveScreen() {
        if (transferManager.isSendActive() || transferManager.state.value.isTransferring) return
        val state = connectionState.value
        if (state is ConnectionState.Discovering || state is ConnectionState.Connecting) {
            pendingSendFiles = null
            _connectingTo.value = null
            viewModelScope.launch { connectionManager.stopDiscoverySession() }
        }
    }

    fun clearMessages() {
        _error.value = null
        _message.value = null
    }

    // ---------- foreground service ----------

    private fun updateServiceText(tsItems: Int = 0) {
        if (settings.value.notificationsEnabled) {
            TransferForegroundService.start(appContext)
        }
        val ts = transferManager.state.value
        TransferServiceState.title.value = "Sending files"
        TransferServiceState.text.value = if (ts.totalBytes > 0) {
            "Sending… ${FileUtils.formatBytes(ts.transferredBytes)} of ${FileUtils.formatBytes(ts.totalBytes)}" +
                if (tsItems > 0) "" else ""
        } else {
            "Sending files…"
        }
    }

    private fun stopService() {
        TransferForegroundService.stop(appContext)
    }

    private fun finishedMessage(event: TransferEvent.Finished): String = when {
        event.wasCancelled ->
            "Transfer cancelled. ${event.completed} file(s) completed before cancellation."
        event.failed > 0 ->
            "Finished with ${event.failed} failed file(s). ${event.completed} sent successfully."
        event.completed == 1 -> "1 file sent successfully."
        else -> "${event.completed} files sent successfully."
    }
}
