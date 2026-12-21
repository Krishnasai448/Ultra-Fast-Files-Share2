package com.ultrafast.filesshare.qr

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.ReaderException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.nio.ByteBuffer

data class RotatedLuminance(val data: ByteArray, val width: Int, val height: Int)

/**
 * Rotates a packed Y-plane (luminance) buffer by multiples of 90 degrees.
 * Pure function, unit-tested on the JVM (see YPlaneRotationTest).
 */
object YPlaneRotation {
    fun rotate(data: ByteArray, width: Int, height: Int, rotationDegrees: Int): RotatedLuminance {
        val degrees = ((rotationDegrees % 360) + 360) % 360
        if (width <= 0 || height <= 0 || data.size < width * height) {
            return RotatedLuminance(data, width.coerceAtLeast(0), height.coerceAtLeast(0))
        }
        return when (degrees) {
            90 -> {
                // (x, y) -> (height-1-y, x); newW = height, newH = width
                val out = ByteArray(width * height)
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        out[x * height + (height - 1 - y)] = data[y * width + x]
                    }
                }
                RotatedLuminance(out, height, width)
            }
            180 -> {
                val out = ByteArray(width * height)
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        out[(height - 1 - y) * width + (width - 1 - x)] = data[y * width + x]
                    }
                }
                RotatedLuminance(out, width, height)
            }
            270 -> {
                // (x, y) -> (y, width-1-x); newW = height, newH = width
                val out = ByteArray(width * height)
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        out[(width - 1 - x) * height + y] = data[y * width + x]
                    }
                }
                RotatedLuminance(out, height, width)
            }
            else -> RotatedLuminance(data, width, height)
        }
    }
}

/**
 * CameraX [ImageAnalysis.Analyzer] that decodes QR codes from the luma plane
 * with ZXing core. Runs on a background executor; calls [onCode] exactly once
 * for the first successful decode.
 */
class QrCodeAnalyzer(private val onCode: (String) -> Unit) : ImageAnalysis.Analyzer {
    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf<DecodeHintType, Any>(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.CHARACTER_SET to "UTF-8"
            )
        )
    }

    @Volatile
    private var found = false

    override fun analyze(image: ImageProxy) {
        if (found) {
            image.close()
            return
        }
        try {
            val plane = image.planes[0]
            val packed = extractPackedLuminance(plane.buffer, plane.rowStride, image.width, image.height)
            val rotated = YPlaneRotation.rotate(
                packed, image.width, image.height, image.imageInfo.rotationDegrees
            )
            val source = PlanarYUVLuminanceSource(
                rotated.data, rotated.width, rotated.height,
                0, 0, rotated.width, rotated.height, false
            )
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            try {
                val result = reader.decode(bitmap)
                val text = result.text
                if (!text.isNullOrBlank()) {
                    found = true
                    onCode(text)
                }
            } catch (e: ReaderException) {
                // No QR code in this frame; keep scanning.
            } finally {
                reader.reset()
            }
        } catch (e: Exception) {
            // Malformed/partial frame; ignore and wait for the next one.
        } finally {
            image.close()
        }
    }

    /** Copies the Y plane into a tightly packed array, dropping any row-stride padding. */
    private fun extractPackedLuminance(
        buffer: ByteBuffer,
        rowStride: Int,
        width: Int,
        height: Int
    ): ByteArray {
        val duplicate = buffer.duplicate()
        val packed = ByteArray(width * height)
        if (rowStride == width) {
            val copy = ByteArray(duplicate.remaining())
            duplicate.get(copy)
            System.arraycopy(copy, 0, packed, 0, minOf(copy.size, packed.size))
            return packed
        }
        val rowBytes = ByteArray(width)
        for (row in 0 until height) {
            val offset = row * rowStride
            if (offset + width > duplicate.capacity()) break
            duplicate.position(offset)
            duplicate.get(rowBytes)
            System.arraycopy(rowBytes, 0, packed, row * width, width)
        }
        return packed
    }
}
