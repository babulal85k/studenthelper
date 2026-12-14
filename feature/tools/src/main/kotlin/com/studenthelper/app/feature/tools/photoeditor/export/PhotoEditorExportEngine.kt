package com.studenthelper.app.feature.tools.photoeditor.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.studenthelper.app.core.common.DefaultDispatcher
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.feature.tools.photoeditor.background.BackgroundAndOverlayEngine
import com.studenthelper.app.feature.tools.photoeditor.crop.BoundaryDetectionResult
import com.studenthelper.app.feature.tools.photoeditor.crop.CropAndBoundaryEngine
import com.studenthelper.app.feature.tools.photoeditor.data.ImportedImageSource
import com.studenthelper.app.feature.tools.photoeditor.data.SafeImageImportManager
import com.studenthelper.app.feature.tools.photoeditor.domain.DpiOperationMode
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorExportFormat
import com.studenthelper.app.feature.tools.photoeditor.domain.ExportHistoryRecord
import com.studenthelper.app.feature.tools.photoeditor.domain.PdfImageAlignment
import com.studenthelper.app.feature.tools.photoeditor.domain.PdfPageSizeOption
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoEditProject
import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import com.studenthelper.app.feature.tools.photoeditor.dpi.DpiDimensionCalculator
import com.studenthelper.app.feature.tools.photoeditor.filters.PhotoAdjustmentEngine
import com.studenthelper.app.feature.tools.photoeditor.perspective.PerspectiveTransformEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class EditorExportResult(
    val outputFile: File,
    val historyRecord: ExportHistoryRecord,
    val metTargetSize: Boolean,
    val validationErrors: List<String>,
    val warnings: List<String>
)

data class DecodedImageMetadata(
    val widthPx: Int,
    val heightPx: Int,
    val displayName: String
)

/**
 * Memory-safe, non-destructive rendering & export engine for StudentHelper Photo & Document Editor.
 *
 * Safety & Privacy guarantees:
 * - Never overwrites the original source file.
 * - Decodes large images with inSampleSize power-of-2 downsampling to prevent OOM.
 * - Writes exports to a private temp file first and atomically replaces the final destination.
 * - Cleans up abandoned temp files older than 2 hours.
 * - 100% local processing; never uploads personal photos or documents.
 */
@Singleton
class PhotoEditorExportEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    private val backgroundAndOverlayEngine: BackgroundAndOverlayEngine,
    private val imageImportManager: SafeImageImportManager
) {
    private val exportDir: File
        get() = File(context.filesDir, "photo_editor_exports").apply { mkdirs() }

    private val tempDir: File
        get() = File(context.cacheDir, "photo_editor_tmp").apply { mkdirs() }

    /**
     * Safely imports [uri] via ContentResolver into an app-private verified image file,
     * preserving full original quality for export while keeping the user's original untouched.
     */
    suspend fun importAndInspectImage(uri: Uri): ImportedImageSource =
        imageImportManager.importImage(uri)

    fun deleteSessionImport(uriString: String?) {
        imageImportManager.deleteImportFileIfTemporary(uriString)
    }

    fun cleanupStaleImports() {
        imageImportManager.cleanupStaleImports()
    }

    suspend fun inspectImageMetadata(uri: Uri): DecodedImageMetadata = withContext(ioDispatcher) {
        val imported = imageImportManager.importImage(uri)
        DecodedImageMetadata(
            widthPx = imported.widthPx,
            heightPx = imported.heightPx,
            displayName = imported.displayName
        )
    }

    suspend fun detectBoundaryForUri(uri: Uri, rotationDegrees: Int): BoundaryDetectionResult =
        withContext(defaultDispatcher) {
            val decoded = decodeMemorySafeWithExif(uri, maxDimension = 1024)
            var oriented = decoded
            try {
                oriented = PerspectiveTransformEngine.applyOrientationAndFlip(
                    source = decoded,
                    rotationDegrees = rotationDegrees,
                    flipHorizontal = false,
                    flipVertical = false
                )
                CropAndBoundaryEngine.detectDocumentBoundary(oriented)
            } finally {
                if (oriented !== decoded && !oriented.isRecycled) oriented.recycle()
                if (!decoded.isRecycled) decoded.recycle()
            }
        }

    /**
     * Renders a fast, memory-safe preview bitmap (max 1280 px) reflecting all non-destructive edits.
     * When [includeCropQuad] is false (while editing the 4-corner crop overlay), shows the uncropped
     * oriented image so the user can move handles freely across the full frame.
     */
    suspend fun renderPreviewBitmap(
        project: PhotoEditProject,
        includeCropQuad: Boolean,
        maxPreviewDim: Int = 1280
    ): Pair<Bitmap, List<String>> = withContext(defaultDispatcher) {
        val warnings = mutableListOf<String>()
        val sourceUri = Uri.parse(project.sourceUriString)
        val decoded = decodeMemorySafeWithExif(sourceUri, maxDimension = maxPreviewDim)
        renderPipeline(
            decodedSource = decoded,
            project = project,
            applyCropQuad = includeCropQuad,
            applyDpiResample = false,
            warnings = warnings
        ) to warnings
    }

    /**
     * Executes the full-quality export pipeline (JPEG / PNG / WebP / Multi-page PDF)
     * with atomic temporary-file commit and complete DPI/size validation.
     */
    suspend fun exportProject(
        project: PhotoEditProject,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): EditorExportResult = withContext(ioDispatcher) {
        cleanupAbandonedTempFiles()
        require(project.sourceUriString.isNotBlank()) { "No source image selected for export." }

        onProgress(0.10f, "Decoding image safely…")
        val sourceUri = Uri.parse(project.sourceUriString)
        val requestedMax = if (
            project.dpiSettings.operationMode == DpiOperationMode.RESAMPLE_PIXELS &&
            project.dpiSettings.useCustomOutputSize
        ) {
            max(project.dpiSettings.outputWidthPx, project.dpiSettings.outputHeightPx)
                .coerceIn(1024, MAX_EXPORT_DECODE_DIM)
        } else {
            MAX_EXPORT_DECODE_DIM
        }

        val decoded = decodeMemorySafeWithExif(sourceUri, maxDimension = requestedMax)
        coroutineContext.ensureActive()

        val warnings = mutableListOf<String>()
        onProgress(0.35f, "Applying crop, perspective, adjustments & layers…")
        val finalBitmap = withContext(defaultDispatcher) {
            renderPipeline(
                decodedSource = decoded,
                project = project,
                applyCropQuad = true,
                applyDpiResample = true,
                warnings = warnings
            )
        }

        try {
            coroutineContext.ensureActive()
            val dpiMetrics = DpiDimensionCalculator.evaluateOutputMetrics(
                sourceWidthPx = finalBitmap.width,
                sourceHeightPx = finalBitmap.height,
                settings = project.dpiSettings
            )
            dpiMetrics.upscaleWarning?.let { warnings.add(it) }

            val safePrefix = project.displayName
                .replace(Regex("[^a-zA-Z0-9_-]"), "_")
                .take(40)
                .ifBlank { "StudentHelper_Export" }
            val ext = project.exportSettings.format.extension
            val finalFileName = "${safePrefix}_${System.currentTimeMillis()}.$ext"
            val tempFile = File(tempDir, "tmp_$finalFileName")
            val finalFile = File(exportDir, finalFileName)

            onProgress(0.70f, "Optimizing file size & embedding ${dpiMetrics.dpi} DPI metadata…")

            val result = if (project.exportSettings.format == EditorExportFormat.PDF) {
                exportToPdfAtomic(
                    primaryBitmap = finalBitmap,
                    project = project,
                    dpi = dpiMetrics.dpi,
                    tempFile = tempFile,
                    finalFile = finalFile,
                    warnings = warnings
                )
            } else {
                val allowDownscaleFallback =
                    project.dpiSettings.operationMode == DpiOperationMode.METADATA_ONLY ||
                        !project.dpiSettings.useCustomOutputSize
                val optimized = FileSizeOptimizer.compressAndOptimize(
                    bitmap = finalBitmap,
                    settings = project.exportSettings,
                    dpi = dpiMetrics.dpi,
                    allowResolutionFallback = allowDownscaleFallback
                )
                warnings.addAll(optimized.warnings)

                FileOutputStream(tempFile).use { out ->
                    out.write(optimized.bytes)
                    out.fd.sync()
                }
                commitTempFileAtomically(tempFile, finalFile)

                val physWmm = DpiDimensionCalculator.pixelsToPhysical(
                    optimized.finalWidthPx,
                    dpiMetrics.dpi,
                    PhysicalUnit.MILLIMETRES
                )
                val physHmm = DpiDimensionCalculator.pixelsToPhysical(
                    optimized.finalHeightPx,
                    dpiMetrics.dpi,
                    PhysicalUnit.MILLIMETRES
                )

                val record = ExportHistoryRecord(
                    id = "exp_${System.currentTimeMillis()}",
                    fileName = finalFile.name,
                    filePath = finalFile.absolutePath,
                    format = project.exportSettings.format,
                    widthPx = optimized.finalWidthPx,
                    heightPx = optimized.finalHeightPx,
                    dpi = dpiMetrics.dpi,
                    dpiMode = project.dpiSettings.operationMode,
                    sizeBytes = finalFile.length(),
                    physicalWidthMm = physWmm,
                    physicalHeightMm = physHmm,
                    createdAtEpochMs = System.currentTimeMillis(),
                    warnings = warnings.distinct()
                )
                EditorExportResult(
                    outputFile = finalFile,
                    historyRecord = record,
                    metTargetSize = optimized.metTargetSize,
                    validationErrors = optimized.validationErrors,
                    warnings = warnings.distinct()
                )
            }

            onProgress(1.0f, "Export complete")
            result
        } finally {
            if (!finalBitmap.isRecycled) finalBitmap.recycle()
        }
    }

    /**
     * Renders the current edited [PhotoEditProject] into a lossless temporary PNG so it can be opened
     * directly in Passport Photo Print Studio without forcing the user to export and re-import.
     */
    suspend fun renderHandoffPngForPrintStudio(project: PhotoEditProject): File = withContext(defaultDispatcher) {
        val uri = Uri.parse(project.sourceUriString)
        val warnings = mutableListOf<String>()
        val sourceBitmap = withContext(ioDispatcher) {
            decodeMemorySafeWithExif(uri, MAX_EXPORT_DECODE_DIM)
        }
        val rendered = renderPipeline(
            decodedSource = sourceBitmap,
            project = project,
            applyCropQuad = true,
            applyDpiResample = true,
            warnings = warnings
        )
        if (rendered !== sourceBitmap && !sourceBitmap.isRecycled) sourceBitmap.recycle()

        val handoffDir = File(context.cacheDir, "print_handoff").apply { mkdirs() }
        val target = File(handoffDir, "edited_handoff_${System.currentTimeMillis()}.png")
        try {
            withContext(ioDispatcher) {
                FileOutputStream(target).use { out ->
                    rendered.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
            target
        } finally {
            if (!rendered.isRecycled) rendered.recycle()
        }
    }

    /**
     * Saves an exported image or PDF to device shared storage via MediaStore (scoped storage compliant).
     */
    suspend fun saveToDeviceMediaStore(
        file: File,
        format: EditorExportFormat
    ): Uri = withContext(ioDispatcher) {
        val resolver = context.contentResolver
        val isPdf = format == EditorExportFormat.PDF
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (isPdf) MediaStore.Downloads.EXTERNAL_CONTENT_URI
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, format.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val relativePath = if (isPdf) {
                    "${Environment.DIRECTORY_DOCUMENTS}/StudentHelper"
                } else {
                    "${Environment.DIRECTORY_PICTURES}/StudentHelper"
                }
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val destUri = resolver.insert(collection, values)
            ?: throw IllegalStateException("Unable to create MediaStore destination for ${file.name}")

        try {
            resolver.openOutputStream(destUri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            } ?: throw IllegalStateException("Unable to open MediaStore output stream.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                resolver.update(destUri, done, null, null)
            }
            destUri
        } catch (err: Exception) {
            resolver.delete(destUri, null, null)
            throw err
        }
    }

    suspend fun copyExportToSafUri(file: File, destinationUri: Uri) = withContext(ioDispatcher) {
        context.contentResolver.openOutputStream(destinationUri)?.use { out ->
            file.inputStream().use { input -> input.copyTo(out) }
        } ?: throw IllegalStateException("Unable to write to selected document URI.")
    }

    fun cleanupAbandonedTempFiles(maxAgeMs: Long = 2 * 60 * 60 * 1000L) {
        val now = System.currentTimeMillis()
        tempDir.listFiles()?.forEach { f ->
            if (f.isFile && now - f.lastModified() > maxAgeMs) {
                runCatching { f.delete() }
            }
        }
    }

    private suspend fun renderPipeline(
        decodedSource: Bitmap,
        project: PhotoEditProject,
        applyCropQuad: Boolean,
        applyDpiResample: Boolean,
        warnings: MutableList<String>
    ): Bitmap {
        var working = decodedSource
        var preBackgroundSnapshot: Bitmap? = null

        try {
            // 1. Rotate / Flip / 4-corner Perspective / Straighten
            val transformed = PerspectiveTransformEngine.applyAllTransforms(
                source = working,
                spec = project.crop,
                applyCropQuad = applyCropQuad
            )
            if (transformed !== working) {
                working.recycle()
                working = transformed
            }

            // Preserve clean subject snapshot if manual restore strokes exist
            if (project.brushStrokes.isNotEmpty()) {
                preBackgroundSnapshot = working.copy(Bitmap.Config.ARGB_8888, false)
            }

            // 2. On-device Background removal / replacement
            val bgApplied = backgroundAndOverlayEngine.applyBackground(
                source = working,
                settings = project.background,
                exportFormat = project.exportSettings.format,
                warnings = warnings
            )
            if (bgApplied !== working) {
                working.recycle()
                working = bgApplied
            }

            // 3. Non-destructive Photo & Document Adjustments + Filters
            val adjusted = PhotoAdjustmentEngine.applyAdjustments(working, project.adjustments)
            if (adjusted !== working) {
                working.recycle()
                working = adjusted
            }

            // 4. Manual Eraser / Restore / Annotation brush strokes
            if (project.brushStrokes.isNotEmpty()) {
                val brushed = backgroundAndOverlayEngine.applyBrushStrokes(
                    current = working,
                    originalSubject = preBackgroundSnapshot,
                    strokes = project.brushStrokes,
                    backgroundSettings = project.background,
                    exportFormat = project.exportSettings.format
                )
                if (brushed !== working) {
                    working.recycle()
                    working = brushed
                }
            }

            // 5. Non-destructive Vector Text & Annotation layers
            if (project.textLayers.isNotEmpty()) {
                val withText = backgroundAndOverlayEngine.renderTextLayers(working, project.textLayers)
                if (withText !== working) {
                    working.recycle()
                    working = withText
                }
            }

            // 6. Optional Resample (Operation B ONLY — Operation A preserves pixel dimensions!)
            if (applyDpiResample &&
                project.dpiSettings.operationMode == DpiOperationMode.RESAMPLE_PIXELS &&
                project.dpiSettings.useCustomOutputSize
            ) {
                val targetW = project.dpiSettings.outputWidthPx.coerceIn(
                    DpiDimensionCalculator.MIN_PIXEL_DIM,
                    DpiDimensionCalculator.MAX_PIXEL_DIM
                )
                val targetH = project.dpiSettings.outputHeightPx.coerceIn(
                    DpiDimensionCalculator.MIN_PIXEL_DIM,
                    DpiDimensionCalculator.MAX_PIXEL_DIM
                )
                if (working.width != targetW || working.height != targetH) {
                    val resampled = Bitmap.createScaledBitmap(working, targetW, targetH, true)
                    if (resampled !== working) {
                        working.recycle()
                        working = resampled
                    }
                }
            }

            return working
        } catch (err: Throwable) {
            if (!working.isRecycled) working.recycle()
            throw err
        } finally {
            preBackgroundSnapshot?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun exportToPdfAtomic(
        primaryBitmap: Bitmap,
        project: PhotoEditProject,
        dpi: Int,
        tempFile: File,
        finalFile: File,
        warnings: MutableList<String>
    ): EditorExportResult {
        PDFBoxResourceLoader.init(context)
        val settings = project.exportSettings
        val targetMaxBytes = settings.targetMaxBytes
        val initialQuality = (settings.jpegQuality / 100f).coerceIn(0.25f, 0.96f)

        val qualitySteps = if (targetMaxBytes != null) {
            listOf(initialQuality, 0.78f, 0.65f, 0.52f, 0.40f, 0.28f).distinct()
        } else {
            listOf(initialQuality)
        }

        for (q in qualitySteps) {
            writePdfDocument(primaryBitmap, project, dpi, q, tempFile)
            if (targetMaxBytes == null || tempFile.length() <= targetMaxBytes) {
                break
            }
        }

        commitTempFileAtomically(tempFile, finalFile)
        val finalSize = finalFile.length()
        val metTarget = targetMaxBytes == null || finalSize <= targetMaxBytes
        val validationErrors = mutableListOf<String>()
        if (!metTarget && targetMaxBytes != null) {
            val msg = "PDF size (${FileSizeOptimizer.formatSize(finalSize)}) exceeds target (${FileSizeOptimizer.formatSize(targetMaxBytes)}). Try lowering DPI or page count."
            warnings.add(msg)
            validationErrors.add(msg)
        }

        val physWmm = DpiDimensionCalculator.pixelsToPhysical(primaryBitmap.width, dpi, PhysicalUnit.MILLIMETRES)
        val physHmm = DpiDimensionCalculator.pixelsToPhysical(primaryBitmap.height, dpi, PhysicalUnit.MILLIMETRES)

        val record = ExportHistoryRecord(
            id = "exp_${System.currentTimeMillis()}",
            fileName = finalFile.name,
            filePath = finalFile.absolutePath,
            format = EditorExportFormat.PDF,
            widthPx = primaryBitmap.width,
            heightPx = primaryBitmap.height,
            dpi = dpi,
            dpiMode = project.dpiSettings.operationMode,
            sizeBytes = finalSize,
            physicalWidthMm = physWmm,
            physicalHeightMm = physHmm,
            createdAtEpochMs = System.currentTimeMillis(),
            warnings = warnings.distinct()
        )
        return EditorExportResult(
            outputFile = finalFile,
            historyRecord = record,
            metTargetSize = metTarget,
            validationErrors = validationErrors,
            warnings = warnings.distinct()
        )
    }

    private fun writePdfDocument(
        primaryBitmap: Bitmap,
        project: PhotoEditProject,
        dpi: Int,
        jpegQuality: Float,
        outputFile: File
    ) {
        val settings = project.exportSettings
        val marginPts = (settings.pdfMarginMm / 25.4f) * 72f

        PDDocument().use { document ->
            fun addBitmapPage(bmp: Bitmap) {
                val imgPrintW = (bmp.width.toFloat() / dpi.toFloat()) * 72f
                val imgPrintH = (bmp.height.toFloat() / dpi.toFloat()) * 72f

                val pageRect = when (settings.pdfPageSize) {
                    PdfPageSizeOption.FIT_IMAGE -> PDRectangle(
                        max(72f, imgPrintW + marginPts * 2f),
                        max(72f, imgPrintH + marginPts * 2f)
                    )
                    else -> PDRectangle(settings.pdfPageSize.widthPoints, settings.pdfPageSize.heightPoints)
                }

                val page = PDPage(pageRect)
                document.addPage(page)

                val availW = max(36f, pageRect.width - marginPts * 2f)
                val availH = max(36f, pageRect.height - marginPts * 2f)

                // Respect exact print dimensions if they fit inside margins, otherwise scale down to fit cleanly
                val drawW: Float
                val drawH: Float
                if (imgPrintW <= availW && imgPrintH <= availH) {
                    drawW = imgPrintW
                    drawH = imgPrintH
                } else {
                    val scale = min(availW / max(1f, imgPrintW), availH / max(1f, imgPrintH))
                    drawW = imgPrintW * scale
                    drawH = imgPrintH * scale
                }

                val (x, y) = when (settings.pdfAlignment) {
                    PdfImageAlignment.CENTER ->
                        ((pageRect.width - drawW) / 2f) to ((pageRect.height - drawH) / 2f)
                    PdfImageAlignment.TOP_LEFT ->
                        marginPts to (pageRect.height - marginPts - drawH)
                    PdfImageAlignment.TOP_CENTER ->
                        ((pageRect.width - drawW) / 2f) to (pageRect.height - marginPts - drawH)
                }

                val pdImage = JPEGFactory.createFromImage(document, bmp, jpegQuality)
                PDPageContentStream(document, page).use { stream ->
                    stream.drawImage(pdImage, x, y, drawW, drawH)
                }
            }

            addBitmapPage(primaryBitmap)

            // Optional additional images for multi-page PDF documents
            for (extraUriStr in settings.additionalPdfImageUris) {
                val extraBmp = runCatching {
                    decodeMemorySafeWithExif(Uri.parse(extraUriStr), maxDimension = 1800)
                }.getOrNull() ?: continue
                try {
                    addBitmapPage(extraBmp)
                } finally {
                    if (!extraBmp.isRecycled) extraBmp.recycle()
                }
            }

            document.save(outputFile)
        }
    }

    private fun commitTempFileAtomically(tempFile: File, finalFile: File) {
        if (finalFile.exists()) {
            finalFile.delete()
        }
        val renamed = tempFile.renameTo(finalFile)
        if (!renamed) {
            tempFile.copyTo(finalFile, overwrite = true)
            tempFile.delete()
        }
    }

    internal fun decodeMemorySafeWithExif(uri: Uri, maxDimension: Int): Bitmap =
        imageImportManager.decodeMemorySafeWithExif(uri, maxDimension)

    companion object {
        const val MAX_EXPORT_DECODE_DIM = 3600

        fun computePowerOfTwoSampleSize(srcW: Int, srcH: Int, maxDim: Int): Int =
            SafeImageImportManager.computePowerOfTwoSampleSize(srcW, srcH, maxDim)
    }
}
