package com.studenthelper.app.feature.tools.pdf

import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File

enum class PdfPageSizePreset(val label: String, val rectangle: PDRectangle) {
    A4("A4 (210 × 297 mm)", PDRectangle.A4),
    LETTER("Letter (8.5 × 11 in)", PDRectangle.LETTER),
    LEGAL("Legal (8.5 × 14 in)", PDRectangle.LEGAL)
}

enum class PdfExportImageFormat(
    val extension: String,
    val mimeType: String,
    val label: String
) {
    JPEG("jpg", "image/jpeg", "JPG"),
    PNG("png", "image/png", "PNG")
}

data class PdfDocumentInfo(
    val displayName: String,
    val pageCount: Int,
    val sizeBytes: Long,
    val workingCopyFile: File
)

data class PdfOperationResult(
    val operationLabel: String,
    val outputFiles: List<File>,
    val sourceSizeBytes: Long? = null,
    val outputTotalBytes: Long = outputFiles.sumOf { it.length() },
    val summary: String
)

data class PdfBatchProgress(
    val totalCount: Int,
    val completedCount: Int,
    val results: List<PdfOperationResult> = emptyList(),
    val errors: List<String> = emptyList()
)
