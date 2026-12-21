package com.ultrafast.filesshare

import com.ultrafast.filesshare.qr.RotatedLuminance
import com.ultrafast.filesshare.qr.YPlaneRotation
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class YPlaneRotationTest {
    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun rotate0_keepsDataAndDimensions() {
        val data = bytes(1, 2, 3, 4, 5, 6)
        val result: RotatedLuminance = YPlaneRotation.rotate(data, 3, 2, 0)
        assertEquals(3, result.width)
        assertEquals(2, result.height)
        assertArrayEquals(data, result.data)
    }

    @Test
    fun rotate360_isIdentity() {
        val data = bytes(1, 2, 3, 4, 5, 6)
        val result = YPlaneRotation.rotate(data, 3, 2, 360)
        assertEquals(3, result.width)
        assertEquals(2, result.height)
        assertArrayEquals(data, result.data)
    }

    @Test
    fun rotate90Clockwise() {
        // [[1,2,3],[4,5,6]] --90 CW--> [[4,1],[5,2],[6,3]]
        val result = YPlaneRotation.rotate(bytes(1, 2, 3, 4, 5, 6), 3, 2, 90)
        assertEquals(2, result.width)
        assertEquals(3, result.height)
        assertArrayEquals(bytes(4, 1, 5, 2, 6, 3), result.data)
    }

    @Test
    fun rotate180() {
        // [[1,2,3],[4,5,6]] --180--> [[6,5,4],[3,2,1]]
        val result = YPlaneRotation.rotate(bytes(1, 2, 3, 4, 5, 6), 3, 2, 180)
        assertEquals(3, result.width)
        assertEquals(2, result.height)
        assertArrayEquals(bytes(6, 5, 4, 3, 2, 1), result.data)
    }

    @Test
    fun rotate270Clockwise() {
        // [[1,2,3],[4,5,6]] --270 CW--> [[3,6],[2,5],[1,4]]
        val result = YPlaneRotation.rotate(bytes(1, 2, 3, 4, 5, 6), 3, 2, 270)
        assertEquals(2, result.width)
        assertEquals(3, result.height)
        assertArrayEquals(bytes(3, 6, 2, 5, 1, 4), result.data)
    }

    @Test
    fun negativeRotation_normalizes() {
        val data = bytes(1, 2, 3, 4, 5, 6)
        val as270 = YPlaneRotation.rotate(data, 3, 2, 270)
        val asNegative90 = YPlaneRotation.rotate(data, 3, 2, -90)
        assertArrayEquals(as270.data, asNegative90.data)
        assertEquals(as270.width, asNegative90.width)
        assertEquals(as270.height, asNegative90.height)
    }
}
