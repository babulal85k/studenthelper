package com.studenthelper.app.feature.tools.photoeditor.domain

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * Normalized 2D point in [0f..1f] relative to the current image dimensions.
 */
@Immutable
@Serializable
data class EditorPoint(
    val x: Float,
    val y: Float
) {
    fun clamped(): EditorPoint = EditorPoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
}

/**
 * Four-corner polygon for perspective warp or manual document boundary selection.
 */
@Immutable
@Serializable
data class PerspectiveQuad(
    val topLeft: EditorPoint = EditorPoint(0f, 0f),
    val topRight: EditorPoint = EditorPoint(1f, 0f),
    val bottomRight: EditorPoint = EditorPoint(1f, 1f),
    val bottomLeft: EditorPoint = EditorPoint(0f, 1f)
) {
    val isFullFrame: Boolean
        get() = topLeft.x <= 0.001f && topLeft.y <= 0.001f &&
            topRight.x >= 0.999f && topRight.y <= 0.001f &&
            bottomRight.x >= 0.999f && bottomRight.y >= 0.999f &&
            bottomLeft.x <= 0.001f && bottomLeft.y >= 0.999f

    fun clamped(): PerspectiveQuad = PerspectiveQuad(
        topLeft = topLeft.clamped(),
        topRight = topRight.clamped(),
        bottomRight = bottomRight.clamped(),
        bottomLeft = bottomLeft.clamped()
    )

    companion object {
        val FULL = PerspectiveQuad()
    }
}

@Serializable
enum class CropAspectPreset(val label: String, val ratioWidthToHeight: Float?) {
    FREE("Free", null),
    PASSPORT_35X45("35×45 mm", 35f / 45f),
    PASSPORT_2X2("2×2 in", 1f),
    PHOTO_3X4("3:4", 3f / 4f),
    PHOTO_4X5("4:5", 4f / 5f),
    SIGNATURE("Signature", 3.5f / 1.5f),
    DOCUMENT_A4("A4 Doc", 210f / 297f),
    SQUARE("1:1", 1f)
}

@Immutable
@Serializable
data class CropTransformSpec(
    val quad: PerspectiveQuad = PerspectiveQuad.FULL,
    val perspectiveEnabled: Boolean = true,
    val aspectPreset: CropAspectPreset = CropAspectPreset.FREE,
    val rotationDegrees: Int = 0,          // 0, 90, 180, 270
    val straightenDegrees: Float = 0f,     // -45f..+45f fine straighten
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false
)

@Serializable
enum class EditorFilterPreset(val label: String) {
    ORIGINAL("Original"),
    DOCUMENT_CLEAN("Doc Clean"),
    MAGIC_SCAN("Magic Scan"),
    GRAYSCALE("Grayscale"),
    BLACK_AND_WHITE("B&W Crisp"),
    PORTRAIT_CRISP("Portrait"),
    WARM_NATURAL("Warm"),
    COOL_CLEAR("Cool")
}

@Immutable
@Serializable
data class PhotoAdjustments(
    val brightness: Float = 0f,            // -1f..+1f
    val contrast: Float = 1f,              // 0.4f..2.2f
    val saturation: Float = 1f,            // 0f..2f
    val exposure: Float = 0f,              // -2f..+2f EV stops
    val highlights: Float = 0f,            // -1f..+1f
    val shadows: Float = 0f,               // -1f..+1f
    val temperature: Float = 0f,           // -1f..+1f (cool..warm)
    val tint: Float = 0f,                  // -1f..+1f (green..magenta)
    val sharpness: Float = 0f,             // 0f..1f
    val noiseReduction: Float = 0f,        // 0f..1f
    val grayscale: Boolean = false,
    val blackAndWhite: Boolean = false,
    val documentEnhancement: Boolean = false,
    val filterPreset: EditorFilterPreset = EditorFilterPreset.ORIGINAL
) {
    val isIdentity: Boolean
        get() = brightness == 0f &&
            contrast == 1f &&
            saturation == 1f &&
            exposure == 0f &&
            highlights == 0f &&
            shadows == 0f &&
            temperature == 0f &&
            tint == 0f &&
            sharpness == 0f &&
            noiseReduction == 0f &&
            !grayscale &&
            !blackAndWhite &&
            !documentEnhancement &&
            filterPreset == EditorFilterPreset.ORIGINAL
}

@Serializable
enum class EditorBackgroundMode(val label: String) {
    ORIGINAL("Original"),
    WHITE("White"),
    LIGHT_BLUE("Light Blue"),
    CUSTOM_SOLID("Custom Color"),
    TRANSPARENT("Transparent")
}

@Immutable
@Serializable
data class BackgroundSettings(
    val mode: EditorBackgroundMode = EditorBackgroundMode.ORIGINAL,
    val customColorArgb: Long = 0xFFE3F2FDL,
    val edgeFeather: Float = 0.25f,        // 0f..1f subject edge refinement
    val foregroundThreshold: Float = 0.50f // 0.2f..0.85f segmentation sensitivity
)

@Serializable
enum class EditorTextFont(val label: String) {
    SANS_SERIF("Sans"),
    SERIF("Serif"),
    MONOSPACE("Mono"),
    BOLD_SANS("Bold")
}

@Immutable
@Serializable
data class TextAnnotationLayer(
    val id: String,
    val text: String,
    val normalizedX: Float = 0.5f,
    val normalizedY: Float = 0.85f,
    val fontSizeSp: Float = 20f,
    val colorArgb: Long = 0xFF000000L,
    val backgroundArgb: Long? = 0xCCFFFFFFL,
    val rotationDegrees: Float = 0f,
    val font: EditorTextFont = EditorTextFont.SANS_SERIF
)

@Serializable
enum class BrushStrokeMode {
    ERASE_TO_BACKGROUND,
    RESTORE_ORIGINAL,
    DRAW_ANNOTATION
}

@Immutable
@Serializable
data class EditorBrushStroke(
    val id: String,
    val mode: BrushStrokeMode,
    val radiusNormalized: Float = 0.03f,
    val colorArgb: Long = 0xFFFFFFFFL,
    val points: List<EditorPoint>
)

@Serializable
enum class PhysicalUnit(val label: String, val symbol: String) {
    MILLIMETRES("Millimetres", "mm"),
    CENTIMETRES("Centimetres", "cm"),
    INCHES("Inches", "in")
}

@Serializable
enum class DpiOperationMode(val label: String) {
    METADATA_ONLY("Metadata DPI Only (Preserve Pixels)"),
    RESAMPLE_PIXELS("Resample Image to Target Pixels")
}

@Immutable
@Serializable
data class DpiDimensionSettings(
    val dpi: Int = 300,
    val unit: PhysicalUnit = PhysicalUnit.MILLIMETRES,
    val physicalWidth: Double = 35.0,
    val physicalHeight: Double = 45.0,
    val outputWidthPx: Int = 413,
    val outputHeightPx: Int = 531,
    val lockAspectRatio: Boolean = true,
    val operationMode: DpiOperationMode = DpiOperationMode.METADATA_ONLY,
    val useCustomOutputSize: Boolean = false
)

@Serializable
enum class EditorExportFormat(
    val label: String,
    val extension: String,
    val mimeType: String,
    val supportsTransparency: Boolean
) {
    JPEG("JPEG", "jpg", "image/jpeg", false),
    PNG("PNG", "png", "image/png", true),
    WEBP("WebP", "webp", "image/webp", true),
    PDF("PDF", "pdf", "application/pdf", false)
}

@Serializable
enum class PdfPageSizeOption(val label: String, val widthPoints: Float, val heightPoints: Float) {
    A4("A4 (210×297 mm)", 595.28f, 841.89f),
    LETTER("US Letter (8.5×11 in)", 612f, 792f),
    PHOTO_4X6("4×6 in Photo", 288f, 432f),
    FIT_IMAGE("Match Print Dimensions", 0f, 0f)
}

@Serializable
enum class PdfImageAlignment(val label: String) {
    CENTER("Center"),
    TOP_LEFT("Top-Left"),
    TOP_CENTER("Top-Center")
}

@Serializable
enum class TargetSizeUnit(val label: String, val bytesMultiplier: Long) {
    KB("KB", 1024L),
    MB("MB", 1024L * 1024L)
}

@Immutable
@Serializable
data class CompressionExportSettings(
    val format: EditorExportFormat = EditorExportFormat.JPEG,
    val jpegQuality: Int = 90,
    val targetFileSizeEnabled: Boolean = false,
    val targetSizeValue: Double = 50.0,
    val targetSizeUnit: TargetSizeUnit = TargetSizeUnit.KB,
    val minFileSizeKb: Int? = null,
    val pdfPageSize: PdfPageSizeOption = PdfPageSizeOption.A4,
    val pdfMarginMm: Float = 10f,
    val pdfAlignment: PdfImageAlignment = PdfImageAlignment.CENTER,
    val additionalPdfImageUris: List<String> = emptyList()
) {
    val targetMaxBytes: Long?
        get() = if (targetFileSizeEnabled && targetSizeValue > 0.0) {
            (targetSizeValue * targetSizeUnit.bytesMultiplier).toLong()
        } else {
            null
        }
}

/**
 * Complete serializable non-destructive editing project.
 * The original image at [sourceUriString] is never overwritten.
 */
@Immutable
@Serializable
data class PhotoEditProject(
    val projectId: String = "project_${System.currentTimeMillis()}",
    val displayName: String = "Untitled_Document",
    val sourceUriString: String = "",
    val sourceWidthPx: Int = 0,
    val sourceHeightPx: Int = 0,
    val crop: CropTransformSpec = CropTransformSpec(),
    val adjustments: PhotoAdjustments = PhotoAdjustments(),
    val background: BackgroundSettings = BackgroundSettings(),
    val textLayers: List<TextAnnotationLayer> = emptyList(),
    val brushStrokes: List<EditorBrushStroke> = emptyList(),
    val dpiSettings: DpiDimensionSettings = DpiDimensionSettings(),
    val exportSettings: CompressionExportSettings = CompressionExportSettings(),
    val activePresetId: String? = null
)

@Serializable
data class ExportHistoryRecord(
    val id: String,
    val fileName: String,
    val filePath: String,
    val format: EditorExportFormat,
    val widthPx: Int,
    val heightPx: Int,
    val dpi: Int,
    val dpiMode: DpiOperationMode,
    val sizeBytes: Long,
    val physicalWidthMm: Double,
    val physicalHeightMm: Double,
    val createdAtEpochMs: Long,
    val warnings: List<String> = emptyList()
)

enum class EditorToolTab(val label: String) {
    RETAKE("Retake"),
    CROP("Crop"),
    ROTATE("Rotate"),
    ADJUST("Adjust"),
    TEXT("Text"),
    FILTERS("Filters"),
    BACKGROUND("Background"),
    ERASER("Eraser"),
    DPI_AND_SIZE("DPI & Size"),
    EXPORT("Export")
}

/**
 * Bounded immutable Undo/Redo history stack for non-destructive editing states.
 */
class EditHistoryStack<T>(
    initialState: T,
    private val maxEntries: Int = 35
) {
    private val undoStack = ArrayDeque<T>()
    private val redoStack = ArrayDeque<T>()
    var current: T = initialState
        private set

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun commit(nextState: T) {
        if (nextState == current) return
        undoStack.addLast(current)
        while (undoStack.size > maxEntries) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        current = nextState
    }

    fun undo(): T? {
        if (undoStack.isEmpty()) return null
        redoStack.addLast(current)
        current = undoStack.removeLast()
        return current
    }

    fun redo(): T? {
        if (redoStack.isEmpty()) return null
        undoStack.addLast(current)
        current = redoStack.removeLast()
        return current
    }

    fun reset(baseState: T) {
        undoStack.clear()
        redoStack.clear()
        current = baseState
    }
}
