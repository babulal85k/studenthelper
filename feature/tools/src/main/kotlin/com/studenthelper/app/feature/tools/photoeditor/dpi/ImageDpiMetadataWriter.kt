package com.studenthelper.app.feature.tools.photoeditor.dpi

import com.studenthelper.app.feature.tools.photoeditor.domain.EditorExportFormat
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import kotlin.math.roundToInt

/**
 * Pure binary metadata writer for embedding exact print DPI into exported JPEG and PNG byte streams
 * WITHOUT re-encoding or resampling pixel data.
 *
 * - JPEG: Updates or inserts JFIF APP0 segment (`FF E0`) with `units = 1 (pixels per inch)` and X/Y density.
 * - PNG: Updates or inserts `pHYs` chunk (`pixels per meter`, unit specifier = 1) with valid IEEE CRC32.
 */
object ImageDpiMetadataWriter {

    private const val METERS_PER_INCH = 0.0254
    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )

    fun embedDpiMetadata(
        imageBytes: ByteArray,
        format: EditorExportFormat,
        dpi: Int
    ): ByteArray {
        val safeDpi = dpi.coerceIn(DpiDimensionCalculator.MIN_DPI, DpiDimensionCalculator.MAX_DPI)
        return when (format) {
            EditorExportFormat.JPEG -> embedJpegJfifDpi(imageBytes, safeDpi)
            EditorExportFormat.PNG -> embedPngPhysDpi(imageBytes, safeDpi)
            EditorExportFormat.WEBP, EditorExportFormat.PDF -> imageBytes
        }
    }

    /**
     * Reads back the JFIF APP0 DPI from JPEG bytes (returns null if no JFIF density present).
     */
    fun readJpegJfifDpi(jpegBytes: ByteArray): Int? {
        if (jpegBytes.size < 20 || jpegBytes[0] != 0xFF.toByte() || jpegBytes[1] != 0xD8.toByte()) {
            return null
        }
        var pos = 2
        while (pos + 4 < jpegBytes.size && jpegBytes[pos] == 0xFF.toByte()) {
            val marker = jpegBytes[pos + 1].toInt() and 0xFF
            if (marker == 0xDA || marker == 0xD9) break // SOS / EOI
            val segLen = ((jpegBytes[pos + 2].toInt() and 0xFF) shl 8) or
                (jpegBytes[pos + 3].toInt() and 0xFF)
            if (segLen < 2 || pos + 2 + segLen > jpegBytes.size) break
            if (marker == 0xE0 && segLen >= 16 && isJfifIdentifier(jpegBytes, pos + 4)) {
                val units = jpegBytes[pos + 11].toInt() and 0xFF
                val xDensity = ((jpegBytes[pos + 12].toInt() and 0xFF) shl 8) or
                    (jpegBytes[pos + 13].toInt() and 0xFF)
                return when (units) {
                    1 -> xDensity
                    2 -> (xDensity * 2.54).roundToInt()
                    else -> null
                }
            }
            pos += 2 + segLen
        }
        return null
    }

    /**
     * Reads back the pHYs DPI from PNG bytes (returns null if no pHYs chunk present).
     */
    fun readPngPhysDpi(pngBytes: ByteArray): Int? {
        if (pngBytes.size < 33 || !isPngHeader(pngBytes)) return null
        var pos = 8
        while (pos + 12 <= pngBytes.size) {
            val len = ByteBuffer.wrap(pngBytes, pos, 4).order(ByteOrder.BIG_ENDIAN).int
            val type = String(pngBytes, pos + 4, 4, Charsets.US_ASCII)
            if (len < 0 || pos + 12 + len > pngBytes.size) break
            if (type == "pHYs" && len == 9) {
                val dataStart = pos + 8
                val ppuX = ByteBuffer.wrap(pngBytes, dataStart, 4).order(ByteOrder.BIG_ENDIAN).int
                val unit = pngBytes[dataStart + 8].toInt() and 0xFF
                if (unit == 1 && ppuX > 0) {
                    return (ppuX * METERS_PER_INCH).roundToInt()
                }
            }
            pos += 12 + len
        }
        return null
    }

    internal fun embedJpegJfifDpi(jpegBytes: ByteArray, dpi: Int): ByteArray {
        if (jpegBytes.size < 4 || jpegBytes[0] != 0xFF.toByte() || jpegBytes[1] != 0xD8.toByte()) {
            return jpegBytes
        }

        // Check if an existing JFIF APP0 segment is present near the start; update in place on a copy
        var pos = 2
        while (pos + 4 < jpegBytes.size && jpegBytes[pos] == 0xFF.toByte()) {
            val marker = jpegBytes[pos + 1].toInt() and 0xFF
            if (marker == 0xDA || marker == 0xD9) break
            val segLen = ((jpegBytes[pos + 2].toInt() and 0xFF) shl 8) or
                (jpegBytes[pos + 3].toInt() and 0xFF)
            if (segLen < 2 || pos + 2 + segLen > jpegBytes.size) break
            if (marker == 0xE0 && segLen >= 16 && isJfifIdentifier(jpegBytes, pos + 4)) {
                val copy = jpegBytes.copyOf()
                copy[pos + 11] = 1 // pixels per inch
                copy[pos + 12] = ((dpi shr 8) and 0xFF).toByte()
                copy[pos + 13] = (dpi and 0xFF).toByte()
                copy[pos + 14] = ((dpi shr 8) and 0xFF).toByte()
                copy[pos + 15] = (dpi and 0xFF).toByte()
                return copy
            }
            pos += 2 + segLen
        }

        // Insert a standard 18-byte JFIF APP0 segment immediately after SOI (FF D8)
        val app0 = byteArrayOf(
            0xFF.toByte(), 0xE0.toByte(),
            0x00, 0x10,                         // length = 16
            0x4A, 0x46, 0x49, 0x46, 0x00,       // "JFIF\0"
            0x01, 0x01,                         // version 1.1
            0x01,                               // units = DPI (pixels/inch)
            ((dpi shr 8) and 0xFF).toByte(),
            (dpi and 0xFF).toByte(),
            ((dpi shr 8) and 0xFF).toByte(),
            (dpi and 0xFF).toByte(),
            0x00, 0x00                          // thumbnail 0x0
        )

        val out = ByteArrayOutputStream(jpegBytes.size + app0.size)
        out.write(jpegBytes, 0, 2)
        out.write(app0)
        out.write(jpegBytes, 2, jpegBytes.size - 2)
        return out.toByteArray()
    }

    internal fun embedPngPhysDpi(pngBytes: ByteArray, dpi: Int): ByteArray {
        if (pngBytes.size < 33 || !isPngHeader(pngBytes)) {
            return pngBytes
        }

        val pixelsPerMeter = (dpi / METERS_PER_INCH).roundToInt().coerceAtLeast(1)
        val physChunk = buildPngPhysChunk(pixelsPerMeter)

        val out = ByteArrayOutputStream(pngBytes.size + physChunk.size)
        out.write(pngBytes, 0, 8) // PNG signature

        var pos = 8
        var inserted = false
        while (pos + 12 <= pngBytes.size) {
            val len = ByteBuffer.wrap(pngBytes, pos, 4).order(ByteOrder.BIG_ENDIAN).int
            val type = String(pngBytes, pos + 4, 4, Charsets.US_ASCII)
            val totalChunkLen = 12 + len
            if (len < 0 || pos + totalChunkLen > pngBytes.size) {
                out.write(pngBytes, pos, pngBytes.size - pos)
                break
            }

            if (type == "pHYs") {
                if (!inserted) {
                    out.write(physChunk)
                    inserted = true
                }
            } else {
                out.write(pngBytes, pos, totalChunkLen)
                if (type == "IHDR" && !inserted) {
                    out.write(physChunk)
                    inserted = true
                }
            }
            pos += totalChunkLen
        }
        return out.toByteArray()
    }

    private fun buildPngPhysChunk(pixelsPerMeter: Int): ByteArray {
        val typeBytes = byteArrayOf('p'.code.toByte(), 'H'.code.toByte(), 'Y'.code.toByte(), 's'.code.toByte())
        val data = ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN)
            .putInt(pixelsPerMeter)
            .putInt(pixelsPerMeter)
            .put(1.toByte()) // unit = meter
            .array()

        val crc = CRC32().apply {
            update(typeBytes)
            update(data)
        }.value.toInt()

        return ByteBuffer.allocate(4 + 4 + 9 + 4).order(ByteOrder.BIG_ENDIAN)
            .putInt(9)
            .put(typeBytes)
            .put(data)
            .putInt(crc)
            .array()
    }

    private fun isJfifIdentifier(bytes: ByteArray, offset: Int): Boolean {
        return offset + 5 <= bytes.size &&
            bytes[offset] == 'J'.code.toByte() &&
            bytes[offset + 1] == 'F'.code.toByte() &&
            bytes[offset + 2] == 'I'.code.toByte() &&
            bytes[offset + 3] == 'F'.code.toByte() &&
            bytes[offset + 4] == 0.toByte()
    }

    private fun isPngHeader(bytes: ByteArray): Boolean {
        if (bytes.size < PNG_SIGNATURE.size) return false
        for (i in PNG_SIGNATURE.indices) {
            if (bytes[i] != PNG_SIGNATURE[i]) return false
        }
        return true
    }
}
