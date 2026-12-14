package com.studenthelper.app.feature.tools.photo

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.RecruitmentSpecRepository
import com.studenthelper.app.core.model.FileSizeConverter
import com.studenthelper.app.core.model.FileSizeUnit
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.model.RecruitmentDocumentSpec
import com.studenthelper.app.core.ui.components.PhotoEnhancePreset
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class StudioOperatingMode(val label: String) {
    CUSTOM("Custom Specs"),
    RECRUITMENT_PRESET("Recruitment Preset")
}

data class PhotoStudioUiState(
    val mode: StudioOperatingMode = StudioOperatingMode.CUSTOM,
    val selectedUris: List<Uri> = emptyList(),
    val spec: ImageEditSpec = ImageEditSpec(),
    val widthInput: String = "",
    val heightInput: String = "",
    val minKbInput: String = "",
    val maxKbInput: String = "50",
    val sizeUnit: FileSizeUnit = FileSizeUnit.KB,
    val outputFileNameInput: String = "",
    val cropInsetHorizontal: Float = 0f,
    val cropInsetVertical: Float = 0f,
    val availableRecruitments: List<Recruitment> = emptyList(),
    val selectedRecruitmentId: String? = null,
    val recruitmentSpecs: List<RecruitmentDocumentSpec> = emptyList(),
    val selectedPresetSpecId: String? = null,
    val isLoadingPresets: Boolean = false,
    val presetError: String? = null,
    val isProcessing: Boolean = false,
    val batchProgress: BatchProcessingProgress? = null,
    val latestOutput: ProcessedImageOutput? = null,
    val processingError: String? = null,
    val exportMessage: String? = null,
    val detectedImageTypeLabel: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PhotoStudioViewModel @Inject constructor(
    private val imageEngine: ImageProcessingEngine,
    private val batchProcessor: BatchImageProcessor,
    private val fileExporter: StudioFileExporter,
    private val specRepository: RecruitmentSpecRepository
) : ViewModel() {

    private val localState = MutableStateFlow(PhotoStudioUiState(spec = ImageEditSpec(maxSizeKb = 50)))
    private val selectedRecruitmentIdFlow = MutableStateFlow<String?>(null)

    private val specsFlow = selectedRecruitmentIdFlow.flatMapLatest { recruitmentId ->
        if (recruitmentId == null) flowOf(emptyList())
        else specRepository.observeSpecsForRecruitment(recruitmentId)
    }

    val uiState: StateFlow<PhotoStudioUiState> = combine(
        localState,
        specRepository.observeVerifiedRecruitments(),
        specsFlow
    ) { state, recruitments, specs ->
        state.copy(
            availableRecruitments = recruitments,
            recruitmentSpecs = specs
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = localState.value
    )

    fun createCameraCaptureUri(): Uri = fileExporter.createTempCameraImageUri()

    fun getShareUri(output: ProcessedImageOutput): Uri = fileExporter.getShareUri(output.outputFile)

    fun setOperatingMode(mode: StudioOperatingMode) {
        localState.update { it.copy(mode = mode, presetError = null) }
    }

    fun onImagesSelected(uris: List<Uri>) {
        if (uris.isEmpty()) return
        localState.update {
            it.copy(
                selectedUris = uris,
                cropInsetHorizontal = 0f,
                cropInsetVertical = 0f,
                spec = it.spec.copy(
                    cropRect = NormalizedCropRect(),
                    rotationDegrees = 0
                ),
                detectedImageTypeLabel = null,
                latestOutput = null,
                batchProgress = null,
                processingError = null,
                exportMessage = null
            )
        }
    }

    fun onImageSelectedWithCrop(
        uri: Uri,
        cropRect: NormalizedCropRect,
        rotationDegrees: Int,
        aspectRatio: AspectRatioPreset,
        detectedImageTypeLabel: String? = null
    ) {
        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        localState.update {
            it.copy(
                selectedUris = listOf(uri),
                cropInsetHorizontal = 0f,
                cropInsetVertical = 0f,
                spec = it.spec.copy(
                    cropRect = cropRect,
                    rotationDegrees = normalizedRot,
                    aspectRatio = aspectRatio
                ),
                detectedImageTypeLabel = detectedImageTypeLabel,
                latestOutput = null,
                batchProgress = null,
                processingError = null,
                exportMessage = null
            )
        }
    }

    fun onApplyInteractiveCrop(
        cropRect: NormalizedCropRect,
        rotationDegrees: Int,
        aspectRatio: AspectRatioPreset,
        detectedImageTypeLabel: String? = null
    ) {
        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        localState.update {
            it.copy(
                cropInsetHorizontal = 0f,
                cropInsetVertical = 0f,
                spec = it.spec.copy(
                    cropRect = cropRect,
                    rotationDegrees = normalizedRot,
                    aspectRatio = aspectRatio
                ),
                detectedImageTypeLabel = detectedImageTypeLabel ?: it.detectedImageTypeLabel,
                latestOutput = null,
                processingError = null,
                exportMessage = null
            )
        }
    }

    fun selectRecruitment(recruitmentId: String) {
        selectedRecruitmentIdFlow.value = recruitmentId
        localState.update {
            it.copy(
                selectedRecruitmentId = recruitmentId,
                selectedPresetSpecId = null,
                isLoadingPresets = true,
                presetError = null
            )
        }
        viewModelScope.launch {
            when (val result = specRepository.refreshSpecsForRecruitment(recruitmentId)) {
                is AppResult.Success -> {
                    localState.update { it.copy(isLoadingPresets = false, presetError = null) }
                    result.data.firstOrNull()?.let(::applyRecruitmentSpec)
                }
                is AppResult.Error -> {
                    localState.update {
                        it.copy(isLoadingPresets = false, presetError = result.message)
                    }
                }
                AppResult.Loading -> Unit
            }
        }
    }

    fun applyRecruitmentSpec(docSpec: RecruitmentDocumentSpec) {
        val preferredFormat = docSpec.allowedFormats
            .firstNotNullOfOrNull(ImageOutputFormat::fromBackendFormat)
            ?: ImageOutputFormat.JPEG

        val bg = when {
            docSpec.backgroundRequirement?.contains("white", ignoreCase = true) == true ->
                BackgroundMode.SOLID_WHITE
            docSpec.backgroundRequirement?.contains("blue", ignoreCase = true) == true ->
                BackgroundMode.SOLID_LIGHT_BLUE
            else -> BackgroundMode.ORIGINAL
        }

        localState.update { state ->
            state.copy(
                selectedPresetSpecId = docSpec.id,
                widthInput = docSpec.widthPx?.toString().orEmpty(),
                heightInput = docSpec.heightPx?.toString().orEmpty(),
                minKbInput = docSpec.minSizeKb?.toString().orEmpty(),
                maxKbInput = docSpec.maxSizeKb?.toString().orEmpty(),
                sizeUnit = FileSizeUnit.KB,
                spec = state.spec.copy(
                    targetWidthPx = docSpec.widthPx,
                    targetHeightPx = docSpec.heightPx,
                    lockExactDimensions = docSpec.widthPx != null || docSpec.heightPx != null,
                    minSizeKb = docSpec.minSizeKb,
                    maxSizeKb = docSpec.maxSizeKb,
                    format = preferredFormat,
                    backgroundMode = bg
                )
            )
        }
    }

    fun onWidthChanged(value: String) {
        val digits = value.filter(Char::isDigit).take(5)
        localState.update {
            it.copy(
                widthInput = digits,
                spec = it.spec.copy(targetWidthPx = digits.toIntOrNull())
            )
        }
    }

    fun onHeightChanged(value: String) {
        val digits = value.filter(Char::isDigit).take(5)
        localState.update {
            it.copy(
                heightInput = digits,
                spec = it.spec.copy(targetHeightPx = digits.toIntOrNull())
            )
        }
    }

    fun onMinKbChanged(value: String) {
        val cleaned = value.filter { it.isDigit() || it == '.' }.take(8)
        if (cleaned.count { it == '.' } > 1) return
        localState.update { state ->
            state.copy(
                minKbInput = cleaned,
                spec = state.spec.copy(minSizeKb = FileSizeConverter.parseToKilobytes(cleaned, state.sizeUnit))
            )
        }
    }

    fun onMaxKbChanged(value: String) {
        val cleaned = value.filter { it.isDigit() || it == '.' }.take(8)
        if (cleaned.count { it == '.' } > 1) return
        localState.update { state ->
            state.copy(
                maxKbInput = cleaned,
                spec = state.spec.copy(maxSizeKb = FileSizeConverter.parseToKilobytes(cleaned, state.sizeUnit))
            )
        }
    }

    fun onSizeUnitChanged(newUnit: FileSizeUnit) {
        localState.update { state ->
            if (state.sizeUnit == newUnit) return@update state
            val convertedMin = FileSizeConverter.convertInputBetweenUnits(state.minKbInput, state.sizeUnit, newUnit)
            val convertedMax = FileSizeConverter.convertInputBetweenUnits(state.maxKbInput, state.sizeUnit, newUnit)
            state.copy(
                sizeUnit = newUnit,
                minKbInput = convertedMin,
                maxKbInput = convertedMax,
                spec = state.spec.copy(
                    minSizeKb = FileSizeConverter.parseToKilobytes(convertedMin, newUnit),
                    maxSizeKb = FileSizeConverter.parseToKilobytes(convertedMax, newUnit)
                )
            )
        }
    }

    fun onOutputFileNameChanged(name: String) {
        localState.update { it.copy(outputFileNameInput = name) }
    }

    fun onToggleLockExactDimensions(locked: Boolean) {
        localState.update { it.copy(spec = it.spec.copy(lockExactDimensions = locked)) }
    }

    fun onRotateClockwise() {
        localState.update {
            val next = (it.spec.rotationDegrees + 90) % 360
            it.copy(spec = it.spec.copy(rotationDegrees = next))
        }
    }

    fun onAspectRatioSelected(preset: AspectRatioPreset) {
        localState.update { it.copy(spec = it.spec.copy(aspectRatio = preset)) }
    }

    fun onCropInsetsChanged(horizontalInset: Float, verticalInset: Float) {
        val h = horizontalInset.coerceIn(0f, 0.35f)
        val v = verticalInset.coerceIn(0f, 0.35f)
        localState.update {
            it.copy(
                cropInsetHorizontal = h,
                cropInsetVertical = v,
                spec = it.spec.copy(
                    cropRect = NormalizedCropRect(
                        left = h,
                        top = v,
                        right = 1f - h,
                        bottom = 1f - v
                    )
                )
            )
        }
    }

    fun onFormatSelected(format: ImageOutputFormat) {
        localState.update { it.copy(spec = it.spec.copy(format = format)) }
    }

    fun onBackgroundModeSelected(mode: BackgroundMode) {
        localState.update { it.copy(spec = it.spec.copy(backgroundMode = mode)) }
    }

    fun onEnhancePresetSelected(preset: PhotoEnhancePreset) {
        localState.update { it.copy(spec = it.spec.copy(enhancePreset = preset)) }
    }

    fun onToggleQuickAutoEnhance() {
        localState.update { state ->
            val next = if (state.spec.enhancePreset == PhotoEnhancePreset.NONE) {
                when (state.detectedImageTypeLabel) {
                    "Document" -> PhotoEnhancePreset.DOCUMENT_CRISP
                    "Person Photo" -> PhotoEnhancePreset.PASSPORT_STUDIO
                    else -> PhotoEnhancePreset.AUTO_ENHANCE
                }
            } else {
                PhotoEnhancePreset.NONE
            }
            state.copy(spec = state.spec.copy(enhancePreset = next))
        }
    }

    fun onSharpnessChanged(value: Float) {
        localState.update { it.copy(spec = it.spec.copy(sharpness = value.coerceIn(0f, 1f))) }
    }

    fun onSaturationChanged(value: Float) {
        localState.update { it.copy(spec = it.spec.copy(saturation = value.coerceIn(0f, 2f))) }
    }

    fun onBrightnessChanged(value: Float) {
        localState.update { it.copy(spec = it.spec.copy(brightness = value.coerceIn(-0.5f, 0.5f))) }
    }

    fun onContrastChanged(value: Float) {
        localState.update { it.copy(spec = it.spec.copy(contrast = value.coerceIn(0.5f, 2.0f))) }
    }

    fun onGrayscaleChanged(enabled: Boolean) {
        localState.update { it.copy(spec = it.spec.copy(grayscale = enabled)) }
    }

    fun onSignatureCleanupChanged(enabled: Boolean) {
        localState.update {
            it.copy(
                spec = it.spec.copy(
                    signatureCleanup = enabled,
                    aspectRatio = if (enabled && it.spec.aspectRatio == AspectRatioPreset.FREE) {
                        AspectRatioPreset.SIGNATURE_3X1
                    } else {
                        it.spec.aspectRatio
                    }
                )
            )
        }
    }

    fun onSignatureThresholdChanged(threshold: Int) {
        localState.update { it.copy(spec = it.spec.copy(signatureThreshold = threshold.coerceIn(80, 230))) }
    }

    fun processSelected() {
        val current = localState.value
        val uris = current.selectedUris
        if (uris.isEmpty() || current.isProcessing) return

        localState.update {
            it.copy(
                isProcessing = true,
                processingError = null,
                exportMessage = null,
                batchProgress = null
            )
        }

        viewModelScope.launch {
            if (uris.size == 1) {
                try {
                    val prefix = current.outputFileNameInput.trim().ifEmpty {
                        if (current.spec.signatureCleanup) "signature" else "photo"
                    }
                    val result = imageEngine.processImage(
                        sourceUri = uris.first(),
                        spec = current.spec,
                        outputNamePrefix = prefix
                    )
                    localState.update {
                        it.copy(
                            isProcessing = false,
                            latestOutput = result,
                            processingError = result.validationErrors.firstOrNull()
                        )
                    }
                } catch (t: Throwable) {
                    localState.update {
                        it.copy(
                            isProcessing = false,
                            processingError = t.localizedMessage ?: "Failed to process image"
                        )
                    }
                }
            } else {
                batchProcessor.processBatch(uris, current.spec).collect { progress ->
                    val done = progress.completedCount == progress.totalCount
                    localState.update {
                        it.copy(
                            isProcessing = !done,
                            batchProgress = progress,
                            latestOutput = progress.outputs.lastOrNull(),
                            processingError = progress.failures.firstOrNull()?.second
                                ?: progress.outputs.lastOrNull()?.validationErrors?.firstOrNull()
                        )
                    }
                }
            }
        }
    }

    fun saveLatestToGallery() {
        val output = localState.value.latestOutput ?: return
        viewModelScope.launch {
            try {
                fileExporter.saveToGallery(output)
                localState.update {
                    it.copy(exportMessage = "Saved ${output.outputFile.name} to Pictures/ExamSaathi")
                }
            } catch (t: Throwable) {
                localState.update {
                    it.copy(processingError = t.localizedMessage ?: "Failed to save to gallery")
                }
            }
        }
    }
}
