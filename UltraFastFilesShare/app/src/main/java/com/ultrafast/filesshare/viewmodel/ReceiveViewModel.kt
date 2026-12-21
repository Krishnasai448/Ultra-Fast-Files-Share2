package com.ultrafast.filesshare.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrafast.filesshare.AppContainer
import com.ultrafast.filesshare.connection.ConnectionState
import com.ultrafast.filesshare.data.AppSettings
import com.ultrafast.filesshare.qr.PairingCode
import com.ultrafast.filesshare.service.TransferForegroundService
import com.ultrafast.filesshare.service.TransferServiceState
import com.ultrafast.filesshare.transfer.TransferEvent
import com.ultrafast.filesshare.utils.FileUtils
import com.ultrafast.filesshare.utils.NearbyPermissions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * State machine for the Receive flow:
 * generate temporary pairing code -> advertise -> show QR -> sender connects ->
 * user compares digits and accepts -> files stream in and are verified.
 *
 * The pairing code expires after 10 minutes; [restartCode] issues a fresh one
 * (the old endpoint is replaced, so stale QR screenshots stop working).
 */
class ReceiveViewModel(private val container: AppContainer) : ViewModel() {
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

    private val _pairingCode = MutableStateFlow<PairingCode?>(null)
    val pairingCode: StateFlow<PairingCode?> = _pairingCode

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private var deviceName: String = container.settingsRepository.defaultDeviceName()
    private var autoAcceptEnabled: Boolean = false
    private var autoAcceptHandledFor: String? = null
    private var receiveSessionEndpoint: String? = null

    init {
        viewModelScope.launch {
            container.settingsRepository.settings.collect { s ->
                deviceName = s.deviceName
                autoAcceptEnabled = s.autoAcceptConnections
                connectionManager.localDeviceName = s.deviceName
            }
        }
        viewModelScope.launch {
            connectionManager.state.collect { state ->
                when (state) {
                    is ConnectionState.Connected -> {
                        if (receiveSessionEndpoint != state.endpointId) {
                            receiveSessionEndpoint = state.endpointId
                            transferManager.beginReceiveSession(state.remoteName)
                            _message.value = null
                            _error.value = null
                            updateServiceText()
                        }
                    }
                    is ConnectionState.Incoming -> {
                        if (autoAcceptEnabled && autoAcceptHandledFor != state.endpointId) {
                            autoAcceptHandledFor = state.endpointId
                            _message.value =
                                "Auto-accepted ${state.remoteName.ifBlank { "a nearby device" }} (this setting is risky — see Settings)."
                            viewModelScope.launch { connectionManager.acceptPendingConnection() }
                        }
                    }
                    is ConnectionState.Failed -> {
                        _error.value = state.message
                    }
                    ConnectionState.Idle -> {
                        receiveSessionEndpoint = null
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
                        stopService()
                        _message.value = finishedMessage(event)
                    }
                    is TransferEvent.Message -> _message.value = event.text
                }
            }
        }
        viewModelScope.launch {
            transferManager.state.collect { ts ->
                if (ts.isTransferring) updateServiceText()
            }
        }
    }

    // ---------- advertising lifecycle ----------

    fun startAdvertisingIfNeeded() {
        if (_pairingCode.value != null) return
        if (!NearbyPermissions.hasAll(appContext)) {
            _error.value = "Nearby permissions are required before receiving. Grant them below, then try again."
            return
        }
        val code = PairingCode.create(deviceName)
        _pairingCode.value = code
        autoAcceptHandledFor = null
        connectionManager.localDeviceName = deviceName
        _error.value = null
        viewModelScope.launch {
            connectionManager.startAdvertising(code)
        }
    }

    /** Generates a fresh QR code (used when the old one expired). No-op while connected/transferring. */
    fun restartCode() {
        val connected = connectionState.value is ConnectionState.Connected
        val transferring = transferManager.state.value.isTransferring
        if (connected || transferring) return
        _pairingCode.value = null
        receiveSessionEndpoint = null
        viewModelScope.launch {
            connectionManager.stopAdvertisingSession()
            startAdvertisingIfNeeded()
        }
        _message.value = "New QR code generated."
    }

    // ---------- connection decisions ----------

    fun acceptConnection() {
        viewModelScope.launch { connectionManager.acceptPendingConnection() }
    }

    fun rejectConnection() {
        autoAcceptHandledFor = null
        connectionManager.rejectPendingConnection()
    }

    // ---------- transfer / teardown ----------

    fun cancelReceiving() {
        stopService()
        if (transferManager.state.value.items.isNotEmpty()) {
            transferManager.cancelReceive()
        }
        _pairingCode.value = null
        autoAcceptHandledFor = null
        receiveSessionEndpoint = null
        transferManager.resetSession()
        viewModelScope.launch { connectionManager.disconnect() }
    }

    fun cancelTransfer() {
        transferManager.cancelReceive()
        // Disconnecting also tears down the (now pointless) session.
        viewModelScope.launch { connectionManager.disconnect() }
    }

    fun finish() {
        stopService()
        _pairingCode.value = null
        autoAcceptHandledFor = null
        receiveSessionEndpoint = null
        transferManager.resetSession()
        viewModelScope.launch { connectionManager.disconnect() }
    }

    fun clearMessages() {
        _error.value = null
        _message.value = null
    }

    // ---------- foreground service ----------

    private fun updateServiceText() {
        if (settings.value.notificationsEnabled) {
            TransferForegroundService.start(appContext)
        }
        val ts = transferManager.state.value
        TransferServiceState.title.value = "Receiving files"
        TransferServiceState.text.value = if (ts.totalBytes > 0) {
            "Receiving… ${FileUtils.formatBytes(ts.transferredBytes)} of ${FileUtils.formatBytes(ts.totalBytes)}"
        } else {
            "Receiving files…"
        }
    }

    private fun stopService() {
        TransferForegroundService.stop(appContext)
    }

    private fun finishedMessage(event: TransferEvent.Finished): String = when {
        event.wasCancelled ->
            "Receiving cancelled. ${event.completed} file(s) were saved before cancellation."
        event.failed > 0 ->
            "Finished with ${event.failed} failed file(s). ${event.completed} saved successfully."
        event.completed == 1 -> "1 file received and verified."
        else -> "${event.completed} files received and verified."
    }
}
