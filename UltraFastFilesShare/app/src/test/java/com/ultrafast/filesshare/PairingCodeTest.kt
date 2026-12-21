package com.ultrafast.filesshare

import com.ultrafast.filesshare.qr.ExpiredPairingException
import com.ultrafast.filesshare.qr.PairingCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingCodeTest {

    @Test
    fun encodeDecode_roundTrip() {
        val now = 1_700_000_000_000L
        val code = PairingCode.create("Pixel 8 • My Phone", now)
        val decoded = PairingCode.decode(code.encode(), now + 1_000).getOrThrow()
        assertEquals(code.pairingId, decoded.pairingId)
        assertEquals("Pixel 8 • My Phone", decoded.deviceName)
        assertEquals(code.expiresAtEpochMs, decoded.expiresAtEpochMs)
    }

    @Test
    fun decode_expiredCodeFails() {
        val now = 1_700_000_000_000L
        val code = PairingCode.create("Phone", now)
        val result = PairingCode.decode(code.encode(), now + PairingCode.VALIDITY_MS + 1)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ExpiredPairingException)
    }

    @Test
    fun decode_foreignQrFails() {
        val result = PairingCode.decode("https://example.com/some-link", 1_700_000_000_000L)
        assertTrue(result.isFailure)
    }

    @Test
    fun decode_badUuidFails() {
        val raw = "UFFS1|not-a-uuid|Phone|9999999999999"
        assertTrue(PairingCode.decode(raw, 1_700_000_000_000L).isFailure)
    }

    @Test
    fun parseManual_bareUuidWorks() {
        val code = PairingCode.create("Phone")
        val parsed = PairingCode.parseManual(code.pairingId).getOrThrow()
        assertEquals(code.pairingId, parsed.pairingId)
        assertEquals("", parsed.deviceName)
        assertEquals(0L, parsed.expiresAtEpochMs)
    }

    @Test
    fun parseManual_fullQrTextWorks() {
        val now = System.currentTimeMillis()
        val code = PairingCode.create("Galaxy S24", now)
        val parsed = PairingCode.parseManual(code.encode(), now).getOrThrow()
        assertEquals(code.pairingId, parsed.pairingId)
        assertEquals("Galaxy S24", parsed.deviceName)
    }

    @Test
    fun parseManual_garbageFails() {
        assertTrue(PairingCode.parseManual("hello there").isFailure)
        assertTrue(PairingCode.parseManual("").isFailure)
        assertTrue(PairingCode.parseManual("12345").isFailure)
    }
}
