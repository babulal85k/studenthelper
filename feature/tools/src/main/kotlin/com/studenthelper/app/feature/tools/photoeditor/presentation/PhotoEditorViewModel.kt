package com.studenthelper.app.feature.tools.photoeditor.presentation

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.feature.tools.photoeditor.crop.CropAndBoundaryEngine
import com.studenthelper.app.feature.tools.photoeditor.crop.QuadCorner
import com.studenthelper.app.feature.tools.photoeditor.data.ImageImportException
import com.studenthelper.app.feature.tools.photoeditor.data.PhotoEditorRepository
import com.studenthelper.app.feature.tools.photoeditor.domain.BackgroundSettings
import com.studenthelper.app.feature.tools.photoeditor.domain.BrushStrokeMode
import com.studenthelper.app.feature.tools.photoeditor.domain.CompressionExportSettings
import com.studenthelper.app.feature.tools.photoeditor.domain.CropAspectPreset
import com.studenthelper.app.feature.tools.photoeditor.domain.DpiDimensionSettings
import com.studenthelper.app.feature.tools.photoeditor.domain.DpiOperationMode
import com.studenthelper.app.feature.tools.photoeditor.domain.EditHistoryStack
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorBackgroundMode
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorBrushStroke
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorExportFormat
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorFilterPreset
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorPoint
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorTextFont
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorToolTab
import com.studenthelper.app.feature.tools.photoeditor.domain.ExportHistoryRecord
import com.studenthelper.app.feature.tools.photoeditor.domain.PdfImageAlignment
import com.studenthelper.app.feature.tools.photoeditor.domain.PdfPageSizeOption
import com.studenthelper.app.feature.tools.photoeditor.domain.PerspectiveQuad
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoAdjustments
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoEditProject
import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import com.studenthelper.app.feature.tools.photoeditor.domain.TargetSizeUnit
import com.studenthelper.app.feature.tools.photoeditor.domain.TextAnnotationLayer
import com.studenthelper.app.feature.tools.photoeditor.dpi.DpiDimensionCalculator
import com.studenthelper.app.feature.tools.photoeditor.dpi.DpiMetricsSummary
import com.studenthelper.app.feature.tools.photoeditor.export.EditorExportResult
import com.studenthelper.app.feature.tools.photoeditor.export.PhotoEditorExportEngine
import com.studenthelper.app.feature.tools.photoeditor.presets.ExamDocumentPreset
import com.studenthelper.app.feature.tools.photoeditor.presets.ExamPhotoPresetDefaults
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PhotoEditorUiState(
    val project: PhotoEditProject = PhotoEditProject(),
    val activeTool: EditorToolTab = EditorToolTab.CROP,
    val previewBitmap: Bitmap? = null,
    val previewWarnings: List<String> = emptyList(),
    val isRenderingPreview: Boolean = false,
    val isDetectingBoundary: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val showCameraRetake: Boolean = false,
    val selectedTextLayerId: String? = null,
    val activeBrushMode: BrushStrokeMode = BrushStrokeMode.ERASE_TO_BACKGROUND,
    val activeBrushRadius: Float = 0.035f,
    val activeBrushColorArgb: Long = 0xFF1565C0L,
    val presets: List<ExamDocumentPreset> = ExamPhotoPresetDefaults.configurableExamples,
    val exportHistory: List<ExportHistoryRecord> = emptyList(),
    val isExporting: Boolean = false,
    val exportProgress: Float = 0f,
    val exportStatusText: String = "",
    val lastExportResult: EditorExportResult? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val canRetryImport: Boolean = false
) {
    val hasImage: Boolean get() = project.sourceUriString.isNotBlank()

    val dpiSummary: DpiMetricsSummary
        get() {
            val w = previewBitmap?.width ?: project.sourceWidthPx.coerceAtLeast(1)
            val h = previewBitmap?.height ?: project.sourceHeightPx.coerceAtLeast(1)
            return DpiDimensionCalculator.evaluateOutputMetrics(w, h, project.dpiSettings)
        }
}

@HiltViewModel
class PhotoEditorViewModel @Inject constructor(
    private val exportEngine: PhotoEditorExportEngine,
    private val repository: PhotoEditorRepository
) : ViewModel() {

    private val history = EditHistoryStack(PhotoEditProject())
    private val _uiState = MutableStateFlow(PhotoEditorUiState())
    val uiState: StateFlow<PhotoEditorUiState> = _uiState.asStateFlow()

    private var previewRenderJob: Job? = null
    private var activeExportJob: Job? = null
    private var initialUriLoaded: String? = null
    private var lastAttemptedUri: Uri? = null
    private var activeSessionImportUri: String? = null

    init {
        viewModelScope.launch {
            exportEngine.cleanupStaleImports()
            val presets = repository.loadAllPresets()
            val exports = repository.loadExportHistory()
            _uiState.update { it.copy(presets = presets, exportHistory = exports) }
        }
    }

    fun loadInitialImageIfNeeded(uriString: String?) {
        if (uriString.isNullOrBlank() || uriString == initialUriLoaded) return
        initialUriLoaded = uriString
        loadImage(Uri.parse(uriString), autoDetectBoundary = true)
    }

    fun retryLastImport() {
        val target = lastAttemptedUri ?: return
        loadImage(target, autoDetectBoundary = true)
    }

    fun loadImage(uri: Uri, autoDetectBoundary: Boolean = true) {
        lastAttemptedUri = uri
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRenderingPreview = true,
                    showCameraRetake = false,
                    errorMessage = null,
                    canRetryImport = false,
                    statusMessage = "Importing image…"
                )
            }
            runCatching {
                val imported = exportEngine.importAndInspectImage(uri)
                val previousImport = activeSessionImportUri
                val nextImportUri = imported.internalUri.toString()
                if (previousImport != null && previousImport != nextImportUri) {
                    exportEngine.deleteSessionImport(previousImport)
                }
                activeSessionImportUri = nextImportUri

                val initialDpi = DpiDimensionCalculator.updateSettingsFromDpi(
                    current = DpiDimensionSettings(
                        dpi = 300,
                        operationMode = DpiOperationMode.METADATA_ONLY,
                        useCustomOutputSize = false
                    ),
                    newDpi = 300,
                    sourceWidthPx = imported.widthPx,
                    sourceHeightPx = imported.heightPx
                )
                val freshProject = PhotoEditProject(
                    displayName = imported.displayName,
                    sourceUriString = nextImportUri,
                    sourceWidthPx = imported.widthPx,
                    sourceHeightPx = imported.heightPx,
                    dpiSettings = initialDpi
                )
                history.reset(freshProject)
                syncProjectState(freshProject, renderImmediately = true)

                if (autoDetectBoundary) {
                    detectDocumentBoundary()
                }
            }.onFailure { err ->
                val friendlyMessage = when (err) {
                    is ImageImportException -> err.userMessage
                    is SecurityException -> "Image permission expired. Please choose the image again."
                    is OutOfMemoryError -> "Not enough memory to process image."
                    else -> "Cannot access selected image. Please try again or choose another image."
                }
                _uiState.update {
                    it.copy(
                        isRenderingPreview = false,
                        statusMessage = null,
                        errorMessage = friendlyMessage,
                        canRetryImport = lastAttemptedUri != null
                    )
                }
            }
        }
    }

    fun selectTool(tool: EditorToolTab) {
        if (tool == EditorToolTab.RETAKE) {
            _uiState.update { it.copy(showCameraRetake = true) }
            return
        }
        val prevTool = _uiState.value.activeTool
        _uiState.update { it.copy(activeTool = tool, errorMessage = null) }
        // Re-render when entering or leaving CROP mode (crop mode shows uncropped frame with live handles)
        if ((prevTool == EditorToolTab.CROP) != (tool == EditorToolTab.CROP)) {
            schedulePreviewRender(_uiState.value.project, immediate = true)
        }
    }

    fun dismissCameraRetake() {
        _uiState.update { it.copy(showCameraRetake = false) }
    }

    fun openCameraRetake() {
        _uiState.update { it.copy(showCameraRetake = true) }
    }

    fun updateImageName(name: String) {
        commitEdit { it.copy(displayName = name.take(48)) }
    }

    fun undo() {
        val prev = history.undo() ?: return
        syncProjectState(prev, renderImmediately = true)
    }

    fun redo() {
        val next = history.redo() ?: return
        syncProjectState(next, renderImmediately = true)
    }

    fun resetAllEdits() {
        val current = _uiState.value.project
        if (current.sourceUriString.isBlank()) return
        val resetDpi = DpiDimensionCalculator.updateSettingsFromDpi(
            current = DpiDimensionSettings(
                dpi = 300,
                operationMode = DpiOperationMode.METADATA_ONLY,
                useCustomOutputSize = false
            ),
            newDpi = 300,
            sourceWidthPx = current.sourceWidthPx.coerceAtLeast(1),
            sourceHeightPx = current.sourceHeightPx.coerceAtLeast(1)
        )
        val clean = PhotoEditProject(
            projectId = current.projectId,
            displayName = current.displayName,
            sourceUriString = current.sourceUriString,
            sourceWidthPx = current.sourceWidthPx,
            sourceHeightPx = current.sourceHeightPx,
            dpiSettings = resetDpi
        )
        commitEdit(renderImmediately = true) { clean }
        _uiState.update { it.copy(statusMessage = "Reset all edits to original image.") }
    }

    // --- Crop, Perspective, Rotate, Flip & Straighten ---

    fun detectDocumentBoundary() {
        val project = _uiState.value.project
        if (project.sourceUriString.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isDetectingBoundary = true, errorMessage = null) }
            runCatching {
                exportEngine.detectBoundaryForUri(
                    uri = Uri.parse(project.sourceUriString),
                    rotationDegrees = project.crop.rotationDegrees
                )
            }.onSuccess { result ->
                commitEdit(renderImmediately = false) { p ->
                    p.copy(
                        crop = p.crop.copy(
                            quad = result.quad,
                            aspectPreset = CropAspectPreset.FREE,
                            perspectiveEnabled = true
                        )
                    )
                }
                _uiState.update {
                    it.copy(
                        isDetectingBoundary = false,
                        statusMessage = if (result.detectedAutomatic) {
                            "Document boundary detected (${(result.confidence * 100).toInt()}% confidence). Drag corners to fine-tune."
                        } else {
                            "No sharp document border found — adjust the 4 corner handles manually."
                        }
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isDetectingBoundary = false,
                        errorMessage = err.localizedMessage ?: "Boundary detection failed."
                    )
                }
            }
        }
    }

    fun updateCropCornerLive(corner: QuadCorner, normalizedPoint: EditorPoint) {
        val state = _uiState.value
        val imgW = state.previewBitmap?.width ?: state.project.sourceWidthPx.coerceAtLeast(1)
        val imgH = state.previewBitmap?.height ?: state.project.sourceHeightPx.coerceAtLeast(1)
        val lockedRatio = state.project.crop.aspectPreset.ratioWidthToHeight
        val nextQuad = CropAndBoundaryEngine.updateQuadCorner(
            quad = state.project.crop.quad,
            corner = corner,
            newPoint = normalizedPoint,
            lockedAspectRatio = lockedRatio,
            imageWidth = imgW,
            imageHeight = imgH
        )
        _uiState.update {
            it.copy(project = it.project.copy(crop = it.project.crop.copy(quad = nextQuad)))
        }
    }

    fun commitCropCornerGesture() {
        history.commit(_uiState.value.project)
        _uiState.update { it.copy(canUndo = history.canUndo, canRedo = history.canRedo) }
    }

    fun setPerspectiveEnabled(enabled: Boolean) {
        commitEdit { it.copy(crop = it.crop.copy(perspectiveEnabled = enabled)) }
    }

    fun selectAspectPreset(preset: CropAspectPreset) {
        val imgW = _uiState.value.previewBitmap?.width ?: _uiState.value.project.sourceWidthPx.coerceAtLeast(1)
        val imgH = _uiState.value.previewBitmap?.height ?: _uiState.value.project.sourceHeightPx.coerceAtLeast(1)
        val nextQuad = CropAndBoundaryEngine.buildQuadForAspectPreset(preset, imgW, imgH)
        commitEdit {
            it.copy(
                crop = it.crop.copy(
                    aspectPreset = preset,
                    quad = nextQuad,
                    perspectiveEnabled = preset == CropAspectPreset.FREE
                )
            )
        }
    }

    fun resetCrop() {
        commitEdit {
            it.copy(
                crop = it.crop.copy(
                    quad = PerspectiveQuad.FULL,
                    aspectPreset = CropAspectPreset.FREE,
                    straightenDegrees = 0f
                )
            )
        }
    }

    fun rotate90(clockwise: Boolean = true) {
        commitEdit(renderImmediately = true) { p ->
            val delta = if (clockwise) 90 else -90
            val next = ((p.crop.rotationDegrees + delta) % 360 + 360) % 360
            p.copy(crop = p.crop.copy(rotationDegrees = next))
        }
    }

    fun toggleFlipHorizontal() {
        commitEdit(renderImmediately = true) { p ->
            p.copy(crop = p.crop.copy(flipHorizontal = !p.crop.flipHorizontal))
        }
    }

    fun toggleFlipVertical() {
        commitEdit(renderImmediately = true) { p ->
            p.copy(crop = p.crop.copy(flipVertical = !p.crop.flipVertical))
        }
    }

    fun setStraightenDegrees(degrees: Float) {
        commitEdit { p ->
            p.copy(crop = p.crop.copy(straightenDegrees = degrees.coerceIn(-45f, 45f)))
        }
    }

    // --- Photo Adjustments & Filters ---

    fun updateAdjustments(transform: (PhotoAdjustments) -> PhotoAdjustments) {
        commitEdit { p -> p.copy(adjustments = transform(p.adjustments)) }
    }

    fun selectFilterPreset(preset: EditorFilterPreset) {
        commitEdit(renderImmediately = true) { p ->
            p.copy(adjustments = p.adjustments.copy(filterPreset = preset))
        }
    }

    fun resetAdjustments() {
        commitEdit(renderImmediately = true) { p -> p.copy(adjustments = PhotoAdjustments()) }
    }

    // --- Background Editing ---

    fun updateBackground(transform: (BackgroundSettings) -> BackgroundSettings) {
        commitEdit(renderImmediately = true) { p ->
            val nextBg = transform(p.background)
            val nextExport = if (
                nextBg.mode == EditorBackgroundMode.TRANSPARENT &&
                !p.exportSettings.format.supportsTransparency
            ) {
                p.exportSettings.copy(format = EditorExportFormat.PNG)
            } else {
                p.exportSettings
            }
            p.copy(background = nextBg, exportSettings = nextExport)
        }
    }

    // --- Eraser & Annotation Brush ---

    fun setBrushMode(mode: BrushStrokeMode) {
        _uiState.update { it.copy(activeBrushMode = mode) }
    }

    fun setBrushRadius(radius: Float) {
        _uiState.update { it.copy(activeBrushRadius = radius.coerceIn(0.01f, 0.12f)) }
    }

    fun setBrushColor(colorArgb: Long) {
        _uiState.update { it.copy(activeBrushColorArgb = colorArgb) }
    }

    fun addBrushStroke(points: List<EditorPoint>) {
        if (points.isEmpty()) return
        val state = _uiState.value
        val stroke = EditorBrushStroke(
            id = "stroke_${System.currentTimeMillis()}",
            mode = state.activeBrushMode,
            radiusNormalized = state.activeBrushRadius,
            colorArgb = state.activeBrushColorArgb,
            points = points
        )
        commitEdit(renderImmediately = true) { p ->
            p.copy(brushStrokes = p.brushStrokes + stroke)
        }
    }

    fun clearBrushStrokes() {
        commitEdit(renderImmediately = true) { p -> p.copy(brushStrokes = emptyList()) }
    }

    // --- Text & Annotation Layers ---

    fun addTextLayer(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val layer = TextAnnotationLayer(
            id = "txt_${System.currentTimeMillis()}",
            text = clean
        )
        commitEdit(renderImmediately = true) { p ->
            p.copy(textLayers = p.textLayers + layer)
        }
        _uiState.update { it.copy(selectedTextLayerId = layer.id) }
    }

    fun selectTextLayer(id: String?) {
        _uiState.update { it.copy(selectedTextLayerId = id) }
    }

    fun updateTextLayer(id: String, transform: (TextAnnotationLayer) -> TextAnnotationLayer) {
        commitEdit { p ->
            p.copy(textLayers = p.textLayers.map { if (it.id == id) transform(it) else it })
        }
    }

    fun moveTextLayer(id: String, normalizedX: Float, normalizedY: Float) {
        updateTextLayer(id) {
            it.copy(
                normalizedX = normalizedX.coerceIn(0.05f, 0.95f),
                normalizedY = normalizedY.coerceIn(0.05f, 0.95f)
            )
        }
    }

    fun removeTextLayer(id: String) {
        commitEdit(renderImmediately = true) { p ->
            p.copy(textLayers = p.textLayers.filterNot { it.id == id })
        }
        _uiState.update {
            if (it.selectedTextLayerId == id) it.copy(selectedTextLayerId = null) else it
        }
    }

    // --- DPI & Physical Dimensions ---

    fun setDpiOperationMode(mode: DpiOperationMode) {
        val w = _uiState.value.previewBitmap?.width ?: _uiState.value.project.sourceWidthPx.coerceAtLeast(1)
        val h = _uiState.value.previewBitmap?.height ?: _uiState.value.project.sourceHeightPx.coerceAtLeast(1)
        commitEdit(renderImmediately = false) { p ->
            val updated = p.dpiSettings.copy(
                operationMode = mode,
                useCustomOutputSize = mode == DpiOperationMode.RESAMPLE_PIXELS
            )
            p.copy(
                dpiSettings = DpiDimensionCalculator.updateSettingsFromDpi(updated, updated.dpi, w, h)
            )
        }
    }

    fun setDpiValue(newDpi: Int) {
        val w = _uiState.value.previewBitmap?.width ?: _uiState.value.project.sourceWidthPx.coerceAtLeast(1)
        val h = _uiState.value.previewBitmap?.height ?: _uiState.value.project.sourceHeightPx.coerceAtLeast(1)
        commitEdit(renderImmediately = false) { p ->
            p.copy(
                dpiSettings = DpiDimensionCalculator.updateSettingsFromDpi(p.dpiSettings, newDpi, w, h)
            )
        }
    }

    fun setPhysicalUnit(unit: PhysicalUnit) {
        commitEdit(renderImmediately = false) { p ->
            p.copy(dpiSettings = DpiDimensionCalculator.switchUnit(p.dpiSettings, unit))
        }
    }

    fun setPhysicalWidth(width: Double) {
        commitEdit(renderImmediately = false) { p ->
            p.copy(
                dpiSettings = DpiDimensionCalculator.updateSettingsFromPhysicalWidth(p.dpiSettings, width)
            )
        }
    }

    fun setPhysicalHeight(height: Double) {
        commitEdit(renderImmediately = false) { p ->
            p.copy(
                dpiSettings = DpiDimensionCalculator.updateSettingsFromPhysicalHeight(p.dpiSettings, height)
            )
        }
    }

    fun setOutputPixels(widthPx: Int?, heightPx: Int?) {
        commitEdit(renderImmediately = false) { p ->
            p.copy(
                dpiSettings = DpiDimensionCalculator.updateSettingsFromPixels(p.dpiSettings, widthPx, heightPx)
            )
        }
    }

    fun toggleAspectRatioLock() {
        commitEdit(renderImmediately = false) { p ->
            p.copy(dpiSettings = p.dpiSettings.copy(lockAspectRatio = !p.dpiSettings.lockAspectRatio))
        }
    }

    // --- Configurable Exam Presets ---

    fun applyExamPreset(preset: ExamDocumentPreset) {
        val imgW = _uiState.value.previewBitmap?.width ?: _uiState.value.project.sourceWidthPx.coerceAtLeast(1)
        val imgH = _uiState.value.previewBitmap?.height ?: _uiState.value.project.sourceHeightPx.coerceAtLeast(1)
        val targetW = preset.computedWidthPx
        val targetH = preset.computedHeightPx
        val nextQuad = CropAndBoundaryEngine.buildQuadForAspectPreset(preset.aspectPreset, imgW, imgH)

        commitEdit(renderImmediately = true) { p ->
            p.copy(
                activePresetId = preset.id,
                crop = p.crop.copy(
                    aspectPreset = preset.aspectPreset,
                    quad = if (preset.aspectPreset != CropAspectPreset.FREE) nextQuad else p.crop.quad
                ),
                background = p.background.copy(mode = preset.backgroundRequirement),
                dpiSettings = DpiDimensionSettings(
                    dpi = preset.dpi,
                    unit = preset.unit,
                    physicalWidth = preset.widthPhysical,
                    physicalHeight = preset.heightPhysical,
                    outputWidthPx = targetW,
                    outputHeightPx = targetH,
                    lockAspectRatio = true,
                    operationMode = DpiOperationMode.RESAMPLE_PIXELS,
                    useCustomOutputSize = true
                ),
                exportSettings = p.exportSettings.copy(
                    format = preset.acceptedFormats.firstOrNull() ?: EditorExportFormat.JPEG,
                    targetFileSizeEnabled = true,
                    targetSizeValue = preset.maxFileSizeKb.toDouble(),
                    targetSizeUnit = TargetSizeUnit.KB,
                    minFileSizeKb = preset.minFileSizeKb
                )
            )
        }
        _uiState.update {
            it.copy(
                statusMessage = "Applied '${preset.name}' (${targetW}×${targetH} px @ ${preset.dpi} DPI, max ${preset.maxFileSizeKb} KB). Verify against official notice."
            )
        }
    }

    fun saveCustomPreset(preset: ExamDocumentPreset) {
        viewModelScope.launch {
            val updated = repository.saveCustomPreset(preset)
            _uiState.update {
                it.copy(
                    presets = updated,
                    statusMessage = "Saved custom preset '${preset.name}'."
                )
            }
            applyExamPreset(preset)
        }
    }

    fun deleteCustomPreset(presetId: String) {
        viewModelScope.launch {
            val updated = repository.deleteCustomPreset(presetId)
            _uiState.update { it.copy(presets = updated) }
        }
    }

    // --- Export & File Size Optimizer ---

    fun updateExportSettings(transform: (CompressionExportSettings) -> CompressionExportSettings) {
        commitEdit(renderImmediately = false) { p ->
            p.copy(exportSettings = transform(p.exportSettings))
        }
    }

    fun setExportFormat(format: EditorExportFormat) {
        updateExportSettings { it.copy(format = format) }
    }

    fun addExtraPdfImage(uri: Uri) {
        updateExportSettings {
            it.copy(additionalPdfImageUris = (it.additionalPdfImageUris + uri.toString()).distinct())
        }
    }

    fun clearExtraPdfImages() {
        updateExportSettings { it.copy(additionalPdfImageUris = emptyList()) }
    }

    /**
     * Renders the currently edited photo directly into an app-private handoff file and invokes
     * [onReady] with its URI, physical dimensions in mm, and configured DPI for Print Studio.
     */
    fun preparePrintStudioHandoff(
        onReady: (uri: String, widthMm: Double, heightMm: Double, dpi: Int) -> Unit
    ) {
        val state = _uiState.value
        val project = state.project
        if (project.sourceUriString.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Please capture or select a photo first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExporting = true,
                    exportProgress = 0.4f,
                    exportStatusText = "Opening edited photo in Print Studio…",
                    errorMessage = null
                )
            }
            runCatching {
                exportEngine.renderHandoffPngForPrintStudio(project)
            }.onSuccess { handoffFile ->
                val summary = state.dpiSummary
                val widthMm = summary.printWidthMm.takeIf { it in 10.0..300.0 } ?: 35.0
                val heightMm = summary.printHeightMm.takeIf { it in 10.0..300.0 } ?: 45.0
                _uiState.update {
                    it.copy(isExporting = false, exportProgress = 0f, exportStatusText = "")
                }
                onReady(Uri.fromFile(handoffFile).toString(), widthMm, heightMm, summary.dpi)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportProgress = 0f,
                        exportStatusText = "",
                        errorMessage = err.localizedMessage ?: "Failed to hand off photo to Print Studio."
                    )
                }
            }
        }
    }

    fun startExport() {
        if (_uiState.value.isExporting) return
        val project = _uiState.value.project
        if (project.sourceUriString.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Please capture or select an image first.") }
            return
        }

        activeExportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExporting = true,
                    exportProgress = 0.05f,
                    exportStatusText = "Preparing export…",
                    errorMessage = null,
                    statusMessage = null
                )
            }
            try {
                val result = exportEngine.exportProject(project) { progress, label ->
                    _uiState.update {
                        it.copy(exportProgress = progress, exportStatusText = label)
                    }
                }
                val updatedHistory = repository.appendExportHistory(result.historyRecord)
                repository.saveProjectSnapshot(project)
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportProgress = 1f,
                        exportStatusText = "",
                        lastExportResult = result,
                        exportHistory = updatedHistory,
                        statusMessage = "Exported ${result.historyRecord.fileName} (${result.historyRecord.widthPx}×${result.historyRecord.heightPx} px @ ${result.historyRecord.dpi} DPI)"
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportProgress = 0f,
                        exportStatusText = "",
                        statusMessage = "Export cancelled."
                    )
                }
                throw ce
            } catch (oom: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        errorMessage = "Not enough memory for this resolution. Try lower output pixels or DPI."
                    )
                }
            } catch (err: Exception) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        errorMessage = err.localizedMessage ?: "Export failed."
                    )
                }
            }
        }
    }

    fun cancelExport() {
        activeExportJob?.cancel()
        activeExportJob = null
    }

    fun saveLastExportToDevice() {
        val export = _uiState.value.lastExportResult ?: return
        viewModelScope.launch {
            runCatching {
                exportEngine.saveToDeviceMediaStore(export.outputFile, export.historyRecord.format)
            }.onSuccess {
                _uiState.update {
                    it.copy(statusMessage = "Saved ${export.outputFile.name} to device storage.")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.localizedMessage ?: "Failed to save to device storage.")
                }
            }
        }
    }

    fun copyLastExportToSaf(destUri: Uri) {
        val export = _uiState.value.lastExportResult ?: return
        viewModelScope.launch {
            runCatching {
                exportEngine.copyExportToSafUri(export.outputFile, destUri)
            }.onSuccess {
                _uiState.update {
                    it.copy(statusMessage = "Saved copy to chosen folder.")
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.localizedMessage ?: "Failed to save file.")
                }
            }
        }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private fun commitEdit(
        renderImmediately: Boolean = false,
        transform: (PhotoEditProject) -> PhotoEditProject
    ) {
        val next = transform(_uiState.value.project)
        history.commit(next)
        syncProjectState(next, renderImmediately = renderImmediately)
    }

    private fun syncProjectState(project: PhotoEditProject, renderImmediately: Boolean) {
        _uiState.update {
            it.copy(
                project = project,
                canUndo = history.canUndo,
                canRedo = history.canRedo
            )
        }
        if (project.sourceUriString.isNotBlank()) {
            schedulePreviewRender(project, immediate = renderImmediately)
        }
    }

    private fun schedulePreviewRender(project: PhotoEditProject, immediate: Boolean) {
        previewRenderJob?.cancel()
        previewRenderJob = viewModelScope.launch {
            if (!immediate) delay(90)
            _uiState.update { it.copy(isRenderingPreview = true) }
            runCatching {
                val includeCrop = _uiState.value.activeTool != EditorToolTab.CROP
                exportEngine.renderPreviewBitmap(
                    project = project,
                    includeCropQuad = includeCrop,
                    maxPreviewDim = 1280
                )
            }.onSuccess { (bmp, warnings) ->
                val oldBmp = _uiState.value.previewBitmap
                _uiState.update {
                    it.copy(
                        previewBitmap = bmp,
                        previewWarnings = warnings,
                        isRenderingPreview = false
                    )
                }
                if (oldBmp != null && oldBmp !== bmp && !oldBmp.isRecycled) {
                    oldBmp.recycle()
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(
                        isRenderingPreview = false,
                        errorMessage = err.localizedMessage ?: "Preview rendering failed."
                    )
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        previewRenderJob?.cancel()
        activeExportJob?.cancel()
        _uiState.value.previewBitmap?.let { if (!it.isRecycled) it.recycle() }
        exportEngine.deleteSessionImport(activeSessionImportUri)
    }
}
