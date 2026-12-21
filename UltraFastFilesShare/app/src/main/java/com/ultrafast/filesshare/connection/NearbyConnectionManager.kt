package com.ultrafast.filesshare.connection

import android.content.Context
import android.util.Log
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.google.android.gms.tasks.Task
import com.ultrafast.filesshare.qr.PairingCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Thin, honest wrapper around the Google Nearby Connections [ConnectionsClient].
 *
 * Design decisions:
 *  - Strategy is always [Strategy.P2P_POINT_TO_POINT] (1-to-1, highest bandwidth);
 *    advertising and discovery must use the same strategy on both phones.
 *  - The receiver advertises the endpoint name "UFFS:<pairingId>". The sender's
 *    discovery callback only ever connects to that exact endpoint, so unrelated
 *    nearby devices/apps can never be picked up by accident.
 *  - A connection reaches [ConnectionState.Connected] only after *both* users
 *    have compared the authentication digits and accepted. Nothing here ever
 *    calls acceptConnection on its own (the optional auto-accept setting is
 *    applied by the ViewModel, with a clear warning, and is off by default).
 *  - File bytes are sent as file payloads ([Payload.fromFile]); small control
 *    messages (see TransferProtocol) go as bytes payloads. The QR code is only
 *    an identification mechanism, never the transport.
 */
class NearbyConnectionManager(context: Context) {
    private val appContext: Context = context.applicationContext
    private val connectionsClient: ConnectionsClient = Nearby.getConnectionsClient(appContext)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _bytesPayloads = MutableSharedFlow<PayloadBytes>(extraBufferCapacity = 256)
    val bytesPayloads: SharedFlow<PayloadBytes> = _bytesPayloads.asSharedFlow()

    private val _filePayloads = MutableSharedFlow<ReceivedFile>(extraBufferCapacity = 256)
    val filePayloads: SharedFlow<ReceivedFile> = _filePayloads.asSharedFlow()

    private val _payloadUpdates = MutableSharedFlow<Pair<String, PayloadTransferUpdate>>(extraBufferCapacity = 1024)
    val payloadUpdates: SharedFlow<Pair<String, PayloadTransferUpdate>> = _payloadUpdates.asSharedFlow()

    private val _disconnected = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    val disconnected: SharedFlow<Unit> = _disconnected.asSharedFlow()

    private val _connectionFailed = MutableSharedFlow<String>(extraBufferCapacity = 16)
    /** Human-readable reasons (rejected, radio errors...) for banners/toasts. */
    val connectionFailed: SharedFlow<String> = _connectionFailed.asSharedFlow()

    /** Endpoint name presented to the peer when we request a connection (the device name). */
    @Volatile
    var localDeviceName: String = "Ultra Fast Files Share"

    @Volatile
    var connectedEndpointId: String? = null
        private set

    private enum class Mode { NONE, ADVERTISING, DISCOVERING, CONNECTED }

    @Volatile private var mode: Mode = Mode.NONE
    @Volatile private var advertisingPairingId: String? = null
    @Volatile private var advertisingExpiryMs: Long = 0L
    @Volatile private var discoveringPairingId: String? = null
    @Volatile private var expectedRemoteDisplayName: String = "Receiver device"
    @Volatile private var pendingEndpointId: String? = null
    @Volatile private var pendingRemoteName: String = ""
    @Volatile private var requestedEndpointId: String? = null

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> {
                    val bytes = payload.asBytes()
                    if (bytes != null) {
                        _bytesPayloads.tryEmit(PayloadBytes(endpointId, bytes))
                    }
                }
                Payload.Type.FILE -> {
                    val file = payload.asFile()?.asJavaFile()
                    if (file != null) {
                        _filePayloads.tryEmit(ReceivedFile(endpointId, payload.id, file))
                    } else {
                        Log.w(TAG, "FILE payload ${payload.id} had no underlying file")
                    }
                }
                else -> Log.d(TAG, "Ignoring payload type ${payload.type}")
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            _payloadUpdates.tryEmit(endpointId to update)
        }
    }

    private val lifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, connectionInfo: ConnectionInfo) {
            val digits = connectionInfo.authenticationDigits.orEmpty()
            pendingEndpointId = endpointId
            if (mode == Mode.DISCOVERING) {
                pendingRemoteName = expectedRemoteDisplayName.ifBlank { "Receiver device" }
                _state.value = ConnectionState.Connecting(endpointId, pendingRemoteName, digits)
            } else {
                pendingRemoteName = connectionInfo.endpointName.orEmpty()
                    .ifBlank { "Nearby device" }
                _state.value = ConnectionState.Incoming(endpointId, pendingRemoteName, digits)
            }
            Log.i(TAG, "onConnectionInitiated endpoint=$endpointId incoming=${connectionInfo.isIncomingConnection}")
        }

        override fun onConnectionResult(endpointId: String, resolution: ConnectionResolution) {
            val status = resolution.status
            if (status.statusCode == ConnectionsStatusCodes.STATUS_OK) {
                connectedEndpointId = endpointId
                val name = pendingRemoteName.ifBlank { expectedRemoteDisplayName }
                pendingEndpointId = null
                mode = Mode.CONNECTED
                // One-to-one session established: stop looking for anyone else.
                try { connectionsClient.stopDiscovery() } catch (ignored: Exception) { }
                try { connectionsClient.stopAdvertising() } catch (ignored: Exception) { }
                _state.value = ConnectionState.Connected(endpointId, name)
            } else {
                val message = userMessage(status.statusCode, status.statusMessage)
                Log.w(TAG, "Connection result not OK: code=${status.statusCode} $message")
                pendingEndpointId = null
                _connectionFailed.tryEmit(message)
                _state.value = if (mode == Mode.ADVERTISING) {
                    // Receiver stays discoverable so the sender can retry with a fresh attempt.
                    ConnectionState.Advertising(advertisingPairingId.orEmpty(), advertisingExpiryMs)
                } else {
                    mode = Mode.NONE
                    ConnectionState.Failed(message)
                }
            }
        }

        override fun onDisconnected(endpointId: String) {
            val wasConnected = endpointId == connectedEndpointId
            if (wasConnected) connectedEndpointId = null
            if (endpointId == pendingEndpointId) pendingEndpointId = null
            if (wasConnected) {
                mode = Mode.NONE
                _disconnected.tryEmit(Unit)
                _state.value = ConnectionState.Idle
            } else {
                _state.value = when (mode) {
                    Mode.ADVERTISING -> ConnectionState.Advertising(
                        advertisingPairingId.orEmpty(), advertisingExpiryMs
                    )
                    Mode.DISCOVERING -> ConnectionState.Discovering(
                        discoveringPairingId.orEmpty(), expectedRemoteDisplayName
                    )
                    else -> ConnectionState.Idle
                }
            }
        }
    }

    private val discoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            val expectedPairingId = discoveringPairingId ?: return
            val advertisedName = info.endpointName.orEmpty()
            if (TransferProtocol.pairingIdFromEndpointName(advertisedName) == expectedPairingId) {
                // Exactly the receiver from the QR/pairing code. Nothing else is ever connected to.
                requestedEndpointId = endpointId
                connectToEndpoint(endpointId)
            } else {
                Log.d(TAG, "Ignoring discovered endpoint (not the scanned pairing code)")
            }
        }

        override fun onEndpointLost(endpointId: String) {
            if (endpointId == requestedEndpointId) requestedEndpointId = null
        }
    }

    // ---------- advertising (receiver) ----------

    suspend fun startAdvertising(code: PairingCode) {
        stopAdvertisingAndDiscovery()
        mode = Mode.ADVERTISING
        advertisingPairingId = code.pairingId
        advertisingExpiryMs = code.expiresAtEpochMs
        discoveringPairingId = null
        pendingEndpointId = null
        connectedEndpointId = null
        requestedEndpointId = null
        _state.value = ConnectionState.Advertising(code.pairingId, code.expiresAtEpochMs)
        try {
            connectionsClient.startAdvertising(
                TransferProtocol.endpointName(code.pairingId),
                TransferProtocol.SERVICE_ID,
                lifecycleCallback,
                AdvertisingOptions.Builder()
                    .setStrategy(Strategy.P2P_POINT_TO_POINT)
                    .setLowPower(false)
                    .build()
            ).awaitResult()
        } catch (e: Exception) {
            Log.e(TAG, "startAdvertising failed", e)
            mode = Mode.NONE
            val message = userMessageFor(e, "Could not start receiving. Make sure Bluetooth and Wi-Fi are on, then try again.")
            _state.value = ConnectionState.Failed(message)
            _connectionFailed.tryEmit(message)
        }
    }

    suspend fun stopAdvertisingSession() {
        if (mode != Mode.ADVERTISING) return
        try { connectionsClient.stopAdvertising() } catch (ignored: Exception) { }
        mode = Mode.NONE
        advertisingPairingId = null
        _state.value = ConnectionState.Idle
    }

    // ---------- discovery (sender) ----------

    suspend fun startDiscovery(code: PairingCode) {
        stopAdvertisingAndDiscovery()
        mode = Mode.DISCOVERING
        discoveringPairingId = code.pairingId
        expectedRemoteDisplayName = code.deviceName.ifBlank { "Receiver device" }
        advertisingPairingId = null
        pendingEndpointId = null
        connectedEndpointId = null
        requestedEndpointId = null
        _state.value = ConnectionState.Discovering(code.pairingId, expectedRemoteDisplayName)
        try {
            connectionsClient.startDiscovery(
                TransferProtocol.SERVICE_ID,
                discoveryCallback,
                DiscoveryOptions.Builder()
                    .setStrategy(Strategy.P2P_POINT_TO_POINT)
                    .setLowPower(false)
                    .build()
            ).awaitResult()
        } catch (e: Exception) {
            Log.e(TAG, "startDiscovery failed", e)
            mode = Mode.NONE
            val message = userMessageFor(e, "Could not start looking for the receiver. Make sure Bluetooth and Wi-Fi are on, then try again.")
            _state.value = ConnectionState.Failed(message)
            _connectionFailed.tryEmit(message)
        }
    }

    suspend fun stopDiscoverySession() {
        if (mode != Mode.DISCOVERING) return
        try { connectionsClient.stopDiscovery() } catch (ignored: Exception) { }
        mode = Mode.NONE
        discoveringPairingId = null
        requestedEndpointId = null
        _state.value = ConnectionState.Idle
    }

    private fun connectToEndpoint(endpointId: String) {
        ioScope.launch {
            try {
                connectionsClient.requestConnection(
                    localDeviceName,
                    endpointId,
                    lifecycleCallback
                ).awaitResult()
                // onConnectionInitiated will now fire with the authentication digits.
            } catch (e: Exception) {
                Log.e(TAG, "requestConnection failed", e)
                val message = userMessageFor(e, "Could not reach the receiver. Make sure both phones are nearby, then scan the QR code again.")
                _connectionFailed.tryEmit(message)
                if (_state.value is ConnectionState.Discovering) {
                    mode = Mode.NONE
                    try { connectionsClient.stopDiscovery() } catch (ignored: Exception) { }
                    _state.value = ConnectionState.Failed(message)
                }
            }
        }
    }

    // ---------- accept / reject ----------

    /** Accepts the pending initiated connection. Only ever called after explicit user confirmation (or the warned auto-accept setting). */
    suspend fun acceptPendingConnection() {
        val endpointId = pendingEndpointId ?: when (val s = _state.value) {
            is ConnectionState.Incoming -> s.endpointId
            is ConnectionState.Connecting -> s.endpointId
            else -> null
        } ?: return
        try {
            connectionsClient.acceptConnection(endpointId, payloadCallback).awaitResult()
        } catch (e: Exception) {
            Log.e(TAG, "acceptConnection failed", e)
            val message = userMessageFor(e, "Could not accept the connection.")
            _connectionFailed.tryEmit(message)
            pendingEndpointId = null
            _state.value = if (mode == Mode.ADVERTISING) {
                ConnectionState.Advertising(advertisingPairingId.orEmpty(), advertisingExpiryMs)
            } else {
                mode = Mode.NONE
                ConnectionState.Failed(message)
            }
        }
    }

    fun rejectPendingConnection() {
        val endpointId = pendingEndpointId ?: when (val s = _state.value) {
            is ConnectionState.Incoming -> s.endpointId
            is ConnectionState.Connecting -> s.endpointId
            else -> connectedEndpointId
        } ?: return
        pendingEndpointId = null
        try {
            connectionsClient.rejectConnection(endpointId)
                .addOnFailureListener { connectionsClient.disconnectFromEndpoint(endpointId) }
        } catch (e: Exception) {
            try { connectionsClient.disconnectFromEndpoint(endpointId) } catch (ignored: Exception) { }
        }
        _state.value = if (mode == Mode.ADVERTISING) {
            ConnectionState.Advertising(advertisingPairingId.orEmpty(), advertisingExpiryMs)
        } else {
            if (mode == Mode.DISCOVERING) {
                try { connectionsClient.stopDiscovery() } catch (ignored: Exception) { }
            }
            mode = Mode.NONE
            ConnectionState.Idle
        }
    }

    // ---------- payloads ----------

    /** Sends a small control (bytes) payload. Returns the payload id, or null if sending failed. */
    suspend fun sendBytesPayload(endpointId: String, bytes: ByteArray): Long? {
        return try {
            val payload = Payload.fromBytes(bytes)
            connectionsClient.sendPayload(endpointId, payload).awaitResult()
            payload.id
        } catch (e: Exception) {
            Log.w(TAG, "sendBytesPayload failed", e)
            null
        }
    }

    /** Queues a file payload. Resolves once Nearby has accepted it for sending; completion arrives via payloadUpdates. */
    suspend fun sendFilePayload(endpointId: String, payload: Payload) {
        connectionsClient.sendPayload(endpointId, payload).awaitResult()
    }

    fun cancelPayloadSafe(payloadId: Long) {
        try {
            connectionsClient.cancelPayload(payloadId)
        } catch (ignored: Exception) {
            // best effort
        }
    }

    // ---------- teardown ----------

    suspend fun disconnect() {
        val endpointId = connectedEndpointId ?: pendingEndpointId ?: requestedEndpointId
        pendingEndpointId = null
        connectedEndpointId = null
        requestedEndpointId = null
        discoveringPairingId = null
        advertisingPairingId = null
        mode = Mode.NONE
        try { connectionsClient.stopAdvertising() } catch (ignored: Exception) { }
        try { connectionsClient.stopDiscovery() } catch (ignored: Exception) { }
        if (endpointId != null) {
            try { connectionsClient.disconnectFromEndpoint(endpointId) } catch (ignored: Exception) { }
        }
        _state.value = ConnectionState.Idle
    }

    private fun stopAdvertisingAndDiscovery() {
        try { connectionsClient.stopAdvertising() } catch (ignored: Exception) { }
        try { connectionsClient.stopDiscovery() } catch (ignored: Exception) { }
    }

    // ---------- error mapping ----------

    private fun userMessageFor(e: Exception, fallback: String): String {
        val code = (e as? ApiException)?.statusCode
        return if (code != null) userMessage(code, e.message) else fallback
    }

    private fun userMessage(statusCode: Int, statusMessage: String?): String = when (statusCode) {
        ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED ->
            "The other device rejected the connection."
        ConnectionsStatusCodes.STATUS_BLUETOOTH_ERROR ->
            "Bluetooth error. Turn Bluetooth off and on again, then retry."
        ConnectionsStatusCodes.STATUS_RADIO_ERROR ->
            "Radio error. Make sure Bluetooth and Wi-Fi are turned on, then retry."
        ConnectionsStatusCodes.MISSING_SETTING_LOCATION_MUST_BE_ON ->
            "Location services must be turned ON for device discovery on this Android version. Your location is never used or stored. Turn it on, then retry."
        ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT ->
            "This device is already connected to another device."
        ConnectionsStatusCodes.STATUS_OUT_OF_ORDER_API_CALL,
        ConnectionsStatusCodes.STATUS_ALREADY_HAVE_ACTIVE_STRATEGY ->
            "The previous session has not fully ended yet. Wait a moment, then retry."
        else -> when {
            statusCode >= 8000 && statusCode < 8100 -> "Nearby connection error ($statusCode). Keep the phones close together and retry."
            !statusMessage.isNullOrBlank() -> statusMessage
            else -> "Connection failed ($statusCode). Keep the phones close together and retry."
        }
    }

    companion object {
        private const val TAG = "NearbyConnection"
    }
}

/** Small Task-to-coroutine bridge (avoids an extra play-services-coroutines dependency). */
private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        if (!continuation.isActive) return@addOnCompleteListener
        if (task.isSuccessful) {
            @Suppress("UNCHECKED_CAST")
            continuation.resume(task.result as T)
        } else {
            continuation.resumeWithException(
                task.exception ?: IllegalStateException("Nearby operation failed")
            )
        }
    }
}
