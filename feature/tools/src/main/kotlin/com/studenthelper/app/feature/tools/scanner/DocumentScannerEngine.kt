package com.studenthelper.app.feature.tools.scanner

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
import androidx.exifinterface.media.ExifInterface
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.studenthelper.app.core.common.IoDispatcher
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

@Singleton
class DocumentScannerEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val devanagariRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    private val scannerDir: File
        get() = File(context.filesDir, "scanner_pages").apply { mkdirs() }

    suspend fun importRawImage(sourceUri: Uri): File = withContext(ioDispatcher) {
        val rawFile = File(scannerDir, "raw_${System.currentTimeMillis()}.jpg")
        val decoded = decodeDownsampledWithExif(sourceUri, maxDim = 2200)
        try {
            FileOutputStream(rawFile).use { out ->
                decoded.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
        rawFile
    }

    suspend fun processPage(
        rawFile: File,
        quad: DocumentQuad,
        rotationDegrees: Int,
        filterMode: ScanFilterMode
    ): File = withContext(ioDispatcher) {
        val source = decodeDownsampledFile(rawFile, MAX_SCAN_DECODE_DIM)
            ?: throw IllegalStateException("Unable to decode scanned page: ${rawFile.name}")

        var working = warpPerspective(source, quad)
        if (working !== source && !source.isRecycled) source.recycle()

        try {
            val rotated = rotateBitmap(working, rotationDegrees)
            if (rotated !== working && !working.isRecycled) working.recycle()
            working = rotated

            val filtered = applyFilter(working, filterMode)
            if (filtered !== working && !working.isRecycled) working.recycle()
            working = filtered

            val outputFile = File(scannerDir, "page_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outputFile).use { out ->
                working.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            outputFile
        } finally {
            if (!working.isRecycled) working.recycle()
        }
    }

    suspend fun recognizeText(
        imageFile: File,
        script: OcrScriptOption
    ): String = withContext(ioDispatcher) {
        val bitmap = decodeDownsampledFile(imageFile, MAX_OCR_DECODE_DIM)
            ?: throw IllegalStateException("Cannot read image for OCR")
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val recognizer = when (script) {
                OcrScriptOption.LATIN_ENGLISH -> latinRecognizer
                OcrScriptOption.DEVANAGARI -> devanagariRecognizer
            }
            val visionText = recognizer.process(image).awaitScanResult()
            visionText.text.trim()
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    suspend fun exportPagesToPdf(
        pages: List<ScannedPage>,
        outputName: String = "StudentHelper_Scan_${System.currentTimeMillis()}.pdf",
        targetMaxBytes: Long? = null
    ): File = withContext(ioDispatcher) {
        require(pages.isNotEmpty()) { "No scanned pages to export" }
        PDFBoxResourceLoader.init(context)

        val safeName = if (outputName.endsWith(".pdf", ignoreCase = true)) outputName else "$outputName.pdf"
        val outFile = File(scannerDir, safeName)

        if (targetMaxBytes == null || targetMaxBytes <= 0L) {
            writeScannedPagesPdf(pages, outFile, jpegQuality = 0.88f, maxDimPx = 2200)
            return@withContext outFile
        }

        // Iteratively step JPEG quality & page resolution until output fits within target KB/MB limit
        val profiles = listOf(
            0.85f to 2000,
            0.72f to 1650,
            0.58f to 1400,
            0.46f to 1150,
            0.35f to 960,
            0.25f to 800,
            0.18f to 640
        )
        for ((quality, maxDim) in profiles) {
            writeScannedPagesPdf(pages, outFile, jpegQuality = quality, maxDimPx = maxDim)
            if (outFile.length() <= targetMaxBytes) {
                break
            }
        }
        outFile
    }

    suspend fun exportPageAsJpg(
        page: ScannedPage,
        outputName: String = "StudentHelper_Scan_${System.currentTimeMillis()}.jpg",
        targetMaxBytes: Long? = null
    ): File = withContext(ioDispatcher) {
        val safeName = if (outputName.endsWith(".jpg", ignoreCase = true) ||
            outputName.endsWith(".jpeg", ignoreCase = true)
        ) outputName else "$outputName.jpg"
        val outFile = File(scannerDir, safeName)

        val original = decodeDownsampledFile(page.processedImageFile, MAX_SCAN_DECODE_DIM)
            ?: throw IllegalStateException("Unable to read scanned page for JPG export")
        var working = original
        try {
            if (targetMaxBytes == null || targetMaxBytes <= 0L) {
                FileOutputStream(outFile).use { out ->
                    working.compress(Bitmap.CompressFormat.JPEG, 92, out)
                }
                return@withContext outFile
            }

            // Binary-search JPEG quality first, then gently scale down if still over target KB/MB
            var scaleAttempts = 0
            while (scaleAttempts < 5) {
                var low = 18
                var high = 95
                var bestBytes: ByteArray? = null
                while (low <= high) {
                    val mid = (low + high) / 2
                    val baos = java.io.ByteArrayOutputStream()
                    working.compress(Bitmap.CompressFormat.JPEG, mid, baos)
                    val candidate = baos.toByteArray()
                    if (candidate.size.toLong() <= targetMaxBytes) {
                        bestBytes = candidate
                        low = mid + 1
                    } else {
                        high = mid - 1
                    }
                }
                if (bestBytes != null) {
                    outFile.writeBytes(bestBytes)
                    return@withContext outFile
                }

                // Downscale by 20% and retry
                val nextW = (working.width * 0.8f).roundToInt().coerceAtLeast(160)
                val nextH = (working.height * 0.8f).roundToInt().coerceAtLeast(160)
                if (nextW == working.width && nextH == working.height) break
                val resized = Bitmap.createScaledBitmap(working, nextW, nextH, true)
                if (working !== original && !working.isRecycled) working.recycle()
                working = resized
                scaleAttempts++
            }

            FileOutputStream(outFile).use { out ->
                working.compress(Bitmap.CompressFormat.JPEG, 20, out)
            }
            outFile
        } finally {
            if (working !== original && !working.isRecycled) working.recycle()
            if (!original.isRecycled) original.recycle()
        }
    }

    private fun writeScannedPagesPdf(
        pages: List<ScannedPage>,
        outFile: File,
        jpegQuality: Float,
        maxDimPx: Int
    ) {
        PDDocument().use { document ->
            pages.forEach { page ->
                val rawBmp = decodeDownsampledFile(page.processedImageFile, maxDimPx)
                    ?: return@forEach
                val maxSide = max(rawBmp.width, rawBmp.height)
                val bmp = if (maxSide > maxDimPx) {
                    val ratio = maxDimPx.toFloat() / maxSide.toFloat()
                    val scaled = Bitmap.createScaledBitmap(
                        rawBmp,
                        max(1, (rawBmp.width * ratio).roundToInt()),
                        max(1, (rawBmp.height * ratio).roundToInt()),
                        true
                    )
                    if (scaled !== rawBmp) rawBmp.recycle()
                    scaled
                } else {
                    rawBmp
                }
                try {
                    val pageRect = PDRectangle(PDRectangle.A4.width, PDRectangle.A4.height)
                    val pdfPage = PDPage(pageRect)
                    document.addPage(pdfPage)

                    val pdImage = JPEGFactory.createFromImage(document, bmp, jpegQuality.coerceIn(0.15f, 0.95f))
                    val scale = minOf(
                        pageRect.width / bmp.width.toFloat(),
                        pageRect.height / bmp.height.toFloat()
                    )
                    val drawW = bmp.width * scale
                    val drawH = bmp.height * scale
                    val offsetX = (pageRect.width - drawW) / 2f
                    val offsetY = (pageRect.height - drawH) / 2f

                    PDPageContentStream(document, pdfPage).use { stream ->
                        stream.drawImage(pdImage, offsetX, offsetY, drawW, drawH)
                    }
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
            document.save(outFile)
        }
    }

    internal fun warpPerspective(source: Bitmap, quad: DocumentQuad): Bitmap {
        val w = source.width.toFloat()
        val h = source.height.toFloat()

        val src = floatArrayOf(
            quad.topLeft.x * w, quad.topLeft.y * h,
            quad.topRight.x * w, quad.topRight.y * h,
            quad.bottomRight.x * w, quad.bottomRight.y * h,
            quad.bottomLeft.x * w, quad.bottomLeft.y * h
        )

        val topWidth = hypot(src[2] - src[0], src[3] - src[1])
        val bottomWidth = hypot(src[4] - src[6], src[5] - src[7])
        val leftHeight = hypot(src[6] - src[0], src[7] - src[1])
        val rightHeight = hypot(src[4] - src[2], src[5] - src[3])

        val outW = max(64, max(topWidth, bottomWidth).roundToInt()).coerceAtMost(2400)
        val outH = max(64, max(leftHeight, rightHeight).roundToInt()).coerceAtMost(3200)

        val dst = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat()
        )

        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(src, 0, dst, 0, 4)
        if (!ok) return source

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(source, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return output
    }

    internal fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
        val normalized = ((degrees % 360) + 360) % 360
        if (normalized == 0) return source
        val outW = if (normalized == 90 || normalized == 270) source.height else source.width
        val outH = if (normalized == 90 || normalized == 270) source.width else source.height
        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val matrix = Matrix().apply {
            postTranslate(-source.width / 2f, -source.height / 2f)
            postRotate(normalized.toFloat())
            postTranslate(outW / 2f, outH / 2f)
        }
        Canvas(output).drawBitmap(
            source,
            matrix,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )
        return output
    }

    internal fun applyFilter(source: Bitmap, mode: ScanFilterMode): Bitmap {
        return when (mode) {
            ScanFilterMode.ORIGINAL -> source
            ScanFilterMode.GRAYSCALE -> applyColorMatrix(source, ColorMatrix().apply { setSaturation(0f) })
            ScanFilterMode.COLOR_ENHANCE -> {
                val cm = ColorMatrix().apply { setSaturation(1.2f) }
                val c = 1.18f
                val t = (-0.5f * c + 0.5f) * 255f
                cm.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            c, 0f, 0f, 0f, t,
                            0f, c, 0f, 0f, t,
                            0f, 0f, c, 0f, t,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
                applyColorMatrix(source, cm)
            }
            ScanFilterMode.SHADOW_CORRECTION -> applyShadowCorrection(source)
            ScanFilterMode.BLACK_AND_WHITE -> applyAdaptiveThreshold(source)
        }
    }

    private fun applyColorMatrix(source: Bitmap, matrix: ColorMatrix): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        Canvas(out).drawBitmap(source, 0f, 0f, paint)
        return out
    }

    /**
     * Estimates local background illumination across a coarse grid and normalizes
     * pixel luminance against the local maximum/ambient level to remove shadows.
     */
    internal fun applyShadowCorrection(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val srcPixels = IntArray(w * h)
        source.getPixels(srcPixels, 0, w, 0, 0, w, h)

        val gridCols = 16
        val gridRows = 16
        val cellW = max(1, w / gridCols)
        val cellH = max(1, h / gridRows)
        val gridR = IntArray(gridCols * gridRows) { 255 }
        val gridG = IntArray(gridCols * gridRows) { 255 }
        val gridB = IntArray(gridCols * gridRows) { 255 }

        for (gy in 0 until gridRows) {
            val yStart = gy * cellH
            val yEnd = if (gy == gridRows - 1) h else minOf(h, yStart + cellH)
            for (gx in 0 until gridCols) {
                val xStart = gx * cellW
                val xEnd = if (gx == gridCols - 1) w else minOf(w, xStart + cellW)
                var sumR = 0L
                var sumG = 0L
                var sumB = 0L
                var count = 0
                for (y in yStart until yEnd step 2) {
                    for (x in xStart until xEnd step 2) {
                        val px = srcPixels[y * w + x]
                        sumR += Color.red(px)
                        sumG += Color.green(px)
                        sumB += Color.blue(px)
                        count++
                    }
                }
                val idx = gy * gridCols + gx
                if (count > 0) {
                    gridR[idx] = max(48, (sumR / count).toInt())
                    gridG[idx] = max(48, (sumG / count).toInt())
                    gridB[idx] = max(48, (sumB / count).toInt())
                }
            }
        }

        for (y in 0 until h) {
            val gy = (y / cellH).coerceIn(0, gridRows - 1)
            for (x in 0 until w) {
                val gx = (x / cellW).coerceIn(0, gridCols - 1)
                val gIdx = gy * gridCols + gx
                val sp = srcPixels[y * w + x]
                val r = (Color.red(sp) * 255 / gridR[gIdx]).coerceIn(0, 255)
                val g = (Color.green(sp) * 255 / gridG[gIdx]).coerceIn(0, 255)
                val b = (Color.blue(sp) * 255 / gridB[gIdx]).coerceIn(0, 255)
                srcPixels[y * w + x] = Color.rgb(r, g, b)
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(srcPixels, 0, w, 0, 0, w, h)
        return out
    }

    internal fun applyAdaptiveThreshold(source: Bitmap): Bitmap {
        val shadowCorrected = applyShadowCorrection(source)
        val w = shadowCorrected.width
        val h = shadowCorrected.height
        val pixels = IntArray(w * h)
        shadowCorrected.getPixels(pixels, 0, w, 0, 0, w, h)
        shadowCorrected.recycle()

        for (i in pixels.indices) {
            val px = pixels[i]
            val lum = 0.299f * Color.red(px) + 0.587f * Color.green(px) + 0.114f * Color.blue(px)
            pixels[i] = if (lum >= 185f) Color.WHITE else Color.BLACK
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun decodeDownsampledWithExif(uri: Uri, maxDim: Int): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri)
            ?: throw IllegalArgumentException("Unable to read image URI")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Unsupported or corrupted image file" }

        var sample = 1
        val rawMax = max(bounds.outWidth, bounds.outHeight)
        while (rawMax / sample > maxDim) sample *= 2

        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw IllegalStateException("Failed to decode image")

        val orientation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            else -> return bmp
        }
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
        if (rotated !== bmp) bmp.recycle()
        return rotated
    }

    private fun decodeDownsampledFile(file: File, maxDimension: Int): Bitmap? {
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        val maxSide = max(bounds.outWidth, bounds.outHeight)
        while (maxSide / sampleSize > maxDimension) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    companion object {
        private const val MAX_SCAN_DECODE_DIM = 2400
        private const val MAX_OCR_DECODE_DIM = 2048
    }
}

private suspend fun <T> Task<T>.awaitScanResult(): T = suspendCancellableCoroutine { cont ->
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
