package com.studenthelper.app.feature.tools.photoeditor.export

import android.graphics.Bitmap
import android.os.Build
import com.studenthelper.app.feature.tools.photoeditor.domain.CompressionExportSettings
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorExportFormat
import com.studenthelper.app.feature.tools.photoeditor.dpi.ImageDpiMetadataWriter
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class OptimizedImageBytes(
    val bytes: ByteArray,
    val finalWidthPx: Int,
    val finalHeightPx: Int,
    val finalQualityUsed: Int,
    val dpiEmbedded: Int,
    val metTargetSize: Boolean,
    val validationErrors: List<String>,
    val warnings: List<String>
)

/**
 * Iterative compression & target file-size optimizer for JPEG, PNG, and WebP.
 *
 * Guarantees:
 * - Embeds DPI metadata into JPEG (JFIF APP0) and PNG (pHYs) before measuring final byte size.
 * - Uses binary search over quality (22..98) to approach target KB/MB without blind degradation.
 * - Never promises an impossible exact file size: if the target cannot be reached without
 *   unacceptable quality loss (or lossless PNG overhead), returns the best valid output plus a clear explanation.
 */
object FileSizeOptimizer {

    const val MIN_ACCEPTABLE_QUALITY = 22
    const val MAX_QUALITY = 98

    fun compressAndOptimize(
        bitmap: Bitmap,
        settings: CompressionExportSettings,
        dpi: Int,
        allowResolutionFallback: Boolean = false
    ): OptimizedImageBytes {
        val warnings = mutableListOf<String>()
        val validationErrors = mutableListOf<String>()
        val targetMaxBytes = settings.targetMaxBytes
        val requestedQuality = settings.jpegQuality.coerceIn(10, 100)

        if (settings.format == EditorExportFormat.PNG) {
            val rawPng = encodeRaw(bitmap, EditorExportFormat.PNG, 100)
            val withDpi = ImageDpiMetadataWriter.embedDpiMetadata(rawPng, EditorExportFormat.PNG, dpi)
            val metTarget = targetMaxBytes == null || withDpi.size.toLong() <= targetMaxBytes
            if (!metTarget && targetMaxBytes != null) {
                warnings.add(
                    "PNG is lossless (${formatSize(withDpi.size.toLong())}) and cannot be compressed to ${formatSize(targetMaxBytes)} without reducing pixel dimensions or switching to JPEG/WebP."
                )
                validationErrors.add(
                    "Final file size (${formatSize(withDpi.size.toLong())}) exceeds target limit (${formatSize(targetMaxBytes)})."
                )
            }
            checkMinSize(withDpi.size.toLong(), settings.minFileSizeKb, validationErrors)
            return OptimizedImageBytes(
                bytes = withDpi,
                finalWidthPx = bitmap.width,
                finalHeightPx = bitmap.height,
                finalQualityUsed = 100,
                dpiEmbedded = dpi,
                metTargetSize = metTarget,
                validationErrors = validationErrors,
                warnings = warnings
            )
        }

        // Lossy JPEG or WebP
        val initialRaw = encodeRaw(bitmap, settings.format, requestedQuality)
        val initialWithDpi = ImageDpiMetadataWriter.embedDpiMetadata(initialRaw, settings.format, dpi)

        if (targetMaxBytes == null || initialWithDpi.size.toLong() <= targetMaxBytes) {
            checkMinSize(initialWithDpi.size.toLong(), settings.minFileSizeKb, validationErrors)
            return OptimizedImageBytes(
                bytes = initialWithDpi,
                finalWidthPx = bitmap.width,
                finalHeightPx = bitmap.height,
                finalQualityUsed = requestedQuality,
                dpiEmbedded = dpi,
                metTargetSize = true,
                validationErrors = validationErrors,
                warnings = warnings
            )
        }

        // Binary search between MIN_ACCEPTABLE_QUALITY and requestedQuality to stay as close to targetMaxBytes as possible
        var low = MIN_ACCEPTABLE_QUALITY
        var high = max(MIN_ACCEPTABLE_QUALITY, requestedQuality - 1)
        var bestFitting: ByteArray? = null
        var bestQuality = low

        while (low <= high) {
            val mid = (low + high) / 2
            val candidate = ImageDpiMetadataWriter.embedDpiMetadata(
                encodeRaw(bitmap, settings.format, mid),
                settings.format,
                dpi
            )
            if (candidate.size.toLong() <= targetMaxBytes) {
                bestFitting = candidate
                bestQuality = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        if (bestFitting != null) {
            if (bestQuality < 55) {
                warnings.add(
                    "Compressed to quality $bestQuality% to fit within ${formatSize(targetMaxBytes)}."
                )
            }
            checkMinSize(bestFitting.size.toLong(), settings.minFileSizeKb, validationErrors)
            return OptimizedImageBytes(
                bytes = bestFitting,
                finalWidthPx = bitmap.width,
                finalHeightPx = bitmap.height,
                finalQualityUsed = bestQuality,
                dpiEmbedded = dpi,
                metTargetSize = true,
                validationErrors = validationErrors,
                warnings = warnings
            )
        }

        // Optional gentle downscale fallback only when caller explicitly permits reducing pixels (not locked exact px)
        if (allowResolutionFallback) {
            var currentW = bitmap.width
            var currentH = bitmap.height
            repeat(4) {
                currentW = (currentW * 0.85f).roundToInt().coerceAtLeast(100)
                currentH = (currentH * 0.85f).roundToInt().coerceAtLeast(100)
                val scaled = Bitmap.createScaledBitmap(bitmap, currentW, currentH, true)
                try {
                    val candidate = ImageDpiMetadataWriter.embedDpiMetadata(
                        encodeRaw(scaled, settings.format, 68),
                        settings.format,
                        dpi
                    )
                    if (candidate.size.toLong() <= targetMaxBytes) {
                        warnings.add(
                            "Reduced dimensions to ${currentW}×${currentH} px to fit within ${formatSize(targetMaxBytes)} without severe compression artifacts."
                        )
                        checkMinSize(candidate.size.toLong(), settings.minFileSizeKb, validationErrors)
                        return OptimizedImageBytes(
                            bytes = candidate,
                            finalWidthPx = currentW,
                            finalHeightPx = currentH,
                            finalQualityUsed = 68,
                            dpiEmbedded = dpi,
                            metTargetSize = true,
                            validationErrors = validationErrors,
                            warnings = warnings
                        )
                    }
                } finally {
                    if (!scaled.isRecycled) scaled.recycle()
                }
            }
        }

        // Target unreachable without unacceptable quality loss — explain limitation honestly
        val lowestAcceptable = ImageDpiMetadataWriter.embedDpiMetadata(
            encodeRaw(bitmap, settings.format, MIN_ACCEPTABLE_QUALITY),
            settings.format,
            dpi
        )
        warnings.add(
            "Target size (${formatSize(targetMaxBytes)}) could not be reached at ${bitmap.width}×${bitmap.height} px without unacceptable quality loss. Best acceptable size is ${formatSize(lowestAcceptable.size.toLong())} at quality $MIN_ACCEPTABLE_QUALITY%. Try reducing pixel dimensions or DPI."
        )
        validationErrors.add(
            "Final size (${formatSize(lowestAcceptable.size.toLong())}) exceeds target (${formatSize(targetMaxBytes)})."
        )
        return OptimizedImageBytes(
            bytes = lowestAcceptable,
            finalWidthPx = bitmap.width,
            finalHeightPx = bitmap.height,
            finalQualityUsed = MIN_ACCEPTABLE_QUALITY,
            dpiEmbedded = dpi,
            metTargetSize = false,
            validationErrors = validationErrors,
            warnings = warnings
        )
    }

    private fun checkMinSize(sizeBytes: Long, minKb: Int?, validationErrors: MutableList<String>) {
        if (minKb != null && minKb > 0 && sizeBytes < minKb * 1024L) {
            validationErrors.add(
                "Final size (${formatSize(sizeBytes)}) is smaller than the minimum required ($minKb KB). Increase quality or dimensions."
            )
        }
    }

    private fun encodeRaw(bitmap: Bitmap, format: EditorExportFormat, quality: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        val compressFormat = when (format) {
            EditorExportFormat.JPEG, EditorExportFormat.PDF -> Bitmap.CompressFormat.JPEG
            EditorExportFormat.PNG -> Bitmap.CompressFormat.PNG
            EditorExportFormat.WEBP -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
            }
        }
        bitmap.compress(compressFormat, quality.coerceIn(10, 100), baos)
        return baos.toByteArray()
    }

    fun formatSize(bytes: Long): String {
        return when {
            bytes >= 1024L * 1024L -> "${"%.2f".format(bytes / (1024.0 * 1024.0))} MB"
            bytes >= 1024L -> "${"%.1f".format(bytes / 1024.0)} KB"
            else -> "$bytes B"
        }
    }
}
