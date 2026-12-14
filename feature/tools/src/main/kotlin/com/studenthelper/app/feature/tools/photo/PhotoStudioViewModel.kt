package com.studenthelper.app.feature.tools.photo

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.model.FileSizeConverter
import com.studenthelper.app.core.model.FileSizeUnit
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.core.ui.components.PhotoEnhancePreset
import com.studenthelper.app.feature.tools.ToolsStrings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class StudioOperatingMode(val label: String) {
    CUSTOM("Custom Specs"),
    LOCAL_PRESET("Quick Presets")
}

data class LocalStudioPreset(
    val id: String,
    val label: String,
    val widthPx: Int,
    val heightPx: Int,
    val minSizeKb: Int?,
    val maxSizeKb: Int,
    val format: ImageOutputFormat = ImageOutputFormat.JPEG,
    val backgroundMode: BackgroundMode = BackgroundMode.ORIGINAL
)

object LocalStudioPresets {
    val all: List<LocalStudioPreset> = listOf(
        LocalStudioPreset(
            id = "passport_standard",
            label = "Passport Photo (200×230 px, 20-50 KB)",
            widthPx = 200,
            heightPx = 230,
            minSizeKb = 20,
            maxSizeKb = 50,
            format = ImageOutputFormat.JPEG,
            backgroundMode = BackgroundMode.SOLID_WHITE
        ),
        LocalStudioPreset(
            id = "passport_300dpi",
            label = "Passport High-Res (413×531 px, max 100 KB)",
            widthPx = 413,
            heightPx = 531,
            minSizeKb = null,
            maxSizeKb = 100,
            format = ImageOutputFormat.JPEG,
            backgroundMode = BackgroundMode.SOLID_WHITE
        ),
        LocalStudioPreset(
            id = "signature_standard",
            label = "Signature Strip (140×60 px, 10-20 KB)",
            widthPx = 140,
            heightPx = 60,
            minSizeKb = 10,
            maxSizeKb = 20,
            format = ImageOutputFormat.JPEG,
            backgroundMode = BackgroundMode.ORIGINAL
        ),
        LocalStudioPreset(
            id = "id_card_scan",
            label = "ID Card Scan (1012×638 px, max 200 KB)",
            widthPx = 1012,
            heightPx = 638,
            minSizeKb = null,
            maxSizeKb = 200,
            format = ImageOutputFormat.JPEG,
            backgroundMode = BackgroundMode.ORIGINAL
        )
    )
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
    val localPresets: List<LocalStudioPreset> = LocalStudioPresets.all,
    val selectedPresetId: String? = null,
    val isProcessing: Boolean = false,
    val batchProgress: BatchProcessingProgress? = null,
    val latestOutput: ProcessedImageOutput? = null,
    val processingError: String? = null,
    val exportMessage: String? = null,
    val detectedImageTypeLabel: String? = null
)

@HiltViewModel
class PhotoStudioViewModel @Inject constructor(
    private val imageEngine: ImageProcessingEngine,
    private val batchProcessor: BatchImageProcessor,
    private val fileExporter: StudioFileExporter,
    private val strings: ToolsStrings? = null
) : ViewModel() {

    constructor(
        imageEngine: ImageProcessingEngine,
        batchProcessor: BatchImageProcessor,
        fileExporter: StudioFileExporter
    ) : this(imageEngine, batchProcessor, fileExporter, null)

    private val localState = MutableStateFlow(PhotoStudioUiState(spec = ImageEditSpec(maxSizeKb = 50)))
    val uiState: StateFlow<PhotoStudioUiState> = localState.asStateFlow()

    fun createCameraCaptureUri(): Uri = fileExporter.createTempCameraImageUri()

    fun getShareUri(output: ProcessedImageOutput): Uri = fileExporter.getShareUri(output.outputFile)

    fun setOperatingMode(mode: StudioOperatingMode) {
        localState.update { it.copy(mode = mode) }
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

    fun applyLocalPreset(preset: LocalStudioPreset) {
        localState.update { state ->
            state.copy(
                selectedPresetId = preset.id,
                widthInput = preset.widthPx.toString(),
                heightInput = preset.heightPx.toString(),
                minKbInput = preset.minSizeKb?.toString().orEmpty(),
                maxKbInput = preset.maxSizeKb.toString(),
                sizeUnit = FileSizeUnit.KB,
                spec = state.spec.copy(
                    targetWidthPx = preset.widthPx,
                    targetHeightPx = preset.heightPx,
                    lockExactDimensions = true,
                    minSizeKb = preset.minSizeKb,
                    maxSizeKb = preset.maxSizeKb,
                    format = preset.format,
                    backgroundMode = preset.backgroundMode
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
                            processingError = t.localizedMessage
                                ?: strings?.get(CoreUiR.string.error_cannot_access_image)
                                ?: "Failed to process image"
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
                    it.copy(
                        exportMessage = strings?.get(
                            CoreUiR.string.editor_status_saved_device,
                            output.outputFile.name
                        ) ?: "Saved ${output.outputFile.name} to device storage."
                    )
                }
            } catch (t: Throwable) {
                localState.update {
                    it.copy(
                        processingError = t.localizedMessage
                            ?: strings?.get(CoreUiR.string.msg_cannot_access_file)
                            ?: "Failed to save to gallery"
                    )
                }
            }
        }
    }
}
