package com.studenthelper.app.feature.tools.printstudio.presentation

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.feature.tools.ToolsStrings
import com.studenthelper.app.feature.tools.photoeditor.domain.EditHistoryStack
import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import com.studenthelper.app.feature.tools.photoeditor.dpi.DpiDimensionCalculator
import com.studenthelper.app.feature.tools.printstudio.data.PrintStudioRepository
import com.studenthelper.app.feature.tools.printstudio.domain.CuttingGuideSettings
import com.studenthelper.app.feature.tools.printstudio.domain.PageMarginsMm
import com.studenthelper.app.feature.tools.printstudio.domain.PaperOrientation
import com.studenthelper.app.feature.tools.printstudio.domain.PaperSizePreset
import com.studenthelper.app.feature.tools.printstudio.domain.PrintColorMode
import com.studenthelper.app.feature.tools.printstudio.domain.PrintExportFormat
import com.studenthelper.app.feature.tools.printstudio.domain.PrintPhotoObject
import com.studenthelper.app.feature.tools.printstudio.domain.PrintPhotoSizePreset
import com.studenthelper.app.feature.tools.printstudio.domain.PrintProject
import com.studenthelper.app.feature.tools.printstudio.domain.PrintQualityOption
import com.studenthelper.app.feature.tools.printstudio.domain.PrintStudioToolTab
import com.studenthelper.app.feature.tools.printstudio.domain.SavedPrintProjectSummary
import com.studenthelper.app.feature.tools.printstudio.engine.ActiveSnapGuide
import com.studenthelper.app.feature.tools.printstudio.engine.AutoArrangeCapacity
import com.studenthelper.app.feature.tools.printstudio.engine.LayoutValidationReport
import com.studenthelper.app.feature.tools.printstudio.engine.PhotoAlignAction
import com.studenthelper.app.feature.tools.printstudio.engine.PhotoDistributeAction
import com.studenthelper.app.feature.tools.printstudio.engine.PrintLayoutEngine
import com.studenthelper.app.feature.tools.printstudio.engine.PrintResolutionCalculator
import com.studenthelper.app.feature.tools.printstudio.engine.SheetResolutionReport
import com.studenthelper.app.feature.tools.printstudio.export.PrintExportResult
import com.studenthelper.app.feature.tools.printstudio.export.PrintSheetExporter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlin.math.max

data class PrintStudioUiState(
    val project: PrintProject = PrintProject(),
    val selectedPhotoIds: Set<String> = emptySet(),
    val multiSelectMode: Boolean = false,
    val clipboard: List<PrintPhotoObject> = emptyList(),
    val activeTab: PrintStudioToolTab = PrintStudioToolTab.AUTO_ARRANGE,
    val isPrintPreviewMode: Boolean = false,
    val thumbnails: Map<String, Bitmap> = emptyMap(),
    val activeSnapGuides: List<ActiveSnapGuide> = emptyList(),
    val resolutionReport: SheetResolutionReport = PrintResolutionCalculator.evaluateSheet(
        PrintProject().paper,
        PrintProject().dpi,
        emptyList()
    ),
    val validationReport: LayoutValidationReport = LayoutValidationReport(emptyList(), emptyList()),
    val autoArrangeCapacity: AutoArrangeCapacity = PrintLayoutEngine.calculateCapacity(
        paper = PrintProject().paper,
        photoWidthMm = 35.0,
        photoHeightMm = 45.0,
        horizontalSpacingMm = 3.0,
        verticalSpacingMm = 3.0,
        allowRotate90ForBestFit = true
    ),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isExporting: Boolean = false,
    val exportProgress: Float = 0f,
    val exportStatusText: String = "",
    val lastExportResult: PrintExportResult? = null,
    val pendingPrintPdfFile: File? = null,
    val savedProjects: List<SavedPrintProjectSummary> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val primarySelectedPhoto: PrintPhotoObject?
        get() = project.photos.firstOrNull { it.id in selectedPhotoIds }
}

@HiltViewModel
class PrintStudioViewModel @Inject constructor(
    private val exporter: PrintSheetExporter,
    private val repository: PrintStudioRepository,
    private val strings: ToolsStrings
) : ViewModel() {

    private var history = EditHistoryStack(PrintProject())
    private var exportJob: Job? = null
    private var initialUriConsumed: String? = null

    private val _uiState = MutableStateFlow(PrintStudioUiState())
    val uiState: StateFlow<PrintStudioUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            exporter.cleanupTempFiles()
            refreshSavedProjects()
        }
        recomputeDerivedMetrics(_uiState.value.project)
    }

    fun initializeFromIncomingUri(
        imageUriString: String?,
        initialWidthMm: Double? = null,
        initialHeightMm: Double? = null,
        initialDpi: Int? = null
    ) {
        if (imageUriString.isNullOrBlank() || imageUriString == initialUriConsumed) return
        initialUriConsumed = imageUriString

        viewModelScope.launch {
            val baseProject = _uiState.value.project.let { curr ->
                curr.copy(
                    defaultPhotoWidthMm = initialWidthMm?.takeIf { it >= 5.0 } ?: curr.defaultPhotoWidthMm,
                    defaultPhotoHeightMm = initialHeightMm?.takeIf { it >= 5.0 } ?: curr.defaultPhotoHeightMm,
                    dpi = initialDpi?.coerceIn(72, 1200) ?: curr.dpi
                )
            }
            val imported = runCatching {
                exporter.importSafePhoto(Uri.parse(imageUriString))
            }.getOrNull()
            val resolvedUriStr = imported?.internalUri?.toString() ?: imageUriString
            val srcW = imported?.widthPx ?: 0
            val srcH = imported?.heightPx ?: 0

            val firstPhoto = PrintPhotoObject(
                id = "photo_${UUID.randomUUID().toString().take(8)}",
                sourceUriString = resolvedUriStr,
                label = imported?.displayName ?: "Photo 1",
                sourceWidthPx = srcW,
                sourceHeightPx = srcH,
                xMm = baseProject.paper.printableRectMm.leftMm,
                yMm = baseProject.paper.printableRectMm.topMm,
                widthMm = baseProject.defaultPhotoWidthMm,
                heightMm = baseProject.defaultPhotoHeightMm
            )

            // Automatically arrange maximum fitting copies on initial handoff so user gets an instant print sheet
            val arranged = PrintLayoutEngine.autoArrange(
                paper = baseProject.paper,
                templatePhoto = firstPhoto,
                photoWidthMm = baseProject.defaultPhotoWidthMm,
                photoHeightMm = baseProject.defaultPhotoHeightMm,
                requestedCount = null,
                horizontalSpacingMm = baseProject.horizontalSpacingMm,
                verticalSpacingMm = baseProject.verticalSpacingMm,
                cuttingMarginMm = baseProject.cuttingGuides.cuttingMarginMm,
                allowRotate90ForBestFit = true
            )
            val updated = baseProject.copy(
                photos = if (arranged.photos.isNotEmpty()) arranged.photos else listOf(firstPhoto)
            )
            commitProject(
                next = updated,
                newSelection = updated.photos.firstOrNull()?.let { setOf(it.id) } ?: emptySet(),
                status = "Loaded photo and auto-arranged ${updated.photos.size} copies on ${updated.paper.preset.label}."
            )
            loadMissingThumbnails(updated)
        }
    }

    fun selectTab(tab: PrintStudioToolTab) {
        _uiState.update { it.copy(activeTab = tab, errorMessage = null) }
    }

    fun setPrintPreviewMode(enabled: Boolean) {
        _uiState.update { it.copy(isPrintPreviewMode = enabled, activeSnapGuides = emptyList()) }
    }

    fun renameProject(name: String) {
        val trimmed = name.trim().ifBlank { "Passport_Sheet" }
        commitProject(_uiState.value.project.copy(name = trimmed))
    }

    fun toggleMultiSelectMode() {
        _uiState.update { state ->
            val nextMode = !state.multiSelectMode
            val nextSelection = if (!nextMode && state.selectedPhotoIds.size > 1) {
                setOf(state.selectedPhotoIds.first())
            } else {
                state.selectedPhotoIds
            }
            state.copy(multiSelectMode = nextMode, selectedPhotoIds = nextSelection)
        }
    }

    fun selectPhoto(photoId: String?) {
        _uiState.update { state ->
            if (photoId == null) {
                state.copy(selectedPhotoIds = emptySet())
            } else if (state.multiSelectMode) {
                val toggled = if (photoId in state.selectedPhotoIds) {
                    state.selectedPhotoIds - photoId
                } else {
                    state.selectedPhotoIds + photoId
                }
                state.copy(selectedPhotoIds = toggled)
            } else {
                state.copy(selectedPhotoIds = setOf(photoId))
            }
        }
    }

    fun selectAllPhotos() {
        _uiState.update { state ->
            state.copy(
                multiSelectMode = true,
                selectedPhotoIds = state.project.photos.map { it.id }.toSet()
            )
        }
    }

    fun addPhotosFromUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val current = _uiState.value.project
            val printable = current.paper.printableRectMm
            val existing = current.photos.toMutableList()
            val addedIds = mutableSetOf<String>()
            var nextZ = (existing.maxOfOrNull { it.zIndex } ?: -1) + 1

            var failedCount = 0
            uris.forEachIndexed { idx, uri ->
                val imported = runCatching { exporter.importSafePhoto(uri) }.getOrNull()
                if (imported == null) {
                    failedCount++
                    return@forEachIndexed
                }
                val uriStr = imported.internalUri.toString()
                val srcW = imported.widthPx
                val srcH = imported.heightPx
                val offset = (existing.size + idx) % 6 * 4.0
                val objW = current.defaultPhotoWidthMm
                val objH = current.defaultPhotoHeightMm
                val x = (printable.leftMm + offset).coerceIn(
                    printable.leftMm,
                    max(printable.leftMm, printable.rightMm - objW)
                )
                val y = (printable.topMm + offset).coerceIn(
                    printable.topMm,
                    max(printable.topMm, printable.bottomMm - objH)
                )
                val id = "photo_${UUID.randomUUID().toString().take(8)}"
                existing.add(
                    PrintPhotoObject(
                        id = id,
                        sourceUriString = uriStr,
                        label = imported.displayName.ifBlank { "Photo ${existing.size + 1}" },
                        sourceWidthPx = srcW,
                        sourceHeightPx = srcH,
                        xMm = x,
                        yMm = y,
                        widthMm = objW,
                        heightMm = objH,
                        zIndex = nextZ++
                    )
                )
                addedIds.add(id)
            }

            if (addedIds.isEmpty()) {
                _uiState.update {
                    it.copy(errorMessage = strings.get(CoreUiR.string.print_error_cannot_access_images))
                }
                return@launch
            }
            val updated = current.copy(photos = existing)
            val statusMsg = if (failedCount > 0) {
                "Added ${addedIds.size} photo(s); $failedCount could not be read."
            } else {
                "Added ${addedIds.size} photo(s) to sheet."
            }
            commitProject(
                next = updated,
                newSelection = setOf(addedIds.last()),
                status = statusMsg
            )
            loadMissingThumbnails(updated)
        }
    }

    fun duplicateSelected() {
        val state = _uiState.value
        val targets = state.project.photos.filter { it.id in state.selectedPhotoIds }
            .ifEmpty { state.project.photos.lastOrNull()?.let(::listOf) ?: emptyList() }
        if (targets.isEmpty()) return

        val printable = state.project.paper.printableRectMm
        var nextZ = (state.project.photos.maxOfOrNull { it.zIndex } ?: 0) + 1
        val copies = targets.map { src ->
            val proposedX = (src.xMm + src.widthMm + state.project.horizontalSpacingMm)
                .let { candidate ->
                    if (candidate + src.widthMm <= printable.rightMm + 0.1) candidate
                    else printable.leftMm + 4.0
                }
            val proposedY = if (proposedX == printable.leftMm + 4.0) {
                (src.yMm + src.heightMm + state.project.verticalSpacingMm)
                    .coerceAtMost(max(printable.topMm, printable.bottomMm - src.heightMm))
            } else {
                src.yMm
            }
            src.copy(
                id = "photo_${UUID.randomUUID().toString().take(8)}",
                xMm = proposedX,
                yMm = proposedY,
                locked = false,
                zIndex = nextZ++
            )
        }
        val updated = state.project.copy(photos = state.project.photos + copies)
        commitProject(
            next = updated,
            newSelection = copies.map { it.id }.toSet(),
            status = "Duplicated ${copies.size} photo(s)."
        )
    }

    fun copySelectedToClipboard() {
        val state = _uiState.value
        val targets = state.project.photos.filter { it.id in state.selectedPhotoIds }
        if (targets.isEmpty()) {
            _uiState.update { it.copy(statusMessage = strings.get(CoreUiR.string.print_status_select_copy)) }
            return
        }
        _uiState.update {
            it.copy(
                clipboard = targets,
                statusMessage = strings.get(CoreUiR.string.print_status_copied_n, targets.size.toString())
            )
        }
    }

    fun pasteFromClipboard() {
        val state = _uiState.value
        if (state.clipboard.isEmpty()) {
            _uiState.update { it.copy(statusMessage = strings.get(CoreUiR.string.print_status_clipboard_empty)) }
            return
        }
        var nextZ = (state.project.photos.maxOfOrNull { it.zIndex } ?: 0) + 1
        val pasted = state.clipboard.map { item ->
            item.copy(
                id = "photo_${UUID.randomUUID().toString().take(8)}",
                xMm = (item.xMm + 5.0).coerceAtMost(max(0.0, state.project.paper.effectiveWidthMm - item.widthMm)),
                yMm = (item.yMm + 5.0).coerceAtMost(max(0.0, state.project.paper.effectiveHeightMm - item.heightMm)),
                locked = false,
                zIndex = nextZ++
            )
        }
        val updated = state.project.copy(photos = state.project.photos + pasted)
        commitProject(
            next = updated,
            newSelection = pasted.map { it.id }.toSet(),
            status = "Pasted ${pasted.size} photo(s)."
        )
    }

    fun deleteSelected() {
        val state = _uiState.value
        if (state.selectedPhotoIds.isEmpty()) return
        val remaining = state.project.photos.filterNot { it.id in state.selectedPhotoIds && !it.locked }
        val lockedCount = state.project.photos.count { it.id in state.selectedPhotoIds && it.locked }
        val updated = state.project.copy(photos = remaining)
        commitProject(
            next = updated,
            newSelection = emptySet(),
            status = if (lockedCount > 0) "Deleted unlocked photos ($lockedCount locked kept)." else "Deleted selected photo(s)."
        )
    }

    fun toggleLockSelected() {
        val state = _uiState.value
        if (state.selectedPhotoIds.isEmpty()) return
        val anyUnlocked = state.project.photos.any { it.id in state.selectedPhotoIds && !it.locked }
        val updatedPhotos = state.project.photos.map { photo ->
            if (photo.id in state.selectedPhotoIds) photo.copy(locked = anyUnlocked) else photo
        }
        commitProject(
            next = state.project.copy(photos = updatedPhotos),
            status = if (anyUnlocked) "Locked selected photo position." else "Unlocked selected photo."
        )
    }

    /**
     * Live drag update (does not push undo history until [onPhotoDragFinished]).
     */
    fun onPhotoDragged(photoId: String, deltaXMm: Double, deltaYMm: Double) {
        val state = _uiState.value
        val target = state.project.photos.firstOrNull { it.id == photoId } ?: return
        if (target.locked) return

        val movingIds = if (photoId in state.selectedPhotoIds && state.selectedPhotoIds.size > 1) {
            state.selectedPhotoIds
        } else {
            setOf(photoId)
        }

        val snap = PrintLayoutEngine.snapPosition(
            moving = target,
            proposedXMm = target.xMm + deltaXMm,
            proposedYMm = target.yMm + deltaYMm,
            paper = state.project.paper,
            siblings = state.project.photos.filterNot { it.id in movingIds },
            snapSettings = state.project.snapSettings
        )
        val actualDx = snap.xMm - target.xMm
        val actualDy = snap.yMm - target.yMm

        val movedPhotos = state.project.photos.map { obj ->
            if (obj.id in movingIds && !obj.locked) {
                obj.copy(
                    xMm = obj.xMm + actualDx,
                    yMm = obj.yMm + actualDy
                )
            } else {
                obj
            }
        }
        val nextProject = state.project.copy(photos = movedPhotos)
        _uiState.update {
            it.copy(
                project = nextProject,
                selectedPhotoIds = movingIds,
                activeSnapGuides = snap.activeGuides,
                validationReport = PrintLayoutEngine.validateLayout(nextProject)
            )
        }
    }

    fun onPhotoDragFinished() {
        val current = _uiState.value.project
        _uiState.update { it.copy(activeSnapGuides = emptyList()) }
        if (current != history.current) {
            history.commit(current)
            syncHistoryFlags()
        }
    }

    fun applyPhotoSizePreset(preset: PrintPhotoSizePreset, applyToSelectedOrAll: Boolean = true) {
        val state = _uiState.value
        val updatedPhotos = if (applyToSelectedOrAll && state.project.photos.isNotEmpty()) {
            val targetIds = state.selectedPhotoIds.ifEmpty { state.project.photos.map { it.id }.toSet() }
            state.project.photos.map { obj ->
                if (obj.id in targetIds && !obj.locked) {
                    obj.copy(widthMm = preset.widthMm, heightMm = preset.heightMm)
                } else {
                    obj
                }
            }
        } else {
            state.project.photos
        }
        commitProject(
            next = state.project.copy(
                defaultPhotoWidthMm = preset.widthMm,
                defaultPhotoHeightMm = preset.heightMm,
                photoUnit = preset.displayUnit,
                photos = updatedPhotos
            ),
            status = "Applied photo size ${preset.name}."
        )
    }

    fun updateSelectedPhotoDimensions(
        widthValue: Double?,
        heightValue: Double?,
        unit: PhysicalUnit,
        applyToAll: Boolean = false
    ) {
        val state = _uiState.value
        val targetPhoto = state.primarySelectedPhoto
        val refW = targetPhoto?.widthMm ?: state.project.defaultPhotoWidthMm
        val refH = targetPhoto?.heightMm ?: state.project.defaultPhotoHeightMm
        val lockedRatio = targetPhoto?.aspectRatioLocked ?: true

        val newW = widthValue?.let {
            DpiDimensionCalculator.convertUnit(it.coerceAtLeast(1.0), unit, PhysicalUnit.MILLIMETRES)
        }
        val newH = heightValue?.let {
            DpiDimensionCalculator.convertUnit(it.coerceAtLeast(1.0), unit, PhysicalUnit.MILLIMETRES)
        }

        val (finalW, finalH) = when {
            newW != null && newH != null -> newW to newH
            newW != null -> {
                val h = if (lockedRatio && refW > 0.1) newW * (refH / refW) else refH
                newW to h
            }
            newH != null -> {
                val w = if (lockedRatio && refH > 0.1) newH * (refW / refH) else refW
                w to newH
            }
            else -> return
        }

        val clampedW = finalW.coerceIn(5.0, state.project.paper.effectiveWidthMm)
        val clampedH = finalH.coerceIn(5.0, state.project.paper.effectiveHeightMm)
        val targetIds = if (applyToAll) {
            state.project.photos.map { it.id }.toSet()
        } else {
            state.selectedPhotoIds
        }

        val updatedPhotos = state.project.photos.map { obj ->
            if (obj.id in targetIds && !obj.locked) {
                obj.copy(widthMm = clampedW, heightMm = clampedH)
            } else {
                obj
            }
        }

        commitProject(
            next = state.project.copy(
                defaultPhotoWidthMm = clampedW,
                defaultPhotoHeightMm = clampedH,
                photoUnit = unit,
                photos = updatedPhotos
            )
        )
    }

    fun setPhotoUnit(unit: PhysicalUnit) {
        commitProject(_uiState.value.project.copy(photoUnit = unit))
    }

    fun toggleSelectedAspectLock() {
        val state = _uiState.value
        if (state.selectedPhotoIds.isEmpty()) return
        val currentlyLocked = state.primarySelectedPhoto?.aspectRatioLocked ?: true
        val updatedPhotos = state.project.photos.map { obj ->
            if (obj.id in state.selectedPhotoIds) obj.copy(aspectRatioLocked = !currentlyLocked) else obj
        }
        commitProject(state.project.copy(photos = updatedPhotos))
    }

    fun rotateSelected(deltaDegrees: Float) {
        val state = _uiState.value
        val targetIds = state.selectedPhotoIds.ifEmpty {
            state.project.photos.firstOrNull()?.let { setOf(it.id) } ?: emptySet()
        }
        if (targetIds.isEmpty()) return
        val updatedPhotos = state.project.photos.map { obj ->
            if (obj.id in targetIds && !obj.locked) {
                val norm = ((obj.rotationDegrees + deltaDegrees) % 360f + 360f) % 360f
                obj.copy(rotationDegrees = norm)
            } else {
                obj
            }
        }
        commitProject(state.project.copy(photos = updatedPhotos))
    }

    fun setSelectedRotation(degrees: Float) {
        val state = _uiState.value
        if (state.selectedPhotoIds.isEmpty()) return
        val norm = ((degrees % 360f) + 360f) % 360f
        val updatedPhotos = state.project.photos.map { obj ->
            if (obj.id in state.selectedPhotoIds && !obj.locked) obj.copy(rotationDegrees = norm) else obj
        }
        commitProject(state.project.copy(photos = updatedPhotos))
    }

    fun alignSelected(action: PhotoAlignAction) {
        val state = _uiState.value
        val targetIds = state.selectedPhotoIds.ifEmpty {
            state.project.photos.firstOrNull()?.let { setOf(it.id) } ?: emptySet()
        }
        val aligned = PrintLayoutEngine.alignSelected(
            photos = state.project.photos,
            selectedIds = targetIds,
            paper = state.project.paper,
            action = action
        )
        commitProject(state.project.copy(photos = aligned))
    }

    fun distributeSelected(action: PhotoDistributeAction) {
        val state = _uiState.value
        val targetIds = if (state.selectedPhotoIds.size >= 3) {
            state.selectedPhotoIds
        } else {
            state.project.photos.map { it.id }.toSet()
        }
        if (targetIds.size < 3) {
            _uiState.update { it.copy(statusMessage = strings.get(CoreUiR.string.print_status_distribute_min3)) }
            return
        }
        val distributed = PrintLayoutEngine.distributeSelected(
            photos = state.project.photos,
            selectedIds = targetIds,
            action = action
        )
        commitProject(state.project.copy(photos = distributed))
    }

    fun runAutoArrangeCopies(
        requestedCount: Int?,
        allowRotateForBestFit: Boolean = true
    ) {
        val state = _uiState.value
        val template = state.primarySelectedPhoto ?: state.project.photos.firstOrNull()
        if (template == null) {
            _uiState.update { it.copy(statusMessage = strings.get(CoreUiR.string.print_status_add_first)) }
            return
        }
        val result = PrintLayoutEngine.autoArrange(
            paper = state.project.paper,
            templatePhoto = template,
            photoWidthMm = state.project.defaultPhotoWidthMm,
            photoHeightMm = state.project.defaultPhotoHeightMm,
            requestedCount = requestedCount,
            horizontalSpacingMm = state.project.horizontalSpacingMm,
            verticalSpacingMm = state.project.verticalSpacingMm,
            cuttingMarginMm = state.project.cuttingGuides.cuttingMarginMm,
            allowRotate90ForBestFit = allowRotateForBestFit
        )
        if (result.photos.isEmpty()) {
            _uiState.update { it.copy(errorMessage = result.warning) }
            return
        }
        commitProject(
            next = state.project.copy(photos = result.photos),
            newSelection = setOf(result.photos.first().id),
            status = result.warning
                ?: "Arranged ${result.placedCount} photos (${result.columns}×${result.rows} grid, max fit ${result.maxFitCount})."
        )
    }

    fun autoArrangeExistingCollection() {
        val state = _uiState.value
        if (state.project.photos.isEmpty()) return
        val arranged = PrintLayoutEngine.autoArrangeExistingPhotos(
            paper = state.project.paper,
            photos = state.project.photos,
            horizontalSpacingMm = state.project.horizontalSpacingMm,
            verticalSpacingMm = state.project.verticalSpacingMm,
            cuttingMarginMm = state.project.cuttingGuides.cuttingMarginMm
        )
        commitProject(
            next = state.project.copy(photos = arranged),
            status = "Centered and arranged ${arranged.size} existing photos."
        )
    }

    fun updateSpacing(horizontalMm: Double? = null, verticalMm: Double? = null) {
        val current = _uiState.value.project
        val next = current.copy(
            horizontalSpacingMm = (horizontalMm ?: current.horizontalSpacingMm).coerceIn(0.0, 40.0),
            verticalSpacingMm = (verticalMm ?: current.verticalSpacingMm).coerceIn(0.0, 40.0)
        )
        commitProject(next)
    }

    fun updateSnapSettings(snapToGrid: Boolean? = null, snapToGuides: Boolean? = null, gridStepMm: Double? = null) {
        val current = _uiState.value.project
        val nextSnap = current.snapSettings.copy(
            snapToGrid = snapToGrid ?: current.snapSettings.snapToGrid,
            snapToGuides = snapToGuides ?: current.snapSettings.snapToGuides,
            gridStepMm = (gridStepMm ?: current.snapSettings.gridStepMm).coerceIn(1.0, 25.0)
        )
        commitProject(current.copy(snapSettings = nextSnap))
    }

    fun updateCuttingGuides(transform: (CuttingGuideSettings) -> CuttingGuideSettings) {
        val current = _uiState.value.project
        commitProject(current.copy(cuttingGuides = transform(current.cuttingGuides)))
    }

    fun selectPaperPreset(preset: PaperSizePreset) {
        val current = _uiState.value.project
        val nextPaper = current.paper.copy(
            preset = preset,
            widthMm = if (preset == PaperSizePreset.CUSTOM) current.paper.widthMm else preset.baseWidthMm,
            heightMm = if (preset == PaperSizePreset.CUSTOM) current.paper.heightMm else preset.baseHeightMm,
            unit = if (preset == PaperSizePreset.CUSTOM) current.paper.unit else preset.defaultUnit
        )
        commitProject(
            next = current.copy(paper = nextPaper),
            status = "Paper changed to ${preset.label}."
        )
    }

    fun updateCustomPaperSize(widthValue: Double, heightValue: Double, unit: PhysicalUnit) {
        val wMm = DpiDimensionCalculator.convertUnit(widthValue.coerceAtLeast(10.0), unit, PhysicalUnit.MILLIMETRES)
        val hMm = DpiDimensionCalculator.convertUnit(heightValue.coerceAtLeast(10.0), unit, PhysicalUnit.MILLIMETRES)
        val current = _uiState.value.project
        commitProject(
            current.copy(
                paper = current.paper.copy(
                    preset = PaperSizePreset.CUSTOM,
                    widthMm = wMm.coerceIn(40.0, 1200.0),
                    heightMm = hMm.coerceIn(40.0, 1200.0),
                    unit = unit
                )
            )
        )
    }

    fun setPaperOrientation(orientation: PaperOrientation) {
        val current = _uiState.value.project
        commitProject(current.copy(paper = current.paper.copy(orientation = orientation)))
    }

    fun setPaperUnit(unit: PhysicalUnit) {
        val current = _uiState.value.project
        commitProject(current.copy(paper = current.paper.copy(unit = unit)))
    }

    fun updateMargins(transform: (PageMarginsMm) -> PageMarginsMm) {
        val current = _uiState.value.project
        val updated = transform(current.paper.margins)
        val clamped = PageMarginsMm(
            topMm = updated.topMm.coerceIn(0.0, 50.0),
            bottomMm = updated.bottomMm.coerceIn(0.0, 50.0),
            leftMm = updated.leftMm.coerceIn(0.0, 50.0),
            rightMm = updated.rightMm.coerceIn(0.0, 50.0)
        )
        commitProject(current.copy(paper = current.paper.copy(margins = clamped)))
    }

    fun setBorderlessPrinting(enabled: Boolean) {
        val current = _uiState.value.project
        commitProject(
            next = current.copy(paper = current.paper.copy(borderlessEnabled = enabled)),
            status = if (enabled) {
                "Borderless enabled. Confirm your printer supports borderless printing for ${current.paper.preset.label}."
            } else {
                "Standard printer margins restored."
            }
        )
    }

    fun setSheetBackground(argb: Long) {
        val current = _uiState.value.project
        commitProject(current.copy(paper = current.paper.copy(backgroundArgb = argb)))
    }

    fun setDpi(dpi: Int) {
        val clamped = dpi.coerceIn(PrintResolutionCalculator.MIN_PRINT_DPI, PrintResolutionCalculator.MAX_PRINT_DPI)
        commitProject(_uiState.value.project.copy(dpi = clamped))
    }

    fun setExportFormat(format: PrintExportFormat) {
        val current = _uiState.value.project
        commitProject(current.copy(exportConfig = current.exportConfig.copy(format = format)))
    }

    fun setColorMode(mode: PrintColorMode) {
        val current = _uiState.value.project
        commitProject(current.copy(exportConfig = current.exportConfig.copy(colorMode = mode)))
    }

    fun setPrintQuality(quality: PrintQualityOption) {
        val current = _uiState.value.project
        commitProject(current.copy(exportConfig = current.exportConfig.copy(printQuality = quality)))
    }

    fun setJpegQuality(quality: Int) {
        val current = _uiState.value.project
        commitProject(current.copy(exportConfig = current.exportConfig.copy(jpegQuality = quality.coerceIn(60, 100))))
    }

    fun setCopies(copies: Int) {
        val current = _uiState.value.project
        commitProject(current.copy(exportConfig = current.exportConfig.copy(copies = copies.coerceIn(1, 50))))
    }

    fun undo() {
        val prev = history.undo() ?: return
        applyProjectWithoutCommit(prev, status = "Undid last change")
    }

    fun redo() {
        val next = history.redo() ?: return
        applyProjectWithoutCommit(next, status = "Redid change")
    }

    fun saveCurrentProject() {
        viewModelScope.launch {
            runCatching {
                repository.saveProject(_uiState.value.project)
            }.onSuccess {
                refreshSavedProjects()
                _uiState.update {
                    it.copy(statusMessage = strings.get(CoreUiR.string.print_status_saved_project, it.project.name))
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.localizedMessage ?: strings.get(CoreUiR.string.print_error_open_project))
                }
            }
        }
    }

    fun reopenSavedProject(projectId: String) {
        viewModelScope.launch {
            val loaded = repository.loadProject(projectId)
            if (loaded == null) {
                _uiState.update { it.copy(errorMessage = strings.get(CoreUiR.string.print_error_open_project)) }
                return@launch
            }
            history.reset(loaded)
            applyProjectWithoutCommit(loaded, status = loaded.name)
            loadMissingThumbnails(loaded)
        }
    }

    fun deleteSavedProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
            refreshSavedProjects()
        }
    }

    fun exportSheet(overrideFormat: PrintExportFormat? = null) {
        val project = _uiState.value.project
        if (project.photos.isEmpty()) {
            _uiState.update { it.copy(errorMessage = strings.get(CoreUiR.string.print_error_add_before_export)) }
            return
        }
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExporting = true,
                    exportProgress = 0.05f,
                    exportStatusText = "",
                    errorMessage = null
                )
            }
            runCatching {
                exporter.exportSheet(
                    project = project,
                    overrideFormat = overrideFormat,
                    onProgress = { pct, msg ->
                        _uiState.update { it.copy(exportProgress = pct, exportStatusText = msg) }
                    }
                )
            }.onSuccess { result ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportProgress = 1f,
                        exportStatusText = "",
                        lastExportResult = result,
                        statusMessage = strings.get(
                            CoreUiR.string.print_status_exported_sheet,
                            result.format.label,
                            result.pixelWidth.toString(),
                            result.pixelHeight.toString()
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportProgress = 0f,
                        exportStatusText = "",
                        errorMessage = err.localizedMessage ?: strings.get(CoreUiR.string.msg_cannot_access_file)
                    )
                }
            }
        }
    }

    fun preparePdfForSystemPrint() {
        val project = _uiState.value.project
        if (project.photos.isEmpty()) {
            _uiState.update { it.copy(errorMessage = strings.get(CoreUiR.string.print_error_add_before_print)) }
            return
        }
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExporting = true,
                    exportProgress = 0.25f,
                    exportStatusText = "",
                    errorMessage = null
                )
            }
            runCatching {
                exporter.generatePrintPdfTempFile(project)
            }.onSuccess { pdfFile ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportProgress = 1f,
                        exportStatusText = "",
                        pendingPrintPdfFile = pdfFile
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportProgress = 0f,
                        exportStatusText = "",
                        errorMessage = err.localizedMessage ?: strings.get(CoreUiR.string.print_service_unavailable)
                    )
                }
            }
        }
    }

    fun consumePendingPrintPdf() {
        _uiState.update { it.copy(pendingPrintPdfFile = null) }
    }

    fun saveLastExportToDevice() {
        val last = _uiState.value.lastExportResult ?: return
        viewModelScope.launch {
            runCatching {
                exporter.saveToDeviceMediaStore(last.outputFile, last.format)
            }.onSuccess {
                _uiState.update {
                    it.copy(statusMessage = strings.get(CoreUiR.string.editor_status_saved_device, last.outputFile.name))
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.localizedMessage ?: strings.get(CoreUiR.string.msg_cannot_access_file))
                }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        _uiState.update { it.copy(isExporting = false, exportProgress = 0f, exportStatusText = "") }
    }

    fun clearMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private fun commitProject(
        next: PrintProject,
        newSelection: Set<String>? = null,
        status: String? = null
    ) {
        history.commit(next)
        applyProjectWithoutCommit(next, newSelection, status)
    }

    private fun applyProjectWithoutCommit(
        project: PrintProject,
        newSelection: Set<String>? = null,
        status: String? = null
    ) {
        val validIds = project.photos.map { it.id }.toSet()
        _uiState.update { state ->
            val selection = (newSelection ?: state.selectedPhotoIds).intersect(validIds)
            state.copy(
                project = project,
                selectedPhotoIds = selection,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                statusMessage = status ?: state.statusMessage,
                errorMessage = null
            )
        }
        recomputeDerivedMetrics(project)
    }

    private fun syncHistoryFlags() {
        _uiState.update { it.copy(canUndo = history.canUndo, canRedo = history.canRedo) }
    }

    private fun recomputeDerivedMetrics(project: PrintProject) {
        val resolution = PrintResolutionCalculator.evaluateSheet(project.paper, project.dpi, project.photos)
        val validation = PrintLayoutEngine.validateLayout(project)
        val capacity = PrintLayoutEngine.calculateCapacity(
            paper = project.paper,
            photoWidthMm = project.defaultPhotoWidthMm,
            photoHeightMm = project.defaultPhotoHeightMm,
            horizontalSpacingMm = project.horizontalSpacingMm,
            verticalSpacingMm = project.verticalSpacingMm,
            cuttingMarginMm = project.cuttingGuides.cuttingMarginMm,
            allowRotate90ForBestFit = true
        )
        _uiState.update {
            it.copy(
                resolutionReport = resolution,
                validationReport = validation,
                autoArrangeCapacity = capacity
            )
        }
    }

    private suspend fun loadMissingThumbnails(project: PrintProject) {
        val existingKeys = _uiState.value.thumbnails.keys
        val needed = project.photos.map { it.sourceUriString }.distinct().filterNot { it in existingKeys }
        if (needed.isEmpty()) return
        val loaded = exporter.loadThumbnailsForUris(needed, maxEdgePx = 512)
        if (loaded.isNotEmpty()) {
            _uiState.update { it.copy(thumbnails = it.thumbnails + loaded) }
        }
    }

    private suspend fun refreshSavedProjects() {
        val list = repository.listSavedProjects()
        _uiState.update { it.copy(savedProjects = list) }
    }

    override fun onCleared() {
        super.onCleared()
        _uiState.value.thumbnails.values.forEach { if (!it.isRecycled) it.recycle() }
    }
}
