package com.studenthelper.app.feature.tools.pdf

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.studenthelper.app.core.common.IoDispatcher
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.multipdf.LayerUtility
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.util.Matrix
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

@Singleton
class PdfWorkstationEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val exportsDir: File
        get() = File(context.filesDir, "pdf_exports").apply { mkdirs() }

    private val workingDir: File
        get() = File(context.cacheDir, "pdf_working").apply { mkdirs() }

    private fun ensureInitialized() {
        PDFBoxResourceLoader.init(context)
    }

    suspend fun inspectPdf(sourceUri: Uri): PdfDocumentInfo = withContext(ioDispatcher) {
        ensureInitialized()
        val displayName = resolveDisplayName(sourceUri) ?: "document.pdf"
        val workingFile = copyUriToWorkingFile(sourceUri, "inspect_${System.currentTimeMillis()}.pdf")

        validatePdfSafety(workingFile)

        val pageCount = PDDocument.load(workingFile).use { doc ->
            doc.numberOfPages
        }
        PdfDocumentInfo(
            displayName = displayName,
            pageCount = pageCount,
            sizeBytes = workingFile.length(),
            workingCopyFile = workingFile
        )
    }

    suspend fun renderPreviewBitmaps(
        pdfFile: File,
        maxPages: Int = 12,
        targetWidthPx: Int = 420
    ): List<Bitmap> = withContext(ioDispatcher) {
        validatePdfSafety(pdfFile)
        val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val count = min(renderer.pageCount, maxPages)
                val bitmaps = ArrayList<Bitmap>(count)
                for (i in 0 until count) {
                    renderer.openPage(i).use { page ->
                        val ratio = page.height.toFloat() / max(1, page.width)
                        val w = targetWidthPx.coerceIn(120, 1200)
                        val h = max(120, (w * ratio).toInt()).coerceAtMost(1800)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmaps += bmp
                    }
                }
                bitmaps
            }
        }
    }

    suspend fun imagesToPdf(
        imageUris: List<Uri>,
        pageSize: PdfPageSizePreset = PdfPageSizePreset.A4,
        outputName: String = "StudentHelper_Images_${System.currentTimeMillis()}.pdf",
        targetMaxBytes: Long? = null
    ): PdfOperationResult = withContext(ioDispatcher) {
        require(imageUris.isNotEmpty()) { "Select at least one JPG or PNG image." }
        ensureInitialized()

        val outFile = File(exportsDir, ensurePdfExtension(outputName))
        if (targetMaxBytes == null || targetMaxBytes <= 0L) {
            writeImagesToPdf(imageUris, pageSize, outFile, jpegQuality = 0.90f, maxDim = 2000, forceJpeg = false)
        } else {
            val profiles = listOf(
                0.85f to 1800,
                0.70f to 1500,
                0.55f to 1250,
                0.42f to 1024,
                0.30f to 840,
                0.20f to 680
            )
            for ((quality, maxDim) in profiles) {
                writeImagesToPdf(imageUris, pageSize, outFile, jpegQuality = quality, maxDim = maxDim, forceJpeg = true)
                if (outFile.length() <= targetMaxBytes) break
            }
        }

        val targetNote = if (targetMaxBytes != null && targetMaxBytes > 0L) {
            if (outFile.length() <= targetMaxBytes) {
                " — meets target ${formatSize(targetMaxBytes)}"
            } else {
                " — minimum achieved (target was ${formatSize(targetMaxBytes)})"
            }
        } else ""

        PdfOperationResult(
            operationLabel = "Images to PDF",
            outputFiles = listOf(outFile),
            summary = "Created ${outFile.name} (${imageUris.size} page(s), ${formatSize(outFile.length())}$targetNote)."
        )
    }

    private fun writeImagesToPdf(
        imageUris: List<Uri>,
        pageSize: PdfPageSizePreset,
        outFile: File,
        jpegQuality: Float,
        maxDim: Int,
        forceJpeg: Boolean
    ) {
        PDDocument().use { document ->
            imageUris.forEach { uri ->
                val bmp = decodeSafeBitmap(uri, maxDim = maxDim)
                try {
                    val rect = pageSize.rectangle
                    val page = PDPage(rect)
                    document.addPage(page)

                    val pdImage = if (!forceJpeg && bmp.hasAlpha()) {
                        LosslessFactory.createFromImage(document, bmp)
                    } else {
                        JPEGFactory.createFromImage(document, bmp, jpegQuality.coerceIn(0.15f, 0.95f))
                    }
                    val scale = min(
                        rect.width / bmp.width.toFloat(),
                        rect.height / bmp.height.toFloat()
                    )
                    val drawW = bmp.width * scale
                    val drawH = bmp.height * scale
                    val x = (rect.width - drawW) / 2f
                    val y = (rect.height - drawH) / 2f

                    PDPageContentStream(document, page).use { stream ->
                        stream.drawImage(pdImage, x, y, drawW, drawH)
                    }
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
            document.save(outFile)
        }
    }

    suspend fun pdfToImages(
        sourceFile: File,
        format: PdfExportImageFormat,
        renderWidthPx: Int = 1400
    ): PdfOperationResult = withContext(ioDispatcher) {
        validatePdfSafety(sourceFile)
        val outFiles = mutableListOf<File>()
        val pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        val ratio = page.height.toFloat() / max(1, page.width)
                        val w = renderWidthPx.coerceIn(400, 1800)
                        val h = max(400, (w * ratio).toInt()).coerceAtMost(2600)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        try {
                            Canvas(bmp).drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)

                            val outFile = File(
                                exportsDir,
                                "page_${i + 1}_${System.currentTimeMillis()}.${format.extension}"
                            )
                            val compressFormat = when (format) {
                                PdfExportImageFormat.JPEG -> Bitmap.CompressFormat.JPEG
                                PdfExportImageFormat.PNG -> Bitmap.CompressFormat.PNG
                            }
                            FileOutputStream(outFile).use { stream ->
                                bmp.compress(compressFormat, 92, stream)
                            }
                            outFiles += outFile
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    }
                }
            }
        }

        PdfOperationResult(
            operationLabel = "PDF to ${format.label}",
            outputFiles = outFiles,
            sourceSizeBytes = sourceFile.length(),
            summary = "Exported ${outFiles.size} ${format.label} image(s) (${formatKb(outFiles.sumOf { it.length() })})."
        )
    }

    suspend fun mergePdfs(
        sourceUris: List<Uri>,
        outputName: String = "ExamSaathi_Merged_${System.currentTimeMillis()}.pdf"
    ): PdfOperationResult = withContext(ioDispatcher) {
        require(sourceUris.size >= 2) { "Select at least 2 PDF files to merge." }
        ensureInitialized()

        val tempCopies = sourceUris.mapIndexed { idx, uri ->
            val file = copyUriToWorkingFile(uri, "merge_src_${idx}_${System.currentTimeMillis()}.pdf")
            validatePdfSafety(file)
            file
        }

        val outFile = File(exportsDir, ensurePdfExtension(outputName))
        val merger = PDFMergerUtility()
        tempCopies.forEach { merger.addSource(it) }
        merger.destinationFileName = outFile.absolutePath
        merger.mergeDocuments(null)

        val totalSourceBytes = tempCopies.sumOf { it.length() }
        tempCopies.forEach { it.delete() }

        PdfOperationResult(
            operationLabel = "Merge PDF",
            outputFiles = listOf(outFile),
            sourceSizeBytes = totalSourceBytes,
            summary = "Merged ${sourceUris.size} PDFs into ${outFile.name} (${formatKb(outFile.length())})."
        )
    }

    suspend fun splitPdf(
        sourceFile: File,
        oneBasedRangeExpression: String? = null
    ): PdfOperationResult = withContext(ioDispatcher) {
        validatePdfSafety(sourceFile)
        ensureInitialized()

        val outputs = mutableListOf<File>()
        PDDocument.load(sourceFile).use { doc ->
            val total = doc.numberOfPages
            if (oneBasedRangeExpression.isNullOrBlank()) {
                for (index in 0 until total) {
                    val splitDoc = PDDocument()
                    splitDoc.use { target ->
                        target.importPage(doc.getPage(index))
                        val file = File(exportsDir, "split_p${index + 1}_${System.currentTimeMillis()}.pdf")
                        target.save(file)
                        outputs += file
                    }
                }
            } else {
                val pages = parseOneBasedPageList(oneBasedRangeExpression, total)
                require(pages.isNotEmpty()) { "No valid page numbers found in '$oneBasedRangeExpression'." }
                val splitDoc = PDDocument()
                splitDoc.use { target ->
                    pages.forEach { oneBased ->
                        target.importPage(doc.getPage(oneBased - 1))
                    }
                    val file = File(exportsDir, "split_range_${System.currentTimeMillis()}.pdf")
                    target.save(file)
                    outputs += file
                }
            }
        }

        PdfOperationResult(
            operationLabel = "Split PDF",
            outputFiles = outputs,
            sourceSizeBytes = sourceFile.length(),
            summary = "Created ${outputs.size} PDF file(s) from ${sourceFile.name}."
        )
    }

    suspend fun compressPdf(
        sourceFile: File,
        jpegQuality: Float = 0.55f,
        renderWidthPx: Int = 1050,
        targetMaxBytes: Long? = null,
        outputName: String? = null
    ): PdfOperationResult = withContext(ioDispatcher) {
        validatePdfSafety(sourceFile)
        ensureInitialized()

        val safeFileName = if (!outputName.isNullOrBlank()) {
            ensurePdfExtension(outputName.trim())
        } else {
            "compressed_${System.currentTimeMillis()}.pdf"
        }
        val outFile = File(exportsDir, safeFileName)

        if (targetMaxBytes == null || targetMaxBytes <= 0L) {
            renderCompressedPdf(sourceFile, outFile, jpegQuality, renderWidthPx)
        } else {
            val profiles = listOf(
                0.75f to 1200,
                0.60f to 1050,
                0.48f to 900,
                0.36f to 780,
                0.26f to 660,
                0.18f to 540
            )
            for ((q, wPx) in profiles) {
                renderCompressedPdf(sourceFile, outFile, q, wPx)
                if (outFile.length() <= targetMaxBytes) break
            }
        }

        val targetNote = if (targetMaxBytes != null && targetMaxBytes > 0L) {
            if (outFile.length() <= targetMaxBytes) {
                " (meets target ${formatSize(targetMaxBytes)})"
            } else {
                " (minimum achieved; target was ${formatSize(targetMaxBytes)})"
            }
        } else ""

        PdfOperationResult(
            operationLabel = "Compress PDF",
            outputFiles = listOf(outFile),
            sourceSizeBytes = sourceFile.length(),
            summary = "Compressed from ${formatSize(sourceFile.length())} to ${formatSize(outFile.length())}$targetNote."
        )
    }

    private fun renderCompressedPdf(
        sourceFile: File,
        outFile: File,
        jpegQuality: Float,
        renderWidthPx: Int
    ) {
        val pfd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
        pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                PDDocument().use { targetDoc ->
                    val clampedQuality = jpegQuality.coerceIn(0.15f, 0.9f)
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { page ->
                            val ratio = page.height.toFloat() / max(1, page.width)
                            val w = renderWidthPx.coerceIn(480, 1400)
                            val h = max(480, (w * ratio).toInt()).coerceAtMost(2000)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            try {
                                Canvas(bmp).drawColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                                val pageRect = PDRectangle(
                                    page.width.toFloat(),
                                    page.height.toFloat()
                                )
                                val newPage = PDPage(pageRect)
                                targetDoc.addPage(newPage)

                                val pdImage = JPEGFactory.createFromImage(targetDoc, bmp, clampedQuality)
                                PDPageContentStream(targetDoc, newPage).use { stream ->
                                    stream.drawImage(pdImage, 0f, 0f, pageRect.width, pageRect.height)
                                }
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }
                    }
                    targetDoc.save(outFile)
                }
            }
        }
    }

    suspend fun extractPages(
        sourceFile: File,
        oneBasedPages: List<Int>
    ): PdfOperationResult = withContext(ioDispatcher) {
        validatePdfSafety(sourceFile)
        ensureInitialized()
        require(oneBasedPages.isNotEmpty()) { "Specify at least one page to extract." }

        val outFile = File(exportsDir, "extracted_${System.currentTimeMillis()}.pdf")
        PDDocument.load(sourceFile).use { sourceDoc ->
            val total = sourceDoc.numberOfPages
            val validPages = oneBasedPages.filter { it in 1..total }
            require(validPages.isNotEmpty()) { "Requested pages are out of range (1..$total)." }

            PDDocument().use { targetDoc ->
                validPages.forEach { p ->
                    targetDoc.importPage(sourceDoc.getPage(p - 1))
                }
                targetDoc.save(outFile)
            }
        }

        PdfOperationResult(
            operationLabel = "Extract Pages",
            outputFiles = listOf(outFile),
            sourceSizeBytes = sourceFile.length(),
            summary = "Extracted ${oneBasedPages.size} page(s) into ${outFile.name}."
        )
    }

    suspend fun deletePages(
        sourceFile: File,
        oneBasedPagesToDelete: Set<Int>
    ): PdfOperationResult = withContext(ioDispatcher) {
        validatePdfSafety(sourceFile)
        ensureInitialized()
        require(oneBasedPagesToDelete.isNotEmpty()) { "Specify at least one page to delete." }

        val outFile = File(exportsDir, "deleted_pages_${System.currentTimeMillis()}.pdf")
        var remaining = 0
        PDDocument.load(sourceFile).use { sourceDoc ->
            val total = sourceDoc.numberOfPages
            val keptIndices = (1..total).filterNot { it in oneBasedPagesToDelete }
            require(keptIndices.isNotEmpty()) { "Cannot delete all pages from the document." }
            remaining = keptIndices.size

            PDDocument().use { targetDoc ->
                keptIndices.forEach { p ->
                    targetDoc.importPage(sourceDoc.getPage(p - 1))
                }
                targetDoc.save(outFile)
            }
        }

        PdfOperationResult(
            operationLabel = "Delete Pages",
            outputFiles = listOf(outFile),
            sourceSizeBytes = sourceFile.length(),
            summary = "Saved ${outFile.name} with $remaining page(s) remaining."
        )
    }

    suspend fun reorderPages(
        sourceFile: File,
        newOneBasedOrder: List<Int>
    ): PdfOperationResult = withContext(ioDispatcher) {
        validatePdfSafety(sourceFile)
        ensureInitialized()
        require(newOneBasedOrder.isNotEmpty()) { "Specify the new page order." }

        val outFile = File(exportsDir, "reordered_${System.currentTimeMillis()}.pdf")
        PDDocument.load(sourceFile).use { sourceDoc ->
            val total = sourceDoc.numberOfPages
            require(newOneBasedOrder.all { it in 1..total }) {
                "All reordered page numbers must be between 1 and $total."
            }

            PDDocument().use { targetDoc ->
                newOneBasedOrder.forEach { p ->
                    targetDoc.importPage(sourceDoc.getPage(p - 1))
                }
                targetDoc.save(outFile)
            }
        }

        PdfOperationResult(
            operationLabel = "Reorder Pages",
            outputFiles = listOf(outFile),
            sourceSizeBytes = sourceFile.length(),
            summary = "Reordered ${newOneBasedOrder.size} page(s) into ${outFile.name}."
        )
    }

    suspend fun rotatePages(
        sourceFile: File,
        deltaDegrees: Int,
        oneBasedPages: Set<Int>? = null
    ): PdfOperationResult = withContext(ioDispatcher) {
        validatePdfSafety(sourceFile)
        ensureInitialized()

        val outFile = File(exportsDir, "rotated_${System.currentTimeMillis()}.pdf")
        PDDocument.load(sourceFile).use { doc ->
            for (index in 0 until doc.numberOfPages) {
                val pageNum = index + 1
                if (oneBasedPages == null || pageNum in oneBasedPages) {
                    val page = doc.getPage(index)
                    val nextRotation = (((page.rotation + deltaDegrees) % 360) + 360) % 360
                    page.rotation = nextRotation
                }
            }
            doc.save(outFile)
        }

        PdfOperationResult(
            operationLabel = "Rotate Pages",
            outputFiles = listOf(outFile),
            sourceSizeBytes = sourceFile.length(),
            summary = "Rotated pages by $deltaDegrees° in ${outFile.name}."
        )
    }

    suspend fun adjustPageSize(
        sourceFile: File,
        targetSize: PdfPageSizePreset
    ): PdfOperationResult = withContext(ioDispatcher) {
        validatePdfSafety(sourceFile)
        ensureInitialized()

        val outFile = File(exportsDir, "resized_${targetSize.name.lowercase()}_${System.currentTimeMillis()}.pdf")
        val targetRect = targetSize.rectangle

        PDDocument.load(sourceFile).use { sourceDoc ->
            PDDocument().use { targetDoc ->
                val layerUtility = LayerUtility(targetDoc)
                for (i in 0 until sourceDoc.numberOfPages) {
                    val srcPage = sourceDoc.getPage(i)
                    val srcBox = srcPage.cropBox ?: srcPage.mediaBox
                    val newPage = PDPage(targetRect)
                    targetDoc.addPage(newPage)

                    val form = layerUtility.importPageAsForm(sourceDoc, srcPage)
                    val scale = min(
                        targetRect.width / max(1f, srcBox.width),
                        targetRect.height / max(1f, srcBox.height)
                    )
                    val tx = (targetRect.width - srcBox.width * scale) / 2f
                    val ty = (targetRect.height - srcBox.height * scale) / 2f

                    PDPageContentStream(targetDoc, newPage).use { stream ->
                        val matrix = Matrix.getTranslateInstance(tx, ty)
                        matrix.concatenate(Matrix.getScaleInstance(scale, scale))
                        stream.saveGraphicsState()
                        stream.transform(matrix)
                        stream.drawForm(form)
                        stream.restoreGraphicsState()
                    }
                }
                targetDoc.save(outFile)
            }
        }

        PdfOperationResult(
            operationLabel = "Page Size Adjustment",
            outputFiles = listOf(outFile),
            sourceSizeBytes = sourceFile.length(),
            summary = "Adjusted all pages to ${targetSize.label} in ${outFile.name}."
        )
    }

    suspend fun addPageNumbers(
        sourceFile: File,
        prefix: String = "Page"
    ): PdfOperationResult = withContext(ioDispatcher) {
        validatePdfSafety(sourceFile)
        ensureInitialized()

        val outFile = File(exportsDir, "numbered_${System.currentTimeMillis()}.pdf")
        PDDocument.load(sourceFile).use { doc ->
            val total = doc.numberOfPages
            val font = PDType1Font.HELVETICA
            for (i in 0 until total) {
                val page = doc.getPage(i)
                val box = page.cropBox ?: page.mediaBox
                val label = "$prefix ${i + 1} of $total"
                val textWidth = font.getStringWidth(label) / 1000f * 10f
                val x = box.lowerLeftX + (box.width - textWidth) / 2f
                val y = box.lowerLeftY + 18f

                PDPageContentStream(
                    doc,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                ).use { stream ->
                    stream.beginText()
                    stream.setFont(font, 10f)
                    stream.newLineAtOffset(x, y)
                    stream.showText(label)
                    stream.endText()
                }
            }
            doc.save(outFile)
        }

        PdfOperationResult(
            operationLabel = "Page Numbering",
            outputFiles = listOf(outFile),
            sourceSizeBytes = sourceFile.length(),
            summary = "Added page numbers to ${outFile.name}."
        )
    }

    suspend fun saveToDownloads(file: File, mimeType: String = "application/pdf"): Uri =
        withContext(ioDispatcher) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ExamSaathi")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Unable to create Downloads entry")
                resolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().use { input -> input.copyTo(out) }
                } ?: throw IllegalStateException("Unable to write to Downloads")
                val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                uri
            } else {
                getShareUri(file)
            }
        }

    fun getShareUri(file: File): Uri =
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

    internal fun parseOneBasedPageList(expr: String, maxPage: Int): List<Int> {
        val result = mutableListOf<Int>()
        expr.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
            if ('-' in part) {
                val bounds = part.split('-').mapNotNull { it.trim().toIntOrNull() }
                if (bounds.size == 2) {
                    val start = bounds[0].coerceIn(1, maxPage)
                    val end = bounds[1].coerceIn(1, maxPage)
                    if (start <= end) {
                        for (p in start..end) result += p
                    }
                }
            } else {
                part.toIntOrNull()?.takeIf { it in 1..maxPage }?.let { result += it }
            }
        }
        return result.distinct()
    }

    internal fun validatePdfSafety(file: File) {
        require(file.exists() && file.length() > 0L) {
            "File is empty or unreadable."
        }
        require(file.length() <= MAX_PDF_BYTES) {
            "PDF exceeds maximum supported size of ${MAX_PDF_BYTES / (1024 * 1024)} MB."
        }
        try {
            PDDocument.load(file).use { doc ->
                require(!doc.isEncrypted) {
                    "Password-protected PDFs must be unlocked before editing."
                }
                require(doc.numberOfPages in 1..MAX_PDF_PAGES) {
                    "PDF page count (${doc.numberOfPages}) exceeds limit of $MAX_PDF_PAGES pages."
                }
            }
        } catch (e: IOException) {
            throw IllegalArgumentException("Malformed or unsupported PDF file: ${e.localizedMessage ?: "invalid structure"}", e)
        }
    }

    private fun copyUriToWorkingFile(uri: Uri, targetName: String): File {
        val dest = File(workingDir, targetName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { out ->
                val copied = input.copyTo(out)
                if (copied <= 0L) throw IllegalArgumentException("Selected file is empty.")
            }
        } ?: throw IllegalArgumentException("Unable to open selected file.")
        return dest
    }

    private fun decodeSafeBitmap(uri: Uri, maxDim: Int): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri)
            ?: throw IllegalArgumentException("Unable to read image")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Corrupted or unsupported image" }

        var sample = 1
        val rawMax = max(bounds.outWidth, bounds.outHeight)
        while (rawMax / sample > maxDim) sample *= 2

        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw IllegalStateException("Failed to decode image")
    }

    private fun resolveDisplayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }

    private fun ensurePdfExtension(name: String): String =
        if (name.endsWith(".pdf", ignoreCase = true)) name else "$name.pdf"

    private fun formatKb(bytes: Long): String = formatSize(bytes)

    private fun formatSize(bytes: Long): String =
        if (bytes >= 1024L * 1024L) {
            String.format(java.util.Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        } else {
            String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
        }

    companion object {
        const val MAX_PDF_BYTES = 80L * 1024L * 1024L
        const val MAX_PDF_PAGES = 200
    }
}
