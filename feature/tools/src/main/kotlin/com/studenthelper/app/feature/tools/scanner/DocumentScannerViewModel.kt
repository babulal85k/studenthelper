package com.studenthelper.app.feature.tools.scanner

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.model.FileSizeConverter
import com.studenthelper.app.core.model.FileSizeUnit
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.feature.tools.ToolsStrings
import com.studenthelper.app.feature.tools.pdf.PdfWorkstationEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class DocumentScannerUiState(
    val autoCaptureEnabled: Boolean = false,
    val detectedQuad: DocumentQuad? = null,
    val pages: List<ScannedPage> = emptyList(),
    val activePageIndex: Int = 0,
    val selectedOcrScript: OcrScriptOption = OcrScriptOption.LATIN_ENGLISH,
    val exportFileName: String = "",
    val targetSizeInput: String = "",
    val targetSizeUnit: FileSizeUnit = FileSizeUnit.KB,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val exportedFile: File? = null,
    val exportedMimeType: String = "application/pdf"
) {
    val activePage: ScannedPage? get() = pages.getOrNull(activePageIndex)
}

@HiltViewModel
class DocumentScannerViewModel @Inject constructor(
    private val scannerEngine: DocumentScannerEngine,
    private val pdfEngine: PdfWorkstationEngine,
    private val strings: ToolsStrings
) : ViewModel() {

    private val _uiState = MutableStateFlow(DocumentScannerUiState())
    val uiState: StateFlow<DocumentScannerUiState> = _uiState.asStateFlow()

    fun setAutoCapture(enabled: Boolean) {
        _uiState.update { it.copy(autoCaptureEnabled = enabled) }
    }

    fun onLiveQuadDetected(quad: DocumentQuad?) {
        _uiState.update { it.copy(detectedQuad = quad) }
    }

    fun selectActivePage(index: Int) {
        _uiState.update {
            if (index in it.pages.indices) it.copy(activePageIndex = index) else it
        }
    }

    fun setOcrScript(script: OcrScriptOption) {
        _uiState.update { it.copy(selectedOcrScript = script) }
    }

    fun onExportFileNameChanged(name: String) {
        _uiState.update { it.copy(exportFileName = name) }
    }

    fun onTargetSizeInputChanged(value: String) {
        _uiState.update { it.copy(targetSizeInput = value) }
    }

    fun onTargetSizeUnitChanged(unit: FileSizeUnit) {
        _uiState.update { it.copy(targetSizeUnit = unit) }
    }

    fun addCapturedFile(rawFile: File, initialQuad: DocumentQuad? = null) {
        val quad = initialQuad ?: _uiState.value.detectedQuad ?: DocumentQuad()
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            try {
                val processed = scannerEngine.processPage(
                    rawFile = rawFile,
                    quad = quad,
                    rotationDegrees = 0,
                    filterMode = ScanFilterMode.COLOR_ENHANCE
                )
                val newPage = ScannedPage(
                    rawImageFile = rawFile,
                    processedImageFile = processed,
                    quad = quad,
                    filterMode = ScanFilterMode.COLOR_ENHANCE
                )
                _uiState.update { state ->
                    val updated = state.pages + newPage
                    state.copy(
                        pages = updated,
                        activePageIndex = updated.lastIndex,
                        isBusy = false,
                        statusMessage = strings.get(
                            CoreUiR.string.scanner_status_captured_page,
                            updated.size.toString()
                        )
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = t.localizedMessage ?: strings.get(CoreUiR.string.error_cannot_access_image)
                    )
                }
            }
        }
    }

    fun importGalleryImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            try {
                val added = mutableListOf<ScannedPage>()
                for (uri in uris) {
                    val raw = scannerEngine.importRawImage(uri)
                    val quad = DocumentQuad(
                        topLeft = NormalizedPoint(0f, 0f),
                        topRight = NormalizedPoint(1f, 0f),
                        bottomRight = NormalizedPoint(1f, 1f),
                        bottomLeft = NormalizedPoint(0f, 1f)
                    )
                    val processed = scannerEngine.processPage(
                        rawFile = raw,
                        quad = quad,
                        rotationDegrees = 0,
                        filterMode = ScanFilterMode.COLOR_ENHANCE
                    )
                    added += ScannedPage(
                        rawImageFile = raw,
                        processedImageFile = processed,
                        quad = quad,
                        filterMode = ScanFilterMode.COLOR_ENHANCE
                    )
                }
                _uiState.update { state ->
                    val updated = state.pages + added
                    state.copy(
                        pages = updated,
                        activePageIndex = updated.lastIndex,
                        isBusy = false,
                        statusMessage = strings.get(
                            CoreUiR.string.scanner_status_imported_pages,
                            added.size.toString()
                        )
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = t.localizedMessage ?: strings.get(CoreUiR.string.error_cannot_access_image)
                    )
                }
            }
        }
    }

    fun updateActivePageCorners(quad: DocumentQuad) {
        val page = _uiState.value.activePage ?: return
        reprocessPage(page.copy(quad = quad))
    }

    fun rotateActivePage() {
        val page = _uiState.value.activePage ?: return
        reprocessPage(page.copy(rotationDegrees = (page.rotationDegrees + 90) % 360))
    }

    fun setActivePageFilter(mode: ScanFilterMode) {
        val page = _uiState.value.activePage ?: return
        reprocessPage(page.copy(filterMode = mode))
    }

    fun deleteActivePage() {
        _uiState.update { state ->
            if (state.pages.isEmpty()) return@update state
            val updated = state.pages.toMutableList().apply { removeAt(state.activePageIndex) }
            val nextIdx = state.activePageIndex.coerceAtMost((updated.size - 1).coerceAtLeast(0))
            state.copy(pages = updated, activePageIndex = nextIdx)
        }
    }

    fun moveActivePage(delta: Int) {
        _uiState.update { state ->
            val from = state.activePageIndex
            val to = from + delta
            if (from !in state.pages.indices || to !in state.pages.indices) return@update state
            val mutable = state.pages.toMutableList()
            val item = mutable.removeAt(from)
            mutable.add(to, item)
            state.copy(pages = mutable, activePageIndex = to)
        }
    }

    fun runOcrOnActivePage() {
        val page = _uiState.value.activePage ?: return
        val script = _uiState.value.selectedOcrScript
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            try {
                val text = scannerEngine.recognizeText(page.processedImageFile, script)
                _uiState.update { state ->
                    val updated = state.pages.map {
                        if (it.id == page.id) {
                            it.copy(recognizedText = text.ifBlank { "No text detected in selected script." })
                        } else it
                    }
                    state.copy(
                        pages = updated,
                        isBusy = false,
                        statusMessage = strings.get(CoreUiR.string.scanner_status_ocr_done, script.label)
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = t.localizedMessage ?: strings.get(CoreUiR.string.error_cannot_access_image))
                }
            }
        }
    }

    fun exportAllAsPdf() {
        val state = _uiState.value
        val pages = state.pages
        if (pages.isEmpty()) return
        val targetBytes = FileSizeConverter.parseToBytes(state.targetSizeInput, state.targetSizeUnit)
        val fileName = FileSizeConverter.normalizeFileName(
            rawName = state.exportFileName.ifBlank { "StudentHelper_Scan_${System.currentTimeMillis()}" },
            defaultExtension = "pdf"
        )
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            try {
                val pdf = scannerEngine.exportPagesToPdf(
                    pages = pages,
                    outputName = fileName,
                    targetMaxBytes = targetBytes
                )
                pdfEngine.saveToDownloads(pdf, "application/pdf")
                val sizeLabel = FileSizeConverter.formatBytes(pdf.length())
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        exportedFile = pdf,
                        exportedMimeType = "application/pdf",
                        statusMessage = strings.get(
                            CoreUiR.string.scanner_status_saved_pdf,
                            pdf.name,
                            sizeLabel,
                            pages.size.toString()
                        )
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = t.localizedMessage ?: strings.get(CoreUiR.string.msg_cannot_access_file))
                }
            }
        }
    }

    fun exportActivePageAsJpg() {
        val state = _uiState.value
        val page = state.activePage ?: return
        val targetBytes = FileSizeConverter.parseToBytes(state.targetSizeInput, state.targetSizeUnit)
        val fileName = FileSizeConverter.normalizeFileName(
            rawName = state.exportFileName.ifBlank { "StudentHelper_Scan_${System.currentTimeMillis()}" },
            defaultExtension = "jpg"
        )
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            try {
                val jpg = scannerEngine.exportPageAsJpg(
                    page = page,
                    outputName = fileName,
                    targetMaxBytes = targetBytes
                )
                pdfEngine.saveToDownloads(jpg, "image/jpeg")
                val sizeLabel = FileSizeConverter.formatBytes(jpg.length())
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        exportedFile = jpg,
                        exportedMimeType = "image/jpeg",
                        statusMessage = strings.get(
                            CoreUiR.string.scanner_status_saved_jpg,
                            jpg.name,
                            sizeLabel
                        )
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = t.localizedMessage ?: strings.get(CoreUiR.string.msg_cannot_access_file))
                }
            }
        }
    }

    fun getShareUri(file: File): Uri = pdfEngine.getShareUri(file)

    private fun reprocessPage(updatedPage: ScannedPage) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            try {
                val processed = scannerEngine.processPage(
                    rawFile = updatedPage.rawImageFile,
                    quad = updatedPage.quad,
                    rotationDegrees = updatedPage.rotationDegrees,
                    filterMode = updatedPage.filterMode
                )
                val finalPage = updatedPage.copy(processedImageFile = processed)
                _uiState.update { state ->
                    val list = state.pages.map { if (it.id == finalPage.id) finalPage else it }
                    state.copy(pages = list, isBusy = false)
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = t.localizedMessage ?: "Failed to update page")
                }
            }
        }
    }
}
