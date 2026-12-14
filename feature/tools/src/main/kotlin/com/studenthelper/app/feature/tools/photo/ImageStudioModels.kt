package com.studenthelper.app.feature.tools.photo

import com.studenthelper.app.core.ui.components.PhotoEnhancePreset
import java.io.File

enum class ImageOutputFormat(
    val extension: String,
    val mimeType: String,
    val label: String,
    val supportsLossyCompression: Boolean
) {
    JPEG("jpg", "image/jpeg", "JPEG", true),
    PNG("png", "image/png", "PNG", false),
    WEBP("webp", "image/webp", "WebP", true);

    companion object {
        fun fromBackendFormat(value: String): ImageOutputFormat? = when (value.trim().uppercase()) {
            "JPG", "JPEG" -> JPEG
            "PNG" -> PNG
            "WEBP" -> WEBP
            else -> null
        }
    }
}

enum class AspectRatioPreset(val label: String, val ratio: Float?) {
    FREE("Free", null),
    PASSPORT_35X45("3.5 : 4.5 (Passport)", 35f / 45f),
    SQUARE_1X1("1 : 1", 1f),
    SIGNATURE_3X1("3 : 1 (Signature)", 3f),
    CARD_4X3("4 : 3", 4f / 3f)
}

enum class BackgroundMode(val label: String) {
    ORIGINAL("Original"),
    REMOVE_TRANSPARENT("Remove (Transparent)"),
    SOLID_WHITE("White Studio"),
    SOLID_LIGHT_BLUE("Light Blue Studio")
}

data class NormalizedCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    init {
        require(left in 0f..1f && right in 0f..1f && left < right) {
            "Invalid horizontal crop bounds: [$left, $right]"
        }
        require(top in 0f..1f && bottom in 0f..1f && top < bottom) {
            "Invalid vertical crop bounds: [$top, $bottom]"
        }
    }
}

data class ImageEditSpec(
    val targetWidthPx: Int? = null,
    val targetHeightPx: Int? = null,
    val lockExactDimensions: Boolean = false,
    val aspectRatio: AspectRatioPreset = AspectRatioPreset.FREE,
    val rotationDegrees: Int = 0,
    val cropRect: NormalizedCropRect = NormalizedCropRect(),
    val format: ImageOutputFormat = ImageOutputFormat.JPEG,
    val minSizeKb: Int? = null,
    val maxSizeKb: Int? = null,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val sharpness: Float = 0f,
    val enhancePreset: PhotoEnhancePreset = PhotoEnhancePreset.NONE,
    val grayscale: Boolean = false,
    val signatureCleanup: Boolean = false,
    val signatureThreshold: Int = 175,
    val backgroundMode: BackgroundMode = BackgroundMode.ORIGINAL
)

data class ProcessedImageOutput(
    val sourceUriString: String,
    val outputFile: File,
    val widthPx: Int,
    val heightPx: Int,
    val sizeBytes: Long,
    val format: ImageOutputFormat,
    val validationErrors: List<String>,
    val warnings: List<String>
) {
    val isRequirementSatisfied: Boolean get() = validationErrors.isEmpty()
}

data class BatchProcessingProgress(
    val totalCount: Int,
    val completedCount: Int,
    val outputs: List<ProcessedImageOutput> = emptyList(),
    val failures: List<Pair<String, String>> = emptyList()
)
