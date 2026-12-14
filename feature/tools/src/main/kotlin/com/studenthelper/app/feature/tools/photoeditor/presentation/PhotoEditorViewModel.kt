package com.studenthelper.app.feature.tools.photoeditor.presentation

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.feature.tools.ToolsStrings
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
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorToolTab
import com.studenthelper.app.feature.tools.photoeditor.domain.ExportHistoryRecord
import com.studenthelper.app.feature.tools.photoeditor.domain.PerspectiveQuad
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoAdjustments
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoEditProject
import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import com.studenthelper.app.feature.tools.photoeditor.domain.TargetSizeUnit
import com.studenthelper.app.feature.tools.photoeditor.domain.TextAnnotationLayer
import com.studenthelper.app.feature.tools.photoeditor.dpi.DpiDimensionCalculator
import com.studenthelper.app.feature.tools.photoeditor.dpi.DpiMetricsSummary
import com.studenthelper.app.feature.tools.photoeditor.export.EditorExportResult
import com.studenthelper.app.feature.tools.photoeditor.export.EditorPreviewFrame
import com.studenthelper.app.feature.tools.photoeditor.export.PhotoEditorExportEngine
import com.studenthelper.app.feature.tools.photoeditor.export.PhotoEditorPreviewPipeline
import com.studenthelper.app.feature.tools.photoeditor.filters.PhotoAdjustmentEngine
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

@Immutable
data class PhotoEditorUiState(
    val project: PhotoEditProject = PhotoEditProject(),
    val activeTool: EditorToolTab = EditorToolTab.CROP,
    val previewFrame: EditorPreviewFrame? = null,
    val dpiSummary: DpiMetricsSummary = DpiDimensionCalculator.evaluateOutputMetrics(1, 1, DpiDimensionSettings()),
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
}

@HiltViewModel
class PhotoEditorViewModel @Inject constructor(
    private val previewPipeline: PhotoEditorPreviewPipeline,
    private val exportEngine: PhotoEditorExportEngine,
    private val repository: PhotoEditorRepository,
    private val strings: ToolsStrings
) : ViewModel() {

    private val history = EditHistoryStack(PhotoEditProject())
    private var previewRenderJob: Job? = null
    private var activeExportJob: Job? = null
    private var initialUriLoaded: String? = null
    private var lastAttemptedUri: Uri? = null
    private var activeSessionImportUri: String? = null

    private val _uiState = MutableStateFlow(PhotoEditorUiState())
    val uiState: StateFlow<PhotoEditorUiState> = _uiState.asStateFlow()

    // Narrow high-frequency gesture channels — observed ONLY by leaf composables (Draw/graphicsLayer phase)
    // so dragging crop handles, sliders, or text triggers ZERO recompositions of PhotoEditorScreen!
    private val _liveQuad = MutableStateFlow<PerspectiveQuad?>(null)
    val liveQuad: StateFlow<PerspectiveQuad?> = _liveQuad.asStateFlow()

    private val _liveStraightenDegrees = MutableStateFlow<Float?>(null)
    val liveStraightenDegrees: StateFlow<Float?> = _liveStraightenDegrees.asStateFlow()

    private val _liveAdjustments = MutableStateFlow<PhotoAdjustments?>(null)
    val liveAdjustments: StateFlow<PhotoAdjustments?> = _liveAdjustments.asStateFlow()

    private val _liveTextLayers = MutableStateFlow<List<TextAnnotationLayer>?>(null)
    val liveTextLayers: StateFlow<List<TextAnnotationLayer>?> = _liveTextLayers.asStateFlow()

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
        clearLiveGestures()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRenderingPreview = true,
                    showCameraRetake = false,
                    errorMessage = null,
                    canRetryImport = false,
                    statusMessage = strings.get(CoreUiR.string.editor_status_importing)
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
                previewPipeline.clear()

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
                syncProjectState(
                    project = freshProject,
                    forceRenderPreview = true,
                    renderImmediately = true
                )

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
        // Re-render Stage 2 geometry when entering or leaving CROP mode (crop mode shows uncropped frame)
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
        commitEdit(renderPreview = false) { it.copy(displayName = name.take(48)) }
    }

    fun undo() {
        val prev = history.undo() ?: return
        clearLiveGestures()
        val needsRender = previewPipeline.needsPreviewBitmapUpdate(
            oldProject = _uiState.value.project,
            newProject = prev,
            inCropMode = _uiState.value.activeTool == EditorToolTab.CROP
        )
        syncProjectState(prev, forceRenderPreview = needsRender, renderImmediately = true)
    }

    fun redo() {
        val next = history.redo() ?: return
        clearLiveGestures()
        val needsRender = previewPipeline.needsPreviewBitmapUpdate(
            oldProject = _uiState.value.project,
            newProject = next,
            inCropMode = _uiState.value.activeTool == EditorToolTab.CROP
        )
        syncProjectState(next, forceRenderPreview = needsRender, renderImmediately = true)
    }

    fun resetAllEdits() {
        clearLiveGestures()
        val current = _uiState.value.project
        if (current.sourceUriString.isBlank()) return
        val resetDpi = DpiDimensionCalculator.updateSettingsFromDpi(
            current = DpiDimensionSettings(dpi = 300, operationMode = DpiOperationMode.METADATA_ONLY),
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
        history.commit(clean)
        _uiState.update {
            it.copy(
                selectedTextLayerId = null,
                statusMessage = strings.get(CoreUiR.string.editor_status_reset)
            )
        }
        syncProjectState(clean, forceRenderPreview = true, renderImmediately = true)
    }

    // --- Smart Document Detection & 4-Corner Crop ---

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
                val updated = _uiState.value.project.copy(
                    crop = _uiState.value.project.crop.copy(
                        quad = result.quad,
                        perspectiveEnabled = true,
                        aspectPreset = CropAspectPreset.FREE
                    )
                )
                history.commit(updated)
                _uiState.update {
                    it.copy(
                        isDetectingBoundary = false,
                        statusMessage = if (result.detectedAutomatic) {
                            "Document boundaries detected (${(result.confidence * 100).toInt()}% confidence). Drag corners to fine-tune."
                        } else {
                            "No sharp document border found — adjust the 4 corner handles manually."
                        }
                    )
                }
                val needsRender = _uiState.value.activeTool != EditorToolTab.CROP
                syncProjectState(updated, forceRenderPreview = needsRender, renderImmediately = true)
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

    /**
     * Zero-bitmap-allocation, zero-screen-recomposition live crop handle update during pointer drag.
     * Emits ONLY to [_liveQuad], which is read inside `onDrawBehind` in CropHandlesOverlay.
     */
    fun updateCropCornerLive(corner: QuadCorner, normalizedPoint: EditorPoint) {
        val state = _uiState.value
        val currentQuad = _liveQuad.value ?: state.project.crop.quad
        val imgW = state.previewFrame?.width ?: state.project.sourceWidthPx.coerceAtLeast(1)
        val imgH = state.previewFrame?.height ?: state.project.sourceHeightPx.coerceAtLeast(1)
        val lockedRatio = state.project.crop.aspectPreset.ratioWidthToHeight
        val nextQuad = CropAndBoundaryEngine.updateQuadCorner(
            quad = currentQuad,
            corner = corner,
            newPoint = normalizedPoint,
            lockedAspectRatio = lockedRatio,
            imageWidth = imgW,
            imageHeight = imgH
        )
        _liveQuad.value = nextQuad
    }

    fun commitCropCornerGesture() {
        val live = _liveQuad.value ?: return
        val next = _uiState.value.project.copy(
            crop = _uiState.value.project.crop.copy(quad = live)
        )
        history.commit(next)
        _liveQuad.value = null
        _uiState.update {
            it.copy(
                project = next,
                canUndo = history.canUndo,
                canRedo = history.canRedo
            )
        }
    }

    fun setPerspectiveEnabled(enabled: Boolean) {
        val inCrop = _uiState.value.activeTool == EditorToolTab.CROP
        commitEdit(renderPreview = !inCrop) { it.copy(crop = it.crop.copy(perspectiveEnabled = enabled)) }
    }

    fun selectAspectPreset(preset: CropAspectPreset) {
        val imgW = _uiState.value.previewFrame?.width ?: _uiState.value.project.sourceWidthPx.coerceAtLeast(1)
        val imgH = _uiState.value.previewFrame?.height ?: _uiState.value.project.sourceHeightPx.coerceAtLeast(1)
        val nextQuad = CropAndBoundaryEngine.buildQuadForAspectPreset(preset, imgW, imgH)
        val inCrop = _uiState.value.activeTool == EditorToolTab.CROP
        commitEdit(renderPreview = !inCrop) {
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
        val inCrop = _uiState.value.activeTool == EditorToolTab.CROP
        val hadStraighten = _uiState.value.project.crop.straightenDegrees != 0f
        _liveQuad.value = null
        _liveStraightenDegrees.value = null
        commitEdit(renderPreview = !inCrop || hadStraighten, renderImmediately = true) {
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
        commitEdit(renderPreview = true, renderImmediately = true) { p ->
            val delta = if (clockwise) 90 else -90
            val next = ((p.crop.rotationDegrees + delta) % 360 + 360) % 360
            p.copy(crop = p.crop.copy(rotationDegrees = next))
        }
    }

    fun toggleFlipHorizontal() {
        commitEdit(renderPreview = true, renderImmediately = true) { p ->
            p.copy(crop = p.crop.copy(flipHorizontal = !p.crop.flipHorizontal))
        }
    }

    fun toggleFlipVertical() {
        commitEdit(renderPreview = true, renderImmediately = true) { p ->
            p.copy(crop = p.crop.copy(flipVertical = !p.crop.flipVertical))
        }
    }

    /**
     * Lightweight GPU-only straighten preview during slider drag — ZERO bitmap allocation,
     * ZERO disk I/O, and ZERO PhotoEditorScreen recomposition (emits only to [_liveStraightenDegrees]).
     */
    fun updateStraightenLive(degrees: Float) {
        _liveStraightenDegrees.value = degrees.coerceIn(-45f, 45f)
    }

    /**
     * Commits the final straighten angle to Undo history and renders Stage 2 geometry once on release.
     */
    fun commitStraightenGesture() {
        val live = _liveStraightenDegrees.value ?: return
        val next = _uiState.value.project.copy(
            crop = _uiState.value.project.crop.copy(straightenDegrees = live)
        )
        history.commit(next)
        syncProjectState(
            project = next,
            forceRenderPreview = true,
            renderImmediately = true,
            clearLiveStraightenAfterRender = true
        )
    }

    fun setStraightenDegrees(degrees: Float) {
        val clamped = degrees.coerceIn(-45f, 45f)
        _liveStraightenDegrees.value = null
        commitEdit(renderPreview = true, renderImmediately = true) { p ->
            p.copy(crop = p.crop.copy(straightenDegrees = clamped))
        }
    }

    // --- Photo Adjustments & Filters (GPU-accelerated + Cached CPU passes) ---

    /**
     * Live slider callback:
     * - Emits ONLY to [_liveAdjustments] (ZERO PhotoEditorScreen recomposition!).
     * - For GPU ColorMatrix params (Brightness, Contrast, Saturation, Exposure, Temperature, Tint),
     *   runs directly on GPU shader with ZERO bitmap allocation or background work.
     * - For CPU-only params (Highlights, Shadows, Sharpness, Noise Reduction), schedules a
     *   debounced (40ms) cached Stage 4 CPU pass on Dispatchers.Default.
     */
    fun updateAdjustmentsLive(transform: (PhotoAdjustments) -> PhotoAdjustments) {
        val baseProject = _uiState.value.project
        val currentAdj = _liveAdjustments.value ?: baseProject.adjustments
        val nextAdj = transform(currentAdj)
        val prevProject = baseProject.copy(adjustments = currentAdj)
        val nextProject = baseProject.copy(adjustments = nextAdj)
        val needsCpu = previewPipeline.needsPreviewBitmapUpdate(
            oldProject = prevProject,
            newProject = nextProject,
            inCropMode = _uiState.value.activeTool == EditorToolTab.CROP
        )
        _liveAdjustments.value = nextAdj
        if (needsCpu) {
            schedulePreviewRender(nextProject, immediate = false)
        }
    }

    fun commitAdjustmentGesture() {
        val live = _liveAdjustments.value ?: return
        val next = _uiState.value.project.copy(adjustments = live)
        _liveAdjustments.value = null
        if (next != history.current) {
            history.commit(next)
            _uiState.update {
                it.copy(
                    project = next,
                    canUndo = history.canUndo,
                    canRedo = history.canRedo
                )
            }
        }
    }

    /** Instant toggle / discrete button adjustment (Grayscale, B&W, Document Enhance). */
    fun updateAdjustments(transform: (PhotoAdjustments) -> PhotoAdjustments) {
        val oldProject = _uiState.value.project
        val nextProject = oldProject.copy(adjustments = transform(oldProject.adjustments))
        val needsCpu = previewPipeline.needsPreviewBitmapUpdate(
            oldProject = oldProject,
            newProject = nextProject,
            inCropMode = _uiState.value.activeTool == EditorToolTab.CROP
        )
        history.commit(nextProject)
        syncProjectState(nextProject, forceRenderPreview = needsCpu, renderImmediately = true)
    }

    fun selectFilterPreset(preset: EditorFilterPreset) {
        updateAdjustments { it.copy(filterPreset = preset) }
    }

    fun resetAdjustments() {
        val hadCpu = PhotoAdjustmentEngine.requiresCpuPixelPass(_uiState.value.project.adjustments)
        commitEdit(renderPreview = hadCpu, renderImmediately = true) { p ->
            p.copy(adjustments = PhotoAdjustments())
        }
    }

    // --- Background Editing (Cached ML Kit Mask) ---

    fun updateBackgroundLive(transform: (BackgroundSettings) -> BackgroundSettings) {
        val oldProject = _uiState.value.project
        val nextBg = transform(oldProject.background)
        val nextProject = oldProject.copy(background = nextBg)
        _uiState.update { it.copy(project = nextProject) }
        schedulePreviewRender(nextProject, immediate = false)
    }

    fun commitBackgroundGesture() {
        val current = _uiState.value.project
        if (current != history.current) {
            history.commit(current)
            _uiState.update { it.copy(canUndo = history.canUndo, canRedo = history.canRedo) }
        }
    }

    fun updateBackground(transform: (BackgroundSettings) -> BackgroundSettings) {
        commitEdit(renderPreview = true, renderImmediately = true) { p ->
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
        commitEdit(renderPreview = true, renderImmediately = true) { p ->
            p.copy(brushStrokes = p.brushStrokes + stroke)
        }
    }

    fun clearBrushStrokes() {
        commitEdit(renderPreview = true, renderImmediately = true) { p ->
            p.copy(brushStrokes = emptyList())
        }
    }

    // --- Independent GPU Text & Annotation Layers (ZERO Image Reprocessing!) ---

    fun addTextLayer(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val layer = TextAnnotationLayer(
            id = "txt_${System.currentTimeMillis()}",
            text = clean
        )
        commitEdit(renderPreview = false) { p ->
            p.copy(textLayers = p.textLayers + layer)
        }
        _uiState.update { it.copy(selectedTextLayerId = layer.id) }
    }

    fun selectTextLayer(id: String?) {
        _uiState.update { it.copy(selectedTextLayerId = id) }
    }

    /** Instant discrete text property update (font, color) — ZERO bitmap re-render. */
    fun updateTextLayer(id: String, transform: (TextAnnotationLayer) -> TextAnnotationLayer) {
        commitEdit(renderPreview = false) { p ->
            p.copy(textLayers = p.textLayers.map { if (it.id == id) transform(it) else it })
        }
    }

    /** Live 60/120 FPS slider/drag update for text size, rotation, or position — ZERO bitmap work or full-screen recomposition. */
    fun updateTextLayerLive(id: String, transform: (TextAnnotationLayer) -> TextAnnotationLayer) {
        val currentLayers = _liveTextLayers.value ?: _uiState.value.project.textLayers
        _liveTextLayers.value = currentLayers.map { if (it.id == id) transform(it) else it }
    }

    fun moveTextLayerLive(id: String, normalizedX: Float, normalizedY: Float) {
        updateTextLayerLive(id) {
            it.copy(
                normalizedX = normalizedX.coerceIn(0.05f, 0.95f),
                normalizedY = normalizedY.coerceIn(0.05f, 0.95f)
            )
        }
    }

    fun commitTextLayerGesture() {
        val live = _liveTextLayers.value ?: return
        val next = _uiState.value.project.copy(textLayers = live)
        _liveTextLayers.value = null
        if (next != history.current) {
            history.commit(next)
            _uiState.update {
                it.copy(
                    project = next,
                    canUndo = history.canUndo,
                    canRedo = history.canRedo
                )
            }
        }
    }

    fun removeTextLayer(id: String) {
        commitEdit(renderPreview = false) { p ->
            p.copy(textLayers = p.textLayers.filterNot { it.id == id })
        }
        _uiState.update {
            if (it.selectedTextLayerId == id) it.copy(selectedTextLayerId = null) else it
        }
    }

    // --- DPI & Physical Dimensions (ZERO preview bitmap re-render!) ---

    fun setDpiOperationMode(mode: DpiOperationMode) {
        val (w, h) = currentEffectivePixelDimensions()
        commitEdit(renderPreview = false) { p ->
            val updated = p.dpiSettings.copy(
                operationMode = mode,
                useCustomOutputSize = mode == DpiOperationMode.RESAMPLE_PIXELS
            )
            p.copy(dpiSettings = DpiDimensionCalculator.updateSettingsFromDpi(updated, updated.dpi, w, h))
        }
    }

    fun setDpiValue(dpi: Int) {
        val (w, h) = currentEffectivePixelDimensions()
        commitEdit(renderPreview = false) { p ->
            p.copy(dpiSettings = DpiDimensionCalculator.updateSettingsFromDpi(p.dpiSettings, dpi, w, h))
        }
    }

    fun setPhysicalUnit(unit: PhysicalUnit) {
        commitEdit(renderPreview = false) { p ->
            p.copy(dpiSettings = DpiDimensionCalculator.switchUnit(p.dpiSettings, unit))
        }
    }

    fun toggleAspectLock() {
        commitEdit(renderPreview = false) { p ->
            p.copy(dpiSettings = p.dpiSettings.copy(lockAspectRatio = !p.dpiSettings.lockAspectRatio))
        }
    }

    fun setPhysicalWidth(width: Double) {
        commitEdit(renderPreview = false) { p ->
            p.copy(dpiSettings = DpiDimensionCalculator.updateSettingsFromPhysicalWidth(p.dpiSettings, width))
        }
    }

    fun setPhysicalHeight(height: Double) {
        commitEdit(renderPreview = false) { p ->
            p.copy(dpiSettings = DpiDimensionCalculator.updateSettingsFromPhysicalHeight(p.dpiSettings, height))
        }
    }

    fun setOutputPixels(widthPx: Int?, heightPx: Int?) {
        commitEdit(renderPreview = false) { p ->
            p.copy(dpiSettings = DpiDimensionCalculator.updateSettingsFromPixels(p.dpiSettings, widthPx, heightPx))
        }
    }

    // --- Exam Photo Presets ---

    fun applyExamPreset(preset: ExamDocumentPreset) {
        val targetW = preset.computedWidthPx
        val targetH = preset.computedHeightPx
        val needsBgRender = preset.backgroundRequirement != _uiState.value.project.background.mode
        val needsCropRender = _uiState.value.activeTool != EditorToolTab.CROP
        val imgW = _uiState.value.previewFrame?.width ?: _uiState.value.project.sourceWidthPx.coerceAtLeast(1)
        val imgH = _uiState.value.previewFrame?.height ?: _uiState.value.project.sourceHeightPx.coerceAtLeast(1)

        commitEdit(renderPreview = needsBgRender || needsCropRender, renderImmediately = true) { p ->
            val nextQuad = CropAndBoundaryEngine.buildQuadForAspectPreset(preset.aspectPreset, imgW, imgH)
            p.copy(
                activePresetId = preset.id,
                crop = p.crop.copy(
                    aspectPreset = preset.aspectPreset,
                    quad = nextQuad,
                    perspectiveEnabled = preset.aspectPreset == CropAspectPreset.FREE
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
                statusMessage = strings.get(
                    CoreUiR.string.editor_status_applied_preset,
                    preset.name,
                    targetW.toString(),
                    targetH.toString(),
                    preset.dpi.toString(),
                    preset.maxFileSizeKb.toString()
                )
            )
        }
    }

    fun saveCustomPreset(preset: ExamDocumentPreset) {
        viewModelScope.launch {
            val updated = repository.saveCustomPreset(preset)
            _uiState.update {
                it.copy(
                    presets = updated,
                    statusMessage = strings.get(CoreUiR.string.editor_status_saved_preset, preset.name)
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

    // --- High-Resolution Final Export & File Size Optimizer ---

    fun updateExportSettings(transform: (CompressionExportSettings) -> CompressionExportSettings) {
        commitEdit(renderPreview = false) { p ->
            p.copy(exportSettings = transform(p.exportSettings))
        }
    }

    fun setExportFormat(format: EditorExportFormat) {
        val affectsTransparency = _uiState.value.project.background.mode == EditorBackgroundMode.TRANSPARENT &&
            format.supportsTransparency != _uiState.value.project.exportSettings.format.supportsTransparency
        commitEdit(renderPreview = affectsTransparency, renderImmediately = true) { p ->
            p.copy(exportSettings = p.exportSettings.copy(format = format))
        }
    }

    fun addExtraPdfImage(uri: Uri) {
        updateExportSettings {
            it.copy(additionalPdfImageUris = (it.additionalPdfImageUris + uri.toString()).distinct())
        }
    }

    fun clearExtraPdfImages() {
        updateExportSettings { it.copy(additionalPdfImageUris = emptyList()) }
    }

    fun preparePrintStudioHandoff(
        onReady: (uri: String, widthMm: Double, heightMm: Double, dpi: Int) -> Unit
    ) {
        val state = _uiState.value
        val project = state.project
        if (project.sourceUriString.isBlank()) {
            _uiState.update { it.copy(errorMessage = strings.get(CoreUiR.string.editor_error_pick_photo_first)) }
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
            _uiState.update { it.copy(errorMessage = strings.get(CoreUiR.string.editor_error_pick_image_first)) }
            return
        }

        activeExportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExporting = true,
                    exportProgress = 0.05f,
                    exportStatusText = "",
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
                        statusMessage = strings.get(
                            CoreUiR.string.editor_status_exported,
                            result.historyRecord.fileName,
                            result.historyRecord.widthPx.toString(),
                            result.historyRecord.heightPx.toString(),
                            "${result.historyRecord.dpi} DPI"
                        )
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportProgress = 0f,
                        exportStatusText = "",
                        statusMessage = strings.get(CoreUiR.string.editor_status_export_cancelled)
                    )
                }
                throw ce
            } catch (oom: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        errorMessage = strings.get(CoreUiR.string.editor_error_oom_resolution)
                    )
                }
            } catch (err: Exception) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        errorMessage = err.localizedMessage ?: strings.get(CoreUiR.string.editor_error_oom_resolution)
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
                    it.copy(statusMessage = strings.get(CoreUiR.string.editor_status_saved_device, export.outputFile.name))
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.localizedMessage ?: strings.get(CoreUiR.string.msg_cannot_access_file))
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
                    it.copy(statusMessage = strings.get(CoreUiR.string.editor_status_saved_copy))
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.localizedMessage ?: strings.get(CoreUiR.string.msg_cannot_access_file))
                }
            }
        }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private fun currentEffectivePixelDimensions(): Pair<Int, Int> {
        val state = _uiState.value
        val srcW = state.project.sourceWidthPx.coerceAtLeast(1)
        val srcH = state.project.sourceHeightPx.coerceAtLeast(1)
        val rotated = state.project.crop.rotationDegrees % 180 != 0
        return if (rotated) srcH to srcW else srcW to srcH
    }

    private fun computeDpiSummary(project: PhotoEditProject): DpiMetricsSummary {
        val srcW = project.sourceWidthPx.coerceAtLeast(1)
        val srcH = project.sourceHeightPx.coerceAtLeast(1)
        val rotated = project.crop.rotationDegrees % 180 != 0
        val w = if (rotated) srcH else srcW
        val h = if (rotated) srcW else srcH
        return DpiDimensionCalculator.evaluateOutputMetrics(w, h, project.dpiSettings)
    }

    private fun commitEdit(
        renderPreview: Boolean = true,
        renderImmediately: Boolean = false,
        transform: (PhotoEditProject) -> PhotoEditProject
    ) {
        val next = transform(_uiState.value.project)
        history.commit(next)
        syncProjectState(
            project = next,
            forceRenderPreview = renderPreview,
            renderImmediately = renderImmediately
        )
    }

    private fun syncProjectState(
        project: PhotoEditProject,
        forceRenderPreview: Boolean,
        renderImmediately: Boolean,
        clearLiveStraightenAfterRender: Boolean = false
    ) {
        val summary = computeDpiSummary(project)
        _uiState.update {
            it.copy(
                project = project,
                dpiSummary = summary,
                canUndo = history.canUndo,
                canRedo = history.canRedo
            )
        }
        if (forceRenderPreview && project.sourceUriString.isNotBlank()) {
            schedulePreviewRender(
                project = project,
                immediate = renderImmediately,
                clearLiveStraightenAfterRender = clearLiveStraightenAfterRender
            )
        } else if (clearLiveStraightenAfterRender) {
            _liveStraightenDegrees.value = null
        }
    }

    private fun schedulePreviewRender(
        project: PhotoEditProject,
        immediate: Boolean,
        clearLiveStraightenAfterRender: Boolean = false
    ) {
        previewRenderJob?.cancel()
        previewRenderJob = viewModelScope.launch {
            if (!immediate) delay(40)
            // Only show loading spinner for expensive operations (initial load or background segmentation)
            val showSpinner = _uiState.value.previewFrame == null ||
                project.background.mode != EditorBackgroundMode.ORIGINAL
            if (showSpinner) {
                _uiState.update { it.copy(isRenderingPreview = true) }
            }
            runCatching {
                val applyCropQuad = _uiState.value.activeTool != EditorToolTab.CROP
                previewPipeline.renderInteractivePreview(
                    project = project,
                    applyCropQuad = applyCropQuad
                )
            }.onSuccess { frame ->
                if (clearLiveStraightenAfterRender) {
                    _liveStraightenDegrees.value = null
                }
                _uiState.update {
                    it.copy(
                        previewFrame = frame,
                        previewWarnings = frame.warnings,
                        isRenderingPreview = false
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                if (clearLiveStraightenAfterRender) {
                    _liveStraightenDegrees.value = null
                }
                _uiState.update {
                    it.copy(
                        isRenderingPreview = false,
                        errorMessage = err.localizedMessage ?: "Preview rendering failed."
                    )
                }
            }
        }
    }

    private fun clearLiveGestures() {
        _liveQuad.value = null
        _liveStraightenDegrees.value = null
        _liveAdjustments.value = null
        _liveTextLayers.value = null
    }

    override fun onCleared() {
        super.onCleared()
        previewRenderJob?.cancel()
        activeExportJob?.cancel()
        previewPipeline.clearSync()
        exportEngine.deleteSessionImport(activeSessionImportUri)
    }
}
