package com.ultrafast.filesshare.qr

import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID

/**
 * Temporary pairing identifier shown by the receiver (QR code + readable text).
 *
 * Wire format inside the QR: `UFFS1|<uuid>|<url-encoded device name>|<expiry epoch ms>`
 * The UUID doubles as the Nearby endpoint name ("UFFS:<uuid>"), so the sender
 * can pick exactly the right advertiser out of all nearby devices and ignore
 * everything else. The QR is only an identification mechanism — the actual
 * file bytes always travel over the Nearby Connections transport.
 */
data class PairingCode(
    val pairingId: String,
    val deviceName: String,
    val expiresAtEpochMs: Long
) {
    fun encode(): String =
        listOf(PREFIX, pairingId, urlEncode(deviceName), expiresAtEpochMs.toString())
            .joinToString("|")

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
        expiresAtEpochMs > 0 && nowMs > expiresAtEpochMs

    fun remainingMs(nowMs: Long = System.currentTimeMillis()): Long =
        if (expiresAtEpochMs <= 0) Long.MAX_VALUE else (expiresAtEpochMs - nowMs).coerceAtLeast(0)

    companion object {
        const val PREFIX = "UFFS1"
        const val VALIDITY_MS = 10 * 60 * 1000L

        fun create(deviceName: String, nowMs: Long = System.currentTimeMillis()): PairingCode =
            PairingCode(
                pairingId = UUID.randomUUID().toString(),
                deviceName = deviceName,
                expiresAtEpochMs = nowMs + VALIDITY_MS
            )

        /**Strictly parses QR content. Fails for foreign QR codes and expired codes. */
        fun decode(raw: String, nowMs: Long = System.currentTimeMillis()): Result<PairingCode> {
            val parts = raw.trim().split("|")
            if (parts.size != 4 || parts[0] != PREFIX) {
                return Result.failure(
                    IllegalArgumentException("This is not an Ultra Fast Files Share QR code.")
                )
            }
            val pairingId = parts[1]
            try {
                UUID.fromString(pairingId)
            } catch (e: Exception) {
                return Result.failure(IllegalArgumentException("Invalid pairing code in QR code."))
            }
            val expiry = parts[3].toLongOrNull()
                ?: return Result.failure(IllegalArgumentException("Invalid pairing code in QR code."))
            val code = PairingCode(pairingId, urlDecode(parts[2]), expiry)
            if (code.isExpired(nowMs)) return Result.failure(ExpiredPairingException())
            return Result.success(code)
        }

        /**
         * Parses what the user typed manually: either the full QR text, or just the
         * readable pairing code (the UUID shown under the QR). For a bare UUID the
         * device name/expiry are unknown; discovery still matches by endpoint name.
         */
        fun parseManual(rawInput: String, nowMs: Long = System.currentTimeMillis()): Result<PairingCode> {
            val trimmed = rawInput.trim()
            if (trimmed.contains("|")) return decode(trimmed, nowMs)
            return try {
                val uuid = UUID.fromString(trimmed).toString()
                Result.success(PairingCode(uuid, "", 0L))
            } catch (e: Exception) {
                Result.failure(
                    IllegalArgumentException("Enter the pairing code exactly as shown on the other phone, or scan its QR code.")
                )
            }
        }
    }
}

class ExpiredPairingException :
    IllegalArgumentException("This QR code has expired. Ask the receiver to show a new QR code.")

private fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")

private fun urlDecode(value: String): String = try {
    URLDecoder.decode(value, "UTF-8")
} catch (e: Exception) {
    value
}
