package com.studenthelper.app.feature.tools.photo

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.core.ui.components.PhotoEnhancePreset
import com.studenthelper.app.core.ui.components.PhotoEnhancer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.FloatBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Singleton
class ImageProcessingEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val segmenter by lazy {
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundConfidenceMask()
            .build()
        SubjectSegmentation.getClient(options)
    }

    suspend fun processImage(
        sourceUri: Uri,
        spec: ImageEditSpec,
        outputNamePrefix: String = "examsaathi_img"
    ): ProcessedImageOutput = withContext(ioDispatcher) {
        val warnings = mutableListOf<String>()
        val contentResolver = context.contentResolver

        val decoded = decodeDownsampledWithExif(
            contentResolver = contentResolver,
            uri = sourceUri,
            requestedMaxDim = computeSafeDecodeMaxDimension(spec)
        )

        var working = decoded
        try {
            working = applyRotation(working, spec.rotationDegrees)
            working = applyCropAndAspectRatio(working, spec.cropRect, spec.aspectRatio)

            if (spec.backgroundMode != BackgroundMode.ORIGINAL) {
                working = applyBackgroundMode(working, spec.backgroundMode, spec.format, warnings)
            }

            if (spec.enhancePreset != PhotoEnhancePreset.NONE ||
                spec.sharpness > 0.01f ||
                kotlin.math.abs(spec.saturation - 1f) > 0.01f
            ) {
                working = PhotoEnhancer.enhanceBitmap(
                    source = working,
                    preset = spec.enhancePreset,
                    extraSharpness = spec.sharpness,
                    saturation = spec.saturation,
                    recycleSource = true
                )
            }

            if (spec.brightness != 0f || spec.contrast != 1f || spec.grayscale) {
                working = applyToneAndColorAdjustments(
                    source = working,
                    brightness = spec.brightness,
                    contrast = spec.contrast,
                    grayscale = spec.grayscale
                )
            }

            if (spec.signatureCleanup) {
                working = applySignatureCleanup(working, spec.signatureThreshold)
            }

            working = resizeToTarget(working, spec.targetWidthPx, spec.targetHeightPx)

            val outputDir = File(context.filesDir, "studio_exports").apply { mkdirs() }
            val safePrefix = outputNamePrefix.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            val outputFile = File(
                outputDir,
                "${safePrefix}_${System.currentTimeMillis()}.${spec.format.extension}"
            )

            val encoded = encodeWithinConstraints(
                bitmap = working,
                spec = spec,
                warnings = warnings
            )
            outputFile.writeBytes(encoded.bytes)

            val validationErrors = validateOutput(
                widthPx = encoded.finalWidthPx,
                heightPx = encoded.finalHeightPx,
                sizeBytes = encoded.bytes.size.toLong(),
                spec = spec
            )

            ProcessedImageOutput(
                sourceUriString = sourceUri.toString(),
                outputFile = outputFile,
                widthPx = encoded.finalWidthPx,
                heightPx = encoded.finalHeightPx,
                sizeBytes = encoded.bytes.size.toLong(),
                format = spec.format,
                validationErrors = validationErrors,
                warnings = warnings
            )
        } finally {
            if (!working.isRecycled) {
                working.recycle()
            }
        }
    }

    internal fun computeSafeDecodeMaxDimension(spec: ImageEditSpec): Int {
        val requestedMax = max(spec.targetWidthPx ?: 0, spec.targetHeightPx ?: 0)
        return if (requestedMax > 0) {
            min(MAX_WORKING_DIMENSION_PX, max(requestedMax * 2, 1024))
        } else {
            MAX_WORKING_DIMENSION_PX
        }
    }

    internal fun decodeDownsampledWithExif(
        contentResolver: ContentResolver,
        uri: Uri,
        requestedMaxDim: Int
    ): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("Unable to read source image URI: $uri")
        boundsStream.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }

        require(bounds.outWidth > 0 && bounds.outHeight > 0) {
            "Unsupported or corrupted image file"
        }

        val sampleSize = calculateInSampleSize(
            rawWidth = bounds.outWidth,
            rawHeight = bounds.outHeight,
            reqWidth = requestedMaxDim,
            reqHeight = requestedMaxDim
        )

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val bitmap = contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: throw IllegalStateException("Failed to decode bitmap from URI: $uri")

        val orientation = contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL

        return normalizeExifOrientation(bitmap, orientation)
    }

    internal fun calculateInSampleSize(
        rawWidth: Int,
        rawHeight: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (rawHeight > reqHeight || rawWidth > reqWidth) {
            val halfHeight = rawHeight / 2
            val halfWidth = rawWidth / 2
            while ((halfHeight / inSampleSize) >= reqHeight &&
                (halfWidth / inSampleSize) >= reqWidth
            ) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    internal fun normalizeExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) bitmap.recycle()
        return transformed
    }

    internal fun applyCropAndAspectRatio(
        source: Bitmap,
        cropRect: NormalizedCropRect,
        aspectRatio: AspectRatioPreset
    ): Bitmap {
        val cropX = (cropRect.left * source.width).roundToInt().coerceIn(0, source.width - 1)
        val cropY = (cropRect.top * source.height).roundToInt().coerceIn(0, source.height - 1)
        val cropW = ((cropRect.right - cropRect.left) * source.width).roundToInt().coerceIn(1, source.width - cropX)
        val cropH = ((cropRect.bottom - cropRect.top) * source.height).roundToInt().coerceIn(1, source.height - cropY)

        var finalX = cropX
        var finalY = cropY
        var finalW = cropW
        var finalH = cropH

        val targetRatio = aspectRatio.ratio
        if (targetRatio != null && targetRatio > 0f) {
            val currentRatio = cropW.toFloat() / cropH.toFloat()
            if (currentRatio > targetRatio) {
                val adjustedW = max(1, (cropH * targetRatio).roundToInt())
                finalX += (cropW - adjustedW) / 2
                finalW = adjustedW
            } else if (currentRatio < targetRatio) {
                val adjustedH = max(1, (cropW / targetRatio).roundToInt())
                finalY += (cropH - adjustedH) / 2
                finalH = adjustedH
            }
        }

        if (finalX == 0 && finalY == 0 && finalW == source.width && finalH == source.height) {
            return source
        }
        val cropped = Bitmap.createBitmap(source, finalX, finalY, finalW, finalH)
        if (cropped !== source) source.recycle()
        return cropped
    }

    internal fun applyRotation(source: Bitmap, degrees: Int): Bitmap {
        val normalized = ((degrees % 360) + 360) % 360
        if (normalized == 0) return source
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (rotated !== source) source.recycle()
        return rotated
    }

    private suspend fun applyBackgroundMode(
        source: Bitmap,
        mode: BackgroundMode,
        outputFormat: ImageOutputFormat,
        warnings: MutableList<String>
    ): Bitmap {
        if (mode == BackgroundMode.REMOVE_TRANSPARENT && outputFormat == ImageOutputFormat.JPEG) {
            warnings += "JPEG does not support transparency; transparent background replaced with white."
        }
        return try {
            val inputImage = InputImage.fromBitmap(source, 0)
            val segResult = segmenter.process(inputImage).awaitResult()
            val maskBuffer: FloatBuffer = segResult.foregroundConfidenceMask
                ?: throw IllegalStateException("Foreground confidence mask unavailable.")
            maskBuffer.rewind()

            val totalPixels = source.width * source.height
            val maskValues = FloatArray(totalPixels)
            maskBuffer.get(maskValues, 0, min(totalPixels, maskBuffer.remaining()))

            val bgColor = when (mode) {
                BackgroundMode.REMOVE_TRANSPARENT ->
                    if (outputFormat == ImageOutputFormat.JPEG) Color.WHITE else Color.TRANSPARENT
                BackgroundMode.SOLID_WHITE -> Color.WHITE
                BackgroundMode.SOLID_LIGHT_BLUE -> Color.rgb(219, 234, 254)
                BackgroundMode.ORIGINAL -> return source
            }

            val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val srcPixels = IntArray(totalPixels)
            source.getPixels(srcPixels, 0, source.width, 0, 0, source.width, source.height)

            for (idx in 0 until totalPixels) {
                val confidence = maskValues[idx]
                if (confidence < 0.55f) {
                    srcPixels[idx] = bgColor
                }
            }
            result.setPixels(srcPixels, 0, source.width, 0, 0, source.width, source.height)
            source.recycle()
            result
        } catch (t: Throwable) {
            warnings += "Subject background segmentation unavailable on this image/device (${t.localizedMessage ?: "skipped"})."
            source
        }
    }

    internal fun applyToneAndColorAdjustments(
        source: Bitmap,
        brightness: Float,
        contrast: Float,
        grayscale: Boolean
    ): Bitmap {
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        val colorMatrix = ColorMatrix()
        if (grayscale) {
            colorMatrix.setSaturation(0f)
        }

        val c = contrast.coerceIn(0.2f, 3f)
        val translate = (-0.5f * c + 0.5f) * 255f + brightness.coerceIn(-1f, 1f) * 255f
        val contrastMatrix = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, translate,
                0f, c, 0f, 0f, translate,
                0f, 0f, c, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        colorMatrix.postConcat(contrastMatrix)
        paint.colorFilter = ColorMatrixColorFilter(colorMatrix)
        canvas.drawBitmap(source, 0f, 0f, paint)
        source.recycle()
        return output
    }

    internal fun applySignatureCleanup(source: Bitmap, threshold: Int): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        val clampedThreshold = threshold.coerceIn(60, 240)

        for (i in pixels.indices) {
            val px = pixels[i]
            val r = Color.red(px)
            val g = Color.green(px)
            val b = Color.blue(px)
            val lum = (0.299f * r + 0.587f * g + 0.114f * b)
            pixels[i] = if (lum > clampedThreshold) {
                Color.WHITE
            } else {
                // Darken ink strokes while preserving natural anti-aliasing
                val factor = (lum / clampedThreshold).coerceIn(0f, 0.45f)
                val ink = (factor * 90f).roundToInt()
                Color.rgb(ink, ink, ink)
            }
        }

        val cleaned = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        cleaned.setPixels(pixels, 0, w, 0, 0, w, h)
        source.recycle()
        return cleaned
    }

    internal fun resizeToTarget(
        source: Bitmap,
        targetWidthPx: Int?,
        targetHeightPx: Int?
    ): Bitmap {
        val w = targetWidthPx?.takeIf { it > 0 }
        val h = targetHeightPx?.takeIf { it > 0 }
        if (w == null && h == null) return source

        val finalW: Int
        val finalH: Int
        when {
            w != null && h != null -> {
                finalW = w
                finalH = h
            }
            w != null -> {
                finalW = w
                finalH = max(1, (source.height.toFloat() * w / source.width).roundToInt())
            }
            else -> {
                finalH = h!!
                finalW = max(1, (source.width.toFloat() * finalH / source.height).roundToInt())
            }
        }

        if (finalW == source.width && finalH == source.height) return source
        val scaled = Bitmap.createScaledBitmap(source, finalW, finalH, true)
        if (scaled !== source) source.recycle()
        return scaled
    }

    internal data class EncodedPayload(
        val bytes: ByteArray,
        val finalWidthPx: Int,
        val finalHeightPx: Int
    )

    internal fun encodeWithinConstraints(
        bitmap: Bitmap,
        spec: ImageEditSpec,
        warnings: MutableList<String>
    ): EncodedPayload {
        val maxBytes = spec.maxSizeKb?.let { it * 1024 }
        val compressFormat = toAndroidCompressFormat(spec.format)

        if (!spec.format.supportsLossyCompression || maxBytes == null) {
            val bytes = compressBitmapToBytes(bitmap, compressFormat, 100)
            return EncodedPayload(bytes, bitmap.width, bitmap.height)
        }

        val highQualityBytes = compressBitmapToBytes(bitmap, compressFormat, 95)
        if (highQualityBytes.size <= maxBytes) {
            return EncodedPayload(highQualityBytes, bitmap.width, bitmap.height)
        }

        // Binary search quality between 5 and 95 to stay under maxBytes at best quality
        var low = 5
        var high = 95
        var bestBytes: ByteArray? = null
        while (low <= high) {
            val mid = (low + high) / 2
            val candidate = compressBitmapToBytes(bitmap, compressFormat, mid)
            if (candidate.size <= maxBytes) {
                bestBytes = candidate
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        if (bestBytes != null) {
            return EncodedPayload(bestBytes, bitmap.width, bitmap.height)
        }

        // Even quality 5 exceeded maxBytes. Scale down only if exact pixel dims are NOT locked.
        if (!spec.lockExactDimensions) {
            var current = bitmap
            var scale = 0.85f
            repeat(5) {
                val nextW = max(32, (current.width * scale).roundToInt())
                val nextH = max(32, (current.height * scale).roundToInt())
                val scaled = Bitmap.createScaledBitmap(current, nextW, nextH, true)
                if (current !== bitmap && !current.isRecycled) current.recycle()
                current = scaled
                val attempt = compressBitmapToBytes(current, compressFormat, 60)
                if (attempt.size <= maxBytes) {
                    warnings += "Dimensions automatically reduced to ${current.width}x${current.height}px to satisfy ${spec.maxSizeKb} KB limit."
                    val w = current.width
                    val h = current.height
                    if (current !== bitmap) current.recycle()
                    return EncodedPayload(attempt, w, h)
                }
                scale *= 0.85f
            }
            val fallbackBytes = compressBitmapToBytes(current, compressFormat, 15)
            val w = current.width
            val h = current.height
            if (current !== bitmap) current.recycle()
            return EncodedPayload(fallbackBytes, w, h)
        }

        val minQualityBytes = compressBitmapToBytes(bitmap, compressFormat, 5)
        return EncodedPayload(minQualityBytes, bitmap.width, bitmap.height)
    }

    internal fun validateOutput(
        widthPx: Int,
        heightPx: Int,
        sizeBytes: Long,
        spec: ImageEditSpec
    ): List<String> {
        val errors = mutableListOf<String>()
        if (spec.lockExactDimensions) {
            if (spec.targetWidthPx != null && widthPx != spec.targetWidthPx) {
                errors += "Output width ${widthPx}px does not match required ${spec.targetWidthPx}px."
            }
            if (spec.targetHeightPx != null && heightPx != spec.targetHeightPx) {
                errors += "Output height ${heightPx}px does not match required ${spec.targetHeightPx}px."
            }
        }
        if (spec.maxSizeKb != null && sizeBytes > spec.maxSizeKb * 1024L) {
            val actualKb = (sizeBytes / 1024.0)
            errors += String.format(
                "Final file size (%.1f KB) exceeds maximum limit (%d KB) for %s at %dx%dpx.",
                actualKb,
                spec.maxSizeKb,
                spec.format.label,
                widthPx,
                heightPx
            )
        }
        if (spec.minSizeKb != null && sizeBytes < spec.minSizeKb * 1024L) {
            val actualKb = (sizeBytes / 1024.0)
            errors += String.format(
                "Final file size (%.1f KB) is below minimum requirement (%d KB).",
                actualKb,
                spec.minSizeKb
            )
        }
        return errors
    }

    private fun compressBitmapToBytes(
        bitmap: Bitmap,
        format: Bitmap.CompressFormat,
        quality: Int
    ): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(format, quality.coerceIn(0, 100), out)
        return out.toByteArray()
    }

    @Suppress("DEPRECATION")
    private fun toAndroidCompressFormat(format: ImageOutputFormat): Bitmap.CompressFormat =
        when (format) {
            ImageOutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
            ImageOutputFormat.PNG -> Bitmap.CompressFormat.PNG
            ImageOutputFormat.WEBP ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    Bitmap.CompressFormat.WEBP
                }
        }

    companion object {
        private const val MAX_WORKING_DIMENSION_PX = 2048
    }
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { exception ->
        if (cont.isActive) cont.resumeWithException(exception)
    }
    addOnCanceledListener {
        if (cont.isActive) cont.cancel()
    }
}
