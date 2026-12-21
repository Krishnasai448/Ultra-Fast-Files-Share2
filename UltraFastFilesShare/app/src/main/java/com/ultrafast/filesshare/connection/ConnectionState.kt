package com.ultrafast.filesshare.connection

import java.io.File

/**
 * Observable state of the Nearby Connections session.
 *
 * The security-critical rule of the app lives here: a connection only ever
 * reaches [Connected] after the user on this device has explicitly accepted
 * it (see NearbyConnectionManager.acceptPendingConnection). Nothing is ever
 * auto-accepted unless the user enabled that option in Settings.
 */
sealed interface ConnectionState {
    data object Idle : ConnectionState

    /** This device is advertising; [pairingId] is the temporary code shown in the QR. */
    data class Advertising(val pairingId: String, val expiresAtEpochMs: Long) : ConnectionState

    /** This device is discovering, looking for the endpoint of one specific pairing code. */
    data class Discovering(val pairingId: String, val remoteDeviceName: String) : ConnectionState

    /** An incoming request arrived (receiver side). [authenticationDigits] must be compared by both users. */
    data class Incoming(
        val endpointId: String,
        val remoteName: String,
        val authenticationDigits: String
    ) : ConnectionState

    /** Outgoing request initiated (sender side). Awaiting the user's digit confirmation. */
    data class Connecting(
        val endpointId: String,
        val remoteName: String,
        val authenticationDigits: String
    ) : ConnectionState

    data class Connected(val endpointId: String, val remoteName: String) : ConnectionState

    data class Failed(val message: String) : ConnectionState
}

/** Raw bytes payload received from the peer (control/channel messages, see TransferProtocol). */
class PayloadBytes(val endpointId: String, val bytes: ByteArray)

/** A file payload whose bytes have started arriving; [file] is written by Nearby Connections. */
data class ReceivedFile(val endpointId: String, val payloadId: Long, val file: File)
