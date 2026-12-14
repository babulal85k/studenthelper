package com.studenthelper.app.feature.tools.printstudio.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.studenthelper.app.core.common.DefaultDispatcher
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.feature.tools.photoeditor.data.ImportedImageSource
import com.studenthelper.app.feature.tools.photoeditor.data.SafeImageImportManager
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorExportFormat
import com.studenthelper.app.feature.tools.photoeditor.dpi.ImageDpiMetadataWriter
import com.studenthelper.app.feature.tools.photoeditor.export.PhotoEditorExportEngine
import com.studenthelper.app.feature.tools.printstudio.domain.CuttingGuideSettings
import com.studenthelper.app.feature.tools.printstudio.domain.PrintColorMode
import com.studenthelper.app.feature.tools.printstudio.domain.PrintExportFormat
import com.studenthelper.app.feature.tools.printstudio.domain.PrintPhotoObject
import com.studenthelper.app.feature.tools.printstudio.domain.PrintProject
import com.studenthelper.app.feature.tools.printstudio.engine.PrintLayoutEngine
import com.studenthelper.app.feature.tools.printstudio.engine.PrintResolutionCalculator
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.util.Matrix as PdfMatrix
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PrintExportResult(
    val outputFile: File,
    val format: PrintExportFormat,
    val widthMm: Double,
    val heightMm: Double,
    val dpi: Int,
    val pixelWidth: Int,
    val pixelHeight: Int,
    val sizeBytes: Long,
    val warnings: List<String>
)

/**
 * Exact-physical-dimension renderer and exporter for Passport Photo Print Studio.
 * - PDF exports preserve exact physical page dimensions in PDF points (1/72 in) without ever silently
 *   rescaling to A4, embedding each photo with high-quality resampling and crisp vector cutting guides.
 * - JPEG/PNG exports render at exact physical pixel size for the selected DPI and embed real
 *   JFIF APP0 / PNG pHYs DPI metadata.
 * - Original source images are never overwritten; exports use atomic temporary files.
 */
@Singleton
class PrintSheetExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    private val imageImportManager: SafeImageImportManager
) {
    private val exportDir: File
        get() = File(context.filesDir, "print_studio_exports").apply { mkdirs() }

    private val tempDir: File
        get() = File(context.cacheDir, "print_studio_tmp").apply { mkdirs() }

    /**
     * Loads a memory-safe thumbnail map for interactive canvas preview rendering.
     */
    suspend fun loadThumbnailsForUris(
        uris: Collection<String>,
        maxEdgePx: Int = 512
    ): Map<String, Bitmap> = withContext(ioDispatcher) {
        val unique = uris.filter { it.isNotBlank() }.distinct()
        val result = LinkedHashMap<String, Bitmap>(unique.size)
        for (uriStr in unique) {
            coroutineContext.ensureActive()
            runCatching {
                decodeBitmapMemorySafe(Uri.parse(uriStr), maxEdgePx)
            }.getOrNull()?.let { bmp ->
                result[uriStr] = bmp
            }
        }
        result
    }

    /**
     * Safely copies an incoming photo URI into app-private cache and verifies EXIF dimensions.
     */
    suspend fun importSafePhoto(uri: Uri): ImportedImageSource =
        imageImportManager.importImage(uri)

    /**
     * Inspects an image's EXIF-corrected pixel dimensions without decoding full pixels into RAM.
     */
    suspend fun inspectImageDimensions(uri: Uri): Pair<Int, Int> {
        val imported = imageImportManager.importImage(uri)
        return imported.widthPx to imported.heightPx
    }

    /**
     * Exports [project] to PDF, JPEG, or PNG using exact physical dimensions.
     */
    suspend fun exportSheet(
        project: PrintProject,
        overrideFormat: PrintExportFormat? = null,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PrintExportResult = withContext(defaultDispatcher) {
        val format = overrideFormat ?: project.exportConfig.format
        val warnings = mutableListOf<String>()
        val resolution = PrintResolutionCalculator.evaluateSheet(project.paper, project.dpi, project.photos)
        warnings.addAll(resolution.warnings)

        val validation = PrintLayoutEngine.validateLayout(project)
        if (validation.overlappingPairs.isNotEmpty()) {
            warnings.add("${validation.overlappingPairs.size} overlapping photo pair(s) detected on sheet.")
        }
        if (validation.outOfPrintableAreaIds.isNotEmpty()) {
            warnings.add("${validation.outOfPrintableAreaIds.size} photo(s) extend outside the printable margin area.")
        }

        val safeName = project.name.trim()
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "Passport_Sheet" }
        val finalFile = File(exportDir, "${safeName}_${System.currentTimeMillis()}.${format.extension}")
        val tempFile = File(tempDir, "tmp_${System.nanoTime()}.${format.extension}")

        try {
            onProgress(0.15f, "Preparing print sheet...")
            when (format) {
                PrintExportFormat.PDF -> {
                    writeExactPhysicalPdf(
                        project = project,
                        targetFile = tempFile,
                        onProgress = onProgress
                    )
                    commitAtomically(tempFile, finalFile)
                    onProgress(1f, "PDF ready")
                    PrintExportResult(
                        outputFile = finalFile,
                        format = format,
                        widthMm = resolution.paperWidthMm,
                        heightMm = resolution.paperHeightMm,
                        dpi = project.dpi,
                        pixelWidth = resolution.sheetWidthPx,
                        pixelHeight = resolution.sheetHeightPx,
                        sizeBytes = finalFile.length(),
                        warnings = warnings.distinct()
                    )
                }

                PrintExportFormat.JPEG, PrintExportFormat.PNG -> {
                    val rendered = renderRasterSheet(
                        project = project,
                        warnings = warnings,
                        onProgress = onProgress
                    )
                    try {
                        onProgress(0.8f, "Encoding ${format.label} with ${project.dpi} DPI metadata...")
                        val rawBytes = ByteArrayOutputStream().use { out ->
                            val compressFmt = if (format == PrintExportFormat.PNG) {
                                Bitmap.CompressFormat.PNG
                            } else {
                                Bitmap.CompressFormat.JPEG
                            }
                            val quality = if (format == PrintExportFormat.PNG) 100 else project.exportConfig.jpegQuality.coerceIn(60, 100)
                            rendered.compress(compressFmt, quality, out)
                            out.toByteArray()
                        }
                        val editorFmt = if (format == PrintExportFormat.PNG) EditorExportFormat.PNG else EditorExportFormat.JPEG
                        val withDpi = ImageDpiMetadataWriter.embedDpiMetadata(rawBytes, editorFmt, project.dpi)
                        withContext(ioDispatcher) {
                            FileOutputStream(tempFile).use { it.write(withDpi) }
                            commitAtomically(tempFile, finalFile)
                        }
                        onProgress(1f, "${format.label} ready")
                        PrintExportResult(
                            outputFile = finalFile,
                            format = format,
                            widthMm = resolution.paperWidthMm,
                            heightMm = resolution.paperHeightMm,
                            dpi = project.dpi,
                            pixelWidth = rendered.width,
                            pixelHeight = rendered.height,
                            sizeBytes = finalFile.length(),
                            warnings = warnings.distinct()
                        )
                    } finally {
                        rendered.recycle()
                    }
                }
            }
        } finally {
            if (tempFile.exists()) tempFile.delete()
        }
    }

    /**
     * Generates a temporary exact-size PDF specifically for Android Print Framework streaming.
     */
    suspend fun generatePrintPdfTempFile(project: PrintProject): File = withContext(defaultDispatcher) {
        val tempPdf = File(tempDir, "print_job_${System.currentTimeMillis()}.pdf")
        writeExactPhysicalPdf(project = project, targetFile = tempPdf)
        tempPdf
    }

    suspend fun saveToDeviceMediaStore(file: File, format: PrintExportFormat): Uri = withContext(ioDispatcher) {
        val resolver = context.contentResolver
        val isPdf = format == PrintExportFormat.PDF
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (isPdf) MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            if (isPdf) MediaStore.Files.getContentUri("external")
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, format.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val relDir = if (isPdf) {
                    "${Environment.DIRECTORY_DOWNLOADS}/StudentHelper/PrintStudio"
                } else {
                    "${Environment.DIRECTORY_PICTURES}/StudentHelper/PrintStudio"
                }
                put(MediaStore.MediaColumns.RELATIVE_PATH, relDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(collection, values)
            ?: error("Unable to create MediaStore destination")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            } ?: error("Unable to open output stream for MediaStore")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            uri
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    fun cleanupTempFiles(maxAgeMs: Long = 60L * 60L * 1000L) {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        tempDir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) file.delete()
        }
    }

    /**
     * Creates a vector-backed exact-physical-dimension PDF using PDFBox.
     * Each photo is resampled to exact pixel dimensions for [PrintProject.dpi] and placed
     * at its exact physical millimetre coordinates converted to PDF points (72 pt/in).
     */
    private suspend fun writeExactPhysicalPdf(
        project: PrintProject,
        targetFile: File,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PDFBoxResourceLoader.init(context)
        val widthMm = project.paper.effectiveWidthMm
        val heightMm = project.paper.effectiveHeightMm
        val pageWidthPt = PrintResolutionCalculator.mmToPdfPoints(widthMm)
        val pageHeightPt = PrintResolutionCalculator.mmToPdfPoints(heightMm)

        val doc = PDDocument()
        try {
            val page = PDPage(PDRectangle(pageWidthPt, pageHeightPt))
            doc.addPage(page)

            // Decode each distinct source image once at sufficient resolution for the largest placed instance
            val maxRequiredPxByUri = mutableMapOf<String, Int>()
            project.photos.forEach { photo ->
                val reqW = PrintResolutionCalculator.mmToPixels(photo.widthMm, project.dpi)
                val reqH = PrintResolutionCalculator.mmToPixels(photo.heightMm, project.dpi)
                val maxSide = max(reqW, reqH).coerceIn(256, MAX_SINGLE_PHOTO_DIM_PX)
                val existing = maxRequiredPxByUri[photo.sourceUriString] ?: 0
                if (maxSide > existing) maxRequiredPxByUri[photo.sourceUriString] = maxSide
            }

            val cachedSources = LinkedHashMap<String, Bitmap>()
            try {
                maxRequiredPxByUri.entries.forEachIndexed { index, (uriStr, maxSide) ->
                    coroutineContext.ensureActive()
                    onProgress(
                        0.20f + 0.25f * (index.toFloat() / max(1, maxRequiredPxByUri.size)),
                        "Loading source photo ${index + 1}/${maxRequiredPxByUri.size}..."
                    )
                    val decoded = withContext(ioDispatcher) {
                        decodeBitmapMemorySafe(Uri.parse(uriStr), maxSide)
                    }
                    if (decoded != null) {
                        cachedSources[uriStr] = if (project.exportConfig.colorMode == PrintColorMode.MONOCHROME) {
                            toGrayscaleBitmap(decoded).also { decoded.recycle() }
                        } else {
                            decoded
                        }
                    }
                }

                PDPageContentStream(doc, page).use { stream ->
                    // Paint sheet background color if not pure white
                    val bg = project.paper.backgroundArgb.toInt()
                    val r = Color.red(bg) / 255f
                    val g = Color.green(bg) / 255f
                    val b = Color.blue(bg) / 255f
                    stream.setNonStrokingColor(r, g, b)
                    stream.addRect(0f, 0f, pageWidthPt, pageHeightPt)
                    stream.fill()

                    val sortedPhotos = project.photos.sortedBy { it.zIndex }
                    sortedPhotos.forEachIndexed { idx, photo ->
                        coroutineContext.ensureActive()
                        onProgress(
                            0.45f + 0.40f * (idx.toFloat() / max(1, sortedPhotos.size)),
                            "Placing photo ${idx + 1}/${sortedPhotos.size}..."
                        )
                        val srcBmp = cachedSources[photo.sourceUriString] ?: return@forEachIndexed
                        val targetWpx = PrintResolutionCalculator.mmToPixels(photo.widthMm, project.dpi)
                            .coerceIn(16, MAX_SINGLE_PHOTO_DIM_PX)
                        val targetHpx = PrintResolutionCalculator.mmToPixels(photo.heightMm, project.dpi)
                            .coerceIn(16, MAX_SINGLE_PHOTO_DIM_PX)

                        val resampled = resamplePhotoCenterCrop(srcBmp, targetWpx, targetHpx)
                        try {
                            val pdImage = if (project.exportConfig.jpegQuality >= 98) {
                                LosslessFactory.createFromImage(doc, resampled)
                            } else {
                                JPEGFactory.createFromImage(
                                    doc,
                                    resampled,
                                    (project.exportConfig.jpegQuality / 100f).coerceIn(0.75f, 0.98f)
                                )
                            }

                            val wPt = PrintResolutionCalculator.mmToPdfPoints(photo.widthMm)
                            val hPt = PrintResolutionCalculator.mmToPdfPoints(photo.heightMm)
                            val cxPt = PrintResolutionCalculator.mmToPdfPoints(photo.centerXMm)
                            // PDF Y-axis originates at bottom-left, while sheet Y originates at top-left
                            val cyPt = pageHeightPt - PrintResolutionCalculator.mmToPdfPoints(photo.centerYMm)

                            stream.saveGraphicsState()
                            val translateToCenter = PdfMatrix.getTranslateInstance(cxPt, cyPt)
                            stream.transform(translateToCenter)
                            if (photo.rotationDegrees != 0f) {
                                // Clockwise rotation on screen corresponds to negative radians in PDF space
                                val rot = PdfMatrix.getRotateInstance(
                                    Math.toRadians(-photo.rotationDegrees.toDouble()),
                                    0f,
                                    0f
                                )
                                stream.transform(rot)
                            }
                            stream.drawImage(pdImage, -wPt / 2f, -hPt / 2f, wPt, hPt)
                            stream.restoreGraphicsState()
                        } finally {
                            if (resampled !== srcBmp) resampled.recycle()
                        }
                    }

                    // Draw crisp vector cutting guides strictly outside photo interiors
                    if (project.cuttingGuides.enabled) {
                        onProgress(0.88f, "Drawing vector cutting guides...")
                        drawPdfCuttingGuides(
                            stream = stream,
                            project = project,
                            pageWidthPt = pageWidthPt,
                            pageHeightPt = pageHeightPt
                        )
                    }
                }
            } finally {
                cachedSources.values.forEach { if (!it.isRecycled) it.recycle() }
            }

            onProgress(0.95f, "Writing PDF file...")
            withContext(ioDispatcher) {
                doc.save(targetFile)
            }
        } finally {
            doc.close()
        }
    }

    private fun drawPdfCuttingGuides(
        stream: PDPageContentStream,
        project: PrintProject,
        pageWidthPt: Float,
        pageHeightPt: Float
    ) {
        val guides: CuttingGuideSettings = project.cuttingGuides
        val guideColor = guides.guideColorArgb.toInt()
        val r = Color.red(guideColor) / 255f
        val g = Color.green(guideColor) / 255f
        val b = Color.blue(guideColor) / 255f

        val strokePt = 0.5f
        stream.setStrokingColor(r, g, b)
        stream.setLineWidth(strokePt)

        val photos = project.photos
        val marginOffsetMm = guides.cuttingMarginMm.coerceAtLeast(0.0)

        // 1. Optional sheet center alignment guides (drawn in outer margins so they never overlap photos)
        if (guides.showCenterAlignmentGuides) {
            val midX = pageWidthPt / 2f
            val midY = pageHeightPt / 2f
            val tickLen = PrintResolutionCalculator.mmToPdfPoints(4.0)
            stream.setLineDashPattern(floatArrayOf(2f, 2f), 0f)
            // Top & bottom center ticks
            stream.moveTo(midX, pageHeightPt)
            stream.lineTo(midX, pageHeightPt - tickLen)
            stream.moveTo(midX, 0f)
            stream.lineTo(midX, tickLen)
            // Left & right center ticks
            stream.moveTo(0f, midY)
            stream.lineTo(tickLen, midY)
            stream.moveTo(pageWidthPt, midY)
            stream.lineTo(pageWidthPt - tickLen, midY)
            stream.stroke()
            stream.setLineDashPattern(floatArrayOf(), 0f)
        }

        val halfStrokeMm = PrintResolutionCalculator.pdfPointsToMm(strokePt / 2f)

        photos.forEach { photo ->
            val rect = photo.boundingRectMm()
            val cutLeftMm = rect.leftMm - marginOffsetMm
            val cutTopMm = rect.topMm - marginOffsetMm
            val cutRightMm = rect.rightMm + marginOffsetMm
            val cutBottomMm = rect.bottomMm + marginOffsetMm

            // 2. Thin outer border strictly outside photo pixels (omitted in borderless photo layout)
            if (guides.showThinBorder && !guides.borderlessPhotoLayout) {
                val lPt = PrintResolutionCalculator.mmToPdfPoints(cutLeftMm - halfStrokeMm)
                val rPt = PrintResolutionCalculator.mmToPdfPoints(cutRightMm + halfStrokeMm)
                val tPt = pageHeightPt - PrintResolutionCalculator.mmToPdfPoints(cutTopMm - halfStrokeMm)
                val bPt = pageHeightPt - PrintResolutionCalculator.mmToPdfPoints(cutBottomMm + halfStrokeMm)
                stream.setLineDashPattern(floatArrayOf(), 0f)
                stream.addRect(lPt, bPt, rPt - lPt, tPt - bPt)
                stream.stroke()
            }

            // 3. Dashed cutting lines placed strictly around the cut perimeter (outside photo interior)
            if (guides.showDashedCuttingLines) {
                val offset = if (guides.borderlessPhotoLayout) 0.35 else 0.15
                val lPt = PrintResolutionCalculator.mmToPdfPoints(cutLeftMm - offset)
                val rPt = PrintResolutionCalculator.mmToPdfPoints(cutRightMm + offset)
                val tPt = pageHeightPt - PrintResolutionCalculator.mmToPdfPoints(cutTopMm - offset)
                val bPt = pageHeightPt - PrintResolutionCalculator.mmToPdfPoints(cutBottomMm + offset)
                stream.setLineDashPattern(floatArrayOf(3f, 2f), 0f)
                stream.addRect(lPt, bPt, rPt - lPt, tPt - bPt)
                stream.stroke()
                stream.setLineDashPattern(floatArrayOf(), 0f)
            }

            // 4. Corner crop marks placed strictly in the gaps outside the photo boundary
            if (guides.showCropMarks) {
                val gapMm = 0.7
                val markLenMm = min(2.5, max(1.2, min(project.horizontalSpacingMm, project.verticalSpacingMm) * 0.75))
                val lPt = PrintResolutionCalculator.mmToPdfPoints(cutLeftMm)
                val rPt = PrintResolutionCalculator.mmToPdfPoints(cutRightMm)
                val tPt = pageHeightPt - PrintResolutionCalculator.mmToPdfPoints(cutTopMm)
                val bPt = pageHeightPt - PrintResolutionCalculator.mmToPdfPoints(cutBottomMm)
                val gapPt = PrintResolutionCalculator.mmToPdfPoints(gapMm)
                val lenPt = PrintResolutionCalculator.mmToPdfPoints(markLenMm)

                stream.setLineDashPattern(floatArrayOf(), 0f)
                // Top-left corner marks (extending left & up, away from photo)
                stream.moveTo(lPt - gapPt, tPt)
                stream.lineTo((lPt - gapPt - lenPt).coerceAtLeast(0f), tPt)
                stream.moveTo(lPt, tPt + gapPt)
                stream.lineTo(lPt, (tPt + gapPt + lenPt).coerceAtMost(pageHeightPt))

                // Top-right corner marks (extending right & up)
                stream.moveTo(rPt + gapPt, tPt)
                stream.lineTo((rPt + gapPt + lenPt).coerceAtMost(pageWidthPt), tPt)
                stream.moveTo(rPt, tPt + gapPt)
                stream.lineTo(rPt, (tPt + gapPt + lenPt).coerceAtMost(pageHeightPt))

                // Bottom-left corner marks (extending left & down)
                stream.moveTo(lPt - gapPt, bPt)
                stream.lineTo((lPt - gapPt - lenPt).coerceAtLeast(0f), bPt)
                stream.moveTo(lPt, bPt - gapPt)
                stream.lineTo(lPt, (bPt - gapPt - lenPt).coerceAtLeast(0f))

                // Bottom-right corner marks (extending right & down)
                stream.moveTo(rPt + gapPt, bPt)
                stream.lineTo((rPt + gapPt + lenPt).coerceAtMost(pageWidthPt), bPt)
                stream.moveTo(rPt, bPt - gapPt)
                stream.lineTo(rPt, (bPt - gapPt - lenPt).coerceAtLeast(0f))
                stream.stroke()
            }
        }
    }

    /**
     * Renders a raster high-resolution bitmap sheet for JPEG/PNG export.
     */
    private suspend fun renderRasterSheet(
        project: PrintProject,
        warnings: MutableList<String>,
        onProgress: (Float, String) -> Unit
    ): Bitmap {
        val requestedW = PrintResolutionCalculator.mmToPixels(project.paper.effectiveWidthMm, project.dpi)
        val requestedH = PrintResolutionCalculator.mmToPixels(project.paper.effectiveHeightMm, project.dpi)
        val maxRequested = max(requestedW, requestedH)

        val scaleFactor = if (maxRequested > MAX_RASTER_SHEET_DIM_PX) {
            warnings.add(
                "Raster sheet (${requestedW}×${requestedH} px) exceeded safe memory ceiling ($MAX_RASTER_SHEET_DIM_PX px) and was capped cleanly. Use PDF export for full resolution on large sheets like A3 at 600 DPI."
            )
            MAX_RASTER_SHEET_DIM_PX.toDouble() / maxRequested.toDouble()
        } else {
            1.0
        }

        val sheetW = max(1, (requestedW * scaleFactor).roundToInt())
        val sheetH = max(1, (requestedH * scaleFactor).roundToInt())
        val pxPerMmX = sheetW.toDouble() / project.paper.effectiveWidthMm
        val pxPerMmY = sheetH.toDouble() / project.paper.effectiveHeightMm

        val sheetBmp = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheetBmp)
        canvas.drawColor(project.paper.backgroundArgb.toInt())

        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (project.exportConfig.colorMode == PrintColorMode.MONOCHROME) {
            val grayMatrix = ColorMatrix().apply { setSaturation(0f) }
            bitmapPaint.colorFilter = ColorMatrixColorFilter(grayMatrix)
        }

        val cachedSources = LinkedHashMap<String, Bitmap>()
        try {
            val distinctUris = project.photos.map { it.sourceUriString }.distinct()
            distinctUris.forEachIndexed { idx, uriStr ->
                coroutineContext.ensureActive()
                onProgress(0.20f + 0.30f * (idx.toFloat() / max(1, distinctUris.size)), "Loading photos...")
                val decoded = withContext(ioDispatcher) {
                    decodeBitmapMemorySafe(Uri.parse(uriStr), MAX_SINGLE_PHOTO_DIM_PX)
                }
                if (decoded != null) cachedSources[uriStr] = decoded
            }

            val sortedPhotos = project.photos.sortedBy { it.zIndex }
            sortedPhotos.forEachIndexed { idx, photo ->
                coroutineContext.ensureActive()
                onProgress(0.50f + 0.25f * (idx.toFloat() / max(1, sortedPhotos.size)), "Composing sheet...")
                val src = cachedSources[photo.sourceUriString] ?: return@forEachIndexed
                val wPx = max(1, (photo.widthMm * pxPerMmX).roundToInt())
                val hPx = max(1, (photo.heightMm * pxPerMmY).roundToInt())
                val cxPx = (photo.centerXMm * pxPerMmX).toFloat()
                val cyPx = (photo.centerYMm * pxPerMmY).toFloat()

                val resampled = resamplePhotoCenterCrop(src, wPx, hPx)
                try {
                    canvas.save()
                    canvas.translate(cxPx, cyPx)
                    if (photo.rotationDegrees != 0f) {
                        canvas.rotate(photo.rotationDegrees)
                    }
                    val destRect = RectF(-wPx / 2f, -hPx / 2f, wPx / 2f, hPx / 2f)
                    canvas.drawBitmap(resampled, null, destRect, bitmapPaint)
                    canvas.restore()
                } finally {
                    if (resampled !== src) resampled.recycle()
                }
            }

            if (project.cuttingGuides.enabled) {
                drawRasterCuttingGuides(
                    canvas = canvas,
                    project = project,
                    pxPerMmX = pxPerMmX.toFloat(),
                    pxPerMmY = pxPerMmY.toFloat(),
                    sheetW = sheetW.toFloat(),
                    sheetH = sheetH.toFloat()
                )
            }
        } finally {
            cachedSources.values.forEach { if (!it.isRecycled) it.recycle() }
        }

        return sheetBmp
    }

    private fun drawRasterCuttingGuides(
        canvas: Canvas,
        project: PrintProject,
        pxPerMmX: Float,
        pxPerMmY: Float,
        sheetW: Float,
        sheetH: Float
    ) {
        val guides = project.cuttingGuides
        val strokePx = max(1f, 0.2f * pxPerMmX)
        val solidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = guides.guideColorArgb.toInt()
            style = Paint.Style.STROKE
            strokeWidth = strokePx
        }
        val dashedPaint = Paint(solidPaint).apply {
            pathEffect = DashPathEffect(floatArrayOf(strokePx * 6f, strokePx * 4f), 0f)
        }

        if (guides.showCenterAlignmentGuides) {
            val tick = 4f * pxPerMmX
            canvas.drawLine(sheetW / 2f, 0f, sheetW / 2f, tick, dashedPaint)
            canvas.drawLine(sheetW / 2f, sheetH - tick, sheetW / 2f, sheetH, dashedPaint)
            canvas.drawLine(0f, sheetH / 2f, tick, sheetH / 2f, dashedPaint)
            canvas.drawLine(sheetW - tick, sheetH / 2f, sheetW, sheetH / 2f, dashedPaint)
        }

        val cutMargin = guides.cuttingMarginMm.coerceAtLeast(0.0)
        val halfStrokeMm = (strokePx / 2f) / pxPerMmX

        project.photos.forEach { photo ->
            val rect = photo.boundingRectMm()
            val cutLeft = (rect.leftMm - cutMargin).toFloat()
            val cutTop = (rect.topMm - cutMargin).toFloat()
            val cutRight = (rect.rightMm + cutMargin).toFloat()
            val cutBottom = (rect.bottomMm + cutMargin).toFloat()

            if (guides.showThinBorder && !guides.borderlessPhotoLayout) {
                canvas.drawRect(
                    (cutLeft - halfStrokeMm) * pxPerMmX,
                    (cutTop - halfStrokeMm) * pxPerMmY,
                    (cutRight + halfStrokeMm) * pxPerMmX,
                    (cutBottom + halfStrokeMm) * pxPerMmY,
                    solidPaint
                )
            }

            if (guides.showDashedCuttingLines) {
                val off = if (guides.borderlessPhotoLayout) 0.35f else 0.15f
                canvas.drawRect(
                    (cutLeft - off) * pxPerMmX,
                    (cutTop - off) * pxPerMmY,
                    (cutRight + off) * pxPerMmX,
                    (cutBottom + off) * pxPerMmY,
                    dashedPaint
                )
            }

            if (guides.showCropMarks) {
                val gapX = 0.7f * pxPerMmX
                val gapY = 0.7f * pxPerMmY
                val markMm = min(2.5, max(1.2, min(project.horizontalSpacingMm, project.verticalSpacingMm) * 0.75)).toFloat()
                val lenX = markMm * pxPerMmX
                val lenY = markMm * pxPerMmY

                val l = cutLeft * pxPerMmX
                val t = cutTop * pxPerMmY
                val r = cutRight * pxPerMmX
                val b = cutBottom * pxPerMmY

                // Top-left
                canvas.drawLine(l - gapX, t, (l - gapX - lenX).coerceAtLeast(0f), t, solidPaint)
                canvas.drawLine(l, t - gapY, l, (t - gapY - lenY).coerceAtLeast(0f), solidPaint)
                // Top-right
                canvas.drawLine(r + gapX, t, (r + gapX + lenX).coerceAtMost(sheetW), t, solidPaint)
                canvas.drawLine(r, t - gapY, r, (t - gapY - lenY).coerceAtLeast(0f), solidPaint)
                // Bottom-left
                canvas.drawLine(l - gapX, b, (l - gapX - lenX).coerceAtLeast(0f), b, solidPaint)
                canvas.drawLine(l, b + gapY, l, (b + gapY + lenY).coerceAtMost(sheetH), solidPaint)
                // Bottom-right
                canvas.drawLine(r + gapX, b, (r + gapX + lenX).coerceAtMost(sheetW), b, solidPaint)
                canvas.drawLine(r, b + gapY, r, (b + gapY + lenY).coerceAtMost(sheetH), solidPaint)
            }
        }
    }

    /**
     * High-quality center-cropped resampling to preserve photo aspect ratio without stretching.
     */
    private fun resamplePhotoCenterCrop(source: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val safeW = max(1, targetW)
        val safeH = max(1, targetH)
        val srcRatio = source.width.toFloat() / source.height.toFloat()
        val dstRatio = safeW.toFloat() / safeH.toFloat()

        val cropRect = if (srcRatio > dstRatio) {
            val cropW = (source.height * dstRatio).roundToInt().coerceIn(1, source.width)
            val left = (source.width - cropW) / 2
            android.graphics.Rect(left, 0, left + cropW, source.height)
        } else {
            val cropH = (source.width / dstRatio).roundToInt().coerceIn(1, source.height)
            val top = (source.height - cropH) / 2
            android.graphics.Rect(0, top, source.width, top + cropH)
        }

        val out = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, cropRect, RectF(0f, 0f, safeW.toFloat(), safeH.toFloat()), paint)
        return out
    }

    private fun toGrayscaleBitmap(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    private fun decodeBitmapMemorySafe(uri: Uri, maxDimPx: Int): Bitmap? =
        runCatching { imageImportManager.decodeMemorySafeWithExif(uri, maxDimPx) }.getOrNull()

    private fun commitAtomically(tempFile: File, targetFile: File) {
        if (targetFile.exists()) targetFile.delete()
        if (!tempFile.renameTo(targetFile)) {
            tempFile.copyTo(targetFile, overwrite = true)
            tempFile.delete()
        }
    }

    companion object {
        const val MAX_SINGLE_PHOTO_DIM_PX = 2400
        const val MAX_RASTER_SHEET_DIM_PX = 5400
    }
}
