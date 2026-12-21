package com.ultrafast.filesshare

import com.ultrafast.filesshare.utils.FileUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileUtilsTest {

    @Test
    fun formatBytes_scales() {
        assertEquals("0 B", FileUtils.formatBytes(0))
        assertEquals("512 B", FileUtils.formatBytes(512))
        assertEquals("1.0 KB", FileUtils.formatBytes(1024))
        assertEquals("1.5 MB", FileUtils.formatBytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("2.0 GB", FileUtils.formatBytes(2L * 1024 * 1024 * 1024))
    }

    @Test
    fun formatSpeed_scales() {
        assertEquals("0 MB/s", FileUtils.formatSpeed(0.0))
        assertEquals("512 KB/s", FileUtils.formatSpeed(512.0 * 1024))
        assertEquals("25.0 MB/s", FileUtils.formatSpeed(25.0 * 1024 * 1024))
    }

    @Test
    fun sanitize_stripsPathsAndIllegalChars() {
        assertEquals("photo.jpg", FileUtils.sanitizeFileName("/sdcard/DCIM/photo.jpg"))
        assertEquals("evil_.txt", FileUtils.sanitizeFileName("../../evil?.txt"))
        assertEquals("a_b_c.txt", FileUtils.sanitizeFileName("""a:b*c.txt"""))
        assertEquals("unnamed_file", FileUtils.sanitizeFileName("..."))
        assertEquals("unnamed_file", FileUtils.sanitizeFileName("///"))
    }

    @Test
    fun sanitize_keepsUnicodeNames() {
        assertEquals("旅行写真.jpg", FileUtils.sanitizeFileName("旅行写真.jpg"))
    }

    @Test
    fun eta_formatting() {
        assertEquals("--:--", FileUtils.formatEta(null))
        assertEquals("45s", FileUtils.formatEta(45))
        assertEquals("2m 5s", FileUtils.formatEta(125))
        assertEquals("1h 2m", FileUtils.formatEta(3720))
    }

    @Test
    fun sha256_knownVector() {
        // SHA-256("abc") — well-known test vector.
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            FileUtils.sha256Hex("abc".toByteArray(Charsets.UTF_8))
        )
        assertTrue(FileUtils.sha256Hex(ByteArray(0)).length == 64)
    }
}
