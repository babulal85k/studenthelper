package com.studenthelper.app.feature.tools.pdf

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.model.FileSizeConverter
import com.studenthelper.app.core.model.FileSizeUnit
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.feature.tools.ToolsStrings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

enum class PdfToolMode(val label: String) {
    IMG_TO_PDF("Images → PDF"),
    PDF_TO_IMG("PDF → Images"),
    MERGE("Merge PDF"),
    SPLIT("Split PDF"),
    COMPRESS("Compress PDF"),
    PAGES("Extract / Delete / Reorder"),
    ROTATE_SIZE_NUM("Rotate / Size / Numbers")
}

data class PdfWorkstationUiState(
    val toolMode: PdfToolMode = PdfToolMode.IMG_TO_PDF,
    val activePdf: PdfDocumentInfo? = null,
    val previewBitmaps: List<Bitmap> = emptyList(),
    val selectedMergePdfUris: List<Uri> = emptyList(),
    val selectedImageUris: List<Uri> = emptyList(),
    val pageSizePreset: PdfPageSizePreset = PdfPageSizePreset.A4,
    val imageExportFormat: PdfExportImageFormat = PdfExportImageFormat.JPEG,
    val splitRangeExpression: String = "",
    val pageListInput: String = "",
    val compressionQuality: Float = 0.55f,
    val targetSizeInput: String = "",
    val targetSizeUnit: FileSizeUnit = FileSizeUnit.KB,
    val outputFileName: String = "",
    val isBusy: Boolean = false,
    val batchProgress: PdfBatchProgress? = null,
    val lastResult: PdfOperationResult? = null,
    val errorMessage: String? = null,
    val savedMessage: String? = null
)

@HiltViewModel
class PdfWorkstationViewModel @Inject constructor(
    private val engine: PdfWorkstationEngine,
    private val strings: ToolsStrings
) : ViewModel() {

    private val _uiState = MutableStateFlow(PdfWorkstationUiState())
    val uiState: StateFlow<PdfWorkstationUiState> = _uiState.asStateFlow()

    fun setToolMode(mode: PdfToolMode) {
        _uiState.update { it.copy(toolMode = mode, errorMessage = null, savedMessage = null) }
    }

    fun setPageSizePreset(preset: PdfPageSizePreset) {
        _uiState.update { it.copy(pageSizePreset = preset) }
    }

    fun setImageExportFormat(format: PdfExportImageFormat) {
        _uiState.update { it.copy(imageExportFormat = format) }
    }

    fun onSplitRangeChanged(value: String) {
        _uiState.update { it.copy(splitRangeExpression = value) }
    }

    fun onPageListInputChanged(value: String) {
        _uiState.update { it.copy(pageListInput = value) }
    }

    fun onCompressionQualityChanged(quality: Float) {
        _uiState.update { it.copy(compressionQuality = quality.coerceIn(0.2f, 0.9f)) }
    }

    fun onTargetSizeInputChanged(value: String) {
        _uiState.update { it.copy(targetSizeInput = value) }
    }

    fun onTargetSizeUnitChanged(unit: FileSizeUnit) {
        _uiState.update { it.copy(targetSizeUnit = unit) }
    }

    fun onOutputFileNameChanged(name: String) {
        _uiState.update { it.copy(outputFileName = name) }
    }

    fun onImagesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _uiState.update {
            it.copy(selectedImageUris = uris, errorMessage = null, savedMessage = null)
        }
    }

    fun onImageAdded(uri: Uri) {
        _uiState.update {
            it.copy(
                selectedImageUris = it.selectedImageUris + uri,
                errorMessage = null,
                savedMessage = null
            )
        }
    }

    fun onReplaceImageAt(index: Int, newUri: Uri) {
        _uiState.update { state ->
            if (index !in state.selectedImageUris.indices) return@update state
            val updated = state.selectedImageUris.toMutableList()
            updated[index] = newUri
            state.copy(selectedImageUris = updated, errorMessage = null, savedMessage = null)
        }
    }

    fun onMergePdfsPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _uiState.update {
            it.copy(selectedMergePdfUris = uris, errorMessage = null, savedMessage = null)
        }
    }

    fun onPdfPicked(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(isBusy = true, errorMessage = null, savedMessage = null, lastResult = null)
            }
            try {
                val info = engine.inspectPdf(uri)
                val thumbs = engine.renderPreviewBitmaps(info.workingCopyFile, maxPages = 10)
                _uiState.update {
                    it.copy(
                        activePdf = info,
                        previewBitmaps = thumbs,
                        isBusy = false
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = t.localizedMessage ?: "Failed to open PDF"
                    )
                }
            }
        }
    }

    fun convertImagesToPdf(batchSeparatePdfs: Boolean) {
        val state = _uiState.value
        val uris = state.selectedImageUris
        val preset = state.pageSizePreset
        if (uris.isEmpty()) return
        val targetBytes = FileSizeConverter.parseToBytes(state.targetSizeInput, state.targetSizeUnit)
        val baseName = state.outputFileName.trim().ifEmpty { "StudentHelper_Images_${System.currentTimeMillis()}" }

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, savedMessage = null) }
            try {
                if (!batchSeparatePdfs) {
                    val res = engine.imagesToPdf(
                        imageUris = uris,
                        pageSize = preset,
                        outputName = "$baseName.pdf",
                        targetMaxBytes = targetBytes
                    )
                    _uiState.update { it.copy(isBusy = false, lastResult = res) }
                } else {
                    val results = mutableListOf<PdfOperationResult>()
                    uris.forEachIndexed { idx, uri ->
                        val res = engine.imagesToPdf(
                            imageUris = listOf(uri),
                            pageSize = preset,
                            outputName = "${baseName}_${idx + 1}.pdf",
                            targetMaxBytes = targetBytes
                        )
                        results += res
                        _uiState.update {
                            it.copy(
                                batchProgress = PdfBatchProgress(
                                    totalCount = uris.size,
                                    completedCount = idx + 1,
                                    results = results.toList()
                                )
                            )
                        }
                    }
                    val allFiles = results.flatMap { it.outputFiles }
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            lastResult = PdfOperationResult(
                                operationLabel = "Batch Images → PDF",
                                outputFiles = allFiles,
                                summary = "Created ${allFiles.size} individual PDF(s)."
                            )
                        )
                    }
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = t.localizedMessage ?: "Conversion failed")
                }
            }
        }
    }

    fun convertPdfToImages() {
        val pdf = _uiState.value.activePdf ?: return
        val fmt = _uiState.value.imageExportFormat
        runPdfOp { engine.pdfToImages(pdf.workingCopyFile, fmt) }
    }

    fun mergeSelectedPdfs() {
        val uris = _uiState.value.selectedMergePdfUris
        if (uris.size < 2) {
            _uiState.update { it.copy(errorMessage = strings.get(CoreUiR.string.pdf_error_merge_two)) }
            return
        }
        runPdfOp { engine.mergePdfs(uris) }
    }

    fun splitActivePdf(perPage: Boolean) {
        val pdf = _uiState.value.activePdf ?: return
        val expr = if (perPage) null else _uiState.value.splitRangeExpression
        runPdfOp { engine.splitPdf(pdf.workingCopyFile, expr) }
    }

    fun compressActivePdf() {
        val state = _uiState.value
        val pdf = state.activePdf ?: return
        val quality = state.compressionQuality
        val targetBytes = FileSizeConverter.parseToBytes(state.targetSizeInput, state.targetSizeUnit)
        val desiredName = state.outputFileName.trim().ifBlank { null }
        runPdfOp {
            engine.compressPdf(
                sourceFile = pdf.workingCopyFile,
                jpegQuality = quality,
                targetMaxBytes = targetBytes,
                outputName = desiredName
            )
        }
    }

    fun extractPages() {
        val pdf = _uiState.value.activePdf ?: return
        val pages = engine.parseOneBasedPageList(_uiState.value.pageListInput, pdf.pageCount)
        if (pages.isEmpty()) {
            _uiState.update { it.copy(errorMessage = strings.get(CoreUiR.string.pdf_error_valid_pages)) }
            return
        }
        runPdfOp { engine.extractPages(pdf.workingCopyFile, pages) }
    }

    fun deletePages() {
        val pdf = _uiState.value.activePdf ?: return
        val pages = engine.parseOneBasedPageList(_uiState.value.pageListInput, pdf.pageCount).toSet()
        if (pages.isEmpty()) {
            _uiState.update { it.copy(errorMessage = strings.get(CoreUiR.string.pdf_error_delete_pages)) }
            return
        }
        runPdfOp { engine.deletePages(pdf.workingCopyFile, pages) }
    }

    fun reorderPages() {
        val pdf = _uiState.value.activePdf ?: return
        val order = _uiState.value.pageListInput
            .split(',')
            .mapNotNull { it.trim().toIntOrNull() }
        if (order.isEmpty()) {
            _uiState.update { it.copy(errorMessage = strings.get(CoreUiR.string.pdf_error_reorder_pages)) }
            return
        }
        runPdfOp { engine.reorderPages(pdf.workingCopyFile, order) }
    }

    fun rotateAllPages(degrees: Int) {
        val pdf = _uiState.value.activePdf ?: return
        runPdfOp { engine.rotatePages(pdf.workingCopyFile, deltaDegrees = degrees) }
    }

    fun adjustPageSize() {
        val pdf = _uiState.value.activePdf ?: return
        val preset = _uiState.value.pageSizePreset
        runPdfOp { engine.adjustPageSize(pdf.workingCopyFile, preset) }
    }

    fun addPageNumbers() {
        val pdf = _uiState.value.activePdf ?: return
        runPdfOp { engine.addPageNumbers(pdf.workingCopyFile) }
    }

    fun saveLastResultToDownloads() {
        val result = _uiState.value.lastResult ?: return
        viewModelScope.launch {
            try {
                result.outputFiles.forEach { file ->
                    val mime = when {
                        file.extension.equals("jpg", true) -> "image/jpeg"
                        file.extension.equals("png", true) -> "image/png"
                        else -> "application/pdf"
                    }
                    engine.saveToDownloads(file, mime)
                }
                _uiState.update {
                    it.copy(
                        savedMessage = strings.get(
                            CoreUiR.string.status_saved_downloads,
                            result.outputFiles.firstOrNull()?.name ?: "${result.outputFiles.size}"
                        )
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(errorMessage = t.localizedMessage ?: "Failed to save file(s)")
                }
            }
        }
    }

    fun getShareUri(file: File): Uri = engine.getShareUri(file)

    private fun runPdfOp(block: suspend () -> PdfOperationResult) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, savedMessage = null) }
            try {
                val res = block()
                val firstPdf = res.outputFiles.firstOrNull { it.extension.equals("pdf", true) }
                val updatedThumbs = if (firstPdf != null) {
                    runCatching { engine.renderPreviewBitmaps(firstPdf, maxPages = 8) }.getOrNull()
                } else null

                _uiState.update { state ->
                    state.copy(
                        isBusy = false,
                        lastResult = res,
                        previewBitmaps = updatedThumbs ?: state.previewBitmaps
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = t.localizedMessage ?: "PDF operation failed")
                }
            }
        }
    }
}
