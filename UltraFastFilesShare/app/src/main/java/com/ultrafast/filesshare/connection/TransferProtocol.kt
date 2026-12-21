package com.ultrafast.filesshare.connection

import org.json.JSONObject

/**
 * Small control protocol carried in Nearby Connections *bytes* payloads,
 * sent alongside the high-bandwidth *file* payloads.
 *
 * Sequence for every file: HELLO (once) -> [header, file payload] x N -> DONE.
 * The header lets the receiver verify the received file (size + SHA-256)
 * before it is published to Downloads, and gives it the real file name/type
 * (Nearby file payloads only carry a temporary cache file name).
 */
object TransferProtocol {
    /** Service id discoverer and advertiser must share (same app on both phones). */
    const val SERVICE_ID = "com.ultrafast.filesshare.transfer"

    /** Advertised endpoint names look like "UFFS:<pairingId>"; unrelated apps never match. */
    const val ENDPOINT_PREFIX = "UFFS:"

    const val PREFIX_HELLO = "UFFS_HELLO:"
    const val PREFIX_HEADER = "UFFS_FILE:"
    const val PREFIX_DONE = "UFFS_DONE"

    fun endpointName(pairingId: String): String = ENDPOINT_PREFIX + pairingId

    fun pairingIdFromEndpointName(name: String): String? =
        name.takeIf { it.startsWith(ENDPOINT_PREFIX) }
            ?.removePrefix(ENDPOINT_PREFIX)
            ?.takeIf { it.isNotBlank() }

    fun helloPayload(deviceName: String): ByteArray =
        (PREFIX_HELLO + deviceName).toByteArray(Charsets.UTF_8)

    fun parseHello(bytes: ByteArray): String? {
        val text = bytes.toString(Charsets.UTF_8)
        return if (text.startsWith(PREFIX_HELLO)) {
            text.removePrefix(PREFIX_HELLO).takeIf { it.isNotBlank() }
        } else null
    }

    fun fileHeaderPayload(header: FileHeader): ByteArray {
        val json = JSONObject()
            .put("name", header.name)
            .put("size", header.sizeBytes)
            .put("mime", header.mimeType)
            .put("sha", header.sha256)
        return (PREFIX_HEADER + json.toString()).toByteArray(Charsets.UTF_8)
    }

    fun parseFileHeader(bytes: ByteArray): FileHeader? {
        val text = bytes.toString(Charsets.UTF_8)
        if (!text.startsWith(PREFIX_HEADER)) return null
        return try {
            val json = JSONObject(text.removePrefix(PREFIX_HEADER))
            FileHeader(
                name = json.optString("name").ifBlank { "received_file" },
                sizeBytes = json.optLong("size", -1L),
                mimeType = json.optString("mime", "application/octet-stream"),
                sha256 = json.optString("sha", "")
            )
        } catch (e: Exception) {
            null
        }
    }

    fun donePayload(): ByteArray = PREFIX_DONE.toByteArray(Charsets.UTF_8)

    fun isDone(bytes: ByteArray): Boolean =
        bytes.toString(Charsets.UTF_8) == PREFIX_DONE
}

/** Metadata the sender announces right before each file payload. */
data class FileHeader(
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val sha256: String
)
