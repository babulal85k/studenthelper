package com.studenthelper.app.feature.tools.printstudio.domain

import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

@Serializable
enum class PaperSizePreset(
    val label: String,
    val baseWidthMm: Double,
    val baseHeightMm: Double,
    val defaultUnit: PhysicalUnit,
    val subtitle: String
) {
    PHOTO_4X6("4 × 6 in", 101.6, 152.4, PhysicalUnit.INCHES, "Glossy photo paper"),
    PHOTO_5X7("5 × 7 in", 127.0, 177.8, PhysicalUnit.INCHES, "Photo paper"),
    A4("A4", 210.0, 297.0, PhysicalUnit.MILLIMETRES, "210 × 297 mm"),
    A3("A3", 297.0, 420.0, PhysicalUnit.MILLIMETRES, "297 × 420 mm"),
    A5("A5", 148.0, 210.0, PhysicalUnit.MILLIMETRES, "148 × 210 mm"),
    LETTER("Letter", 215.9, 279.4, PhysicalUnit.INCHES, "8.5 × 11 in"),
    LEGAL("Legal", 215.9, 355.6, PhysicalUnit.INCHES, "8.5 × 14 in"),
    CUSTOM("Custom", 101.6, 152.4, PhysicalUnit.MILLIMETRES, "Custom physical size")
}

@Serializable
enum class PaperOrientation(val label: String) {
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

@Serializable
data class PageMarginsMm(
    val topMm: Double = 6.0,
    val bottomMm: Double = 6.0,
    val leftMm: Double = 6.0,
    val rightMm: Double = 6.0
)

/**
 * Known or conservative printer hardware non-printable margins in millimetres.
 * When borderless printing is disabled, printable layout stays inside both user margins
 * and hardware margins. Never assumes every printer supports borderless printing.
 */
@Serializable
data class PrinterPrintableAreaMm(
    val minTopMm: Double = 4.0,
    val minBottomMm: Double = 4.0,
    val minLeftMm: Double = 4.0,
    val minRightMm: Double = 4.0
)

@Serializable
data class PhysicalRectMm(
    val leftMm: Double,
    val topMm: Double,
    val rightMm: Double,
    val bottomMm: Double
) {
    val widthMm: Double get() = max(0.0, rightMm - leftMm)
    val heightMm: Double get() = max(0.0, bottomMm - topMm)
    val centerXMm: Double get() = (leftMm + rightMm) / 2.0
    val centerYMm: Double get() = (topMm + bottomMm) / 2.0

    fun contains(other: PhysicalRectMm, epsilon: Double = 0.05): Boolean =
        other.leftMm >= leftMm - epsilon &&
            other.topMm >= topMm - epsilon &&
            other.rightMm <= rightMm + epsilon &&
            other.bottomMm <= bottomMm + epsilon

    fun overlaps(other: PhysicalRectMm, epsilon: Double = 0.05): Boolean =
        leftMm < other.rightMm - epsilon &&
            rightMm > other.leftMm + epsilon &&
            topMm < other.bottomMm - epsilon &&
            bottomMm > other.topMm + epsilon
}

@Serializable
data class PaperConfig(
    val preset: PaperSizePreset = PaperSizePreset.PHOTO_4X6,
    val widthMm: Double = PaperSizePreset.PHOTO_4X6.baseWidthMm,
    val heightMm: Double = PaperSizePreset.PHOTO_4X6.baseHeightMm,
    val unit: PhysicalUnit = PhysicalUnit.INCHES,
    val orientation: PaperOrientation = PaperOrientation.LANDSCAPE,
    val margins: PageMarginsMm = PageMarginsMm(topMm = 5.0, bottomMm = 5.0, leftMm = 5.0, rightMm = 5.0),
    val printerArea: PrinterPrintableAreaMm = PrinterPrintableAreaMm(),
    val borderlessEnabled: Boolean = false,
    val backgroundArgb: Long = 0xFFFFFFFFL
) {
    /** Actual physical sheet width in millimetres after applying orientation. */
    val effectiveWidthMm: Double
        get() {
            val shortSide = minOf(widthMm, heightMm).coerceAtLeast(20.0)
            val longSide = maxOf(widthMm, heightMm).coerceAtLeast(20.0)
            return if (orientation == PaperOrientation.PORTRAIT) shortSide else longSide
        }

    /** Actual physical sheet height in millimetres after applying orientation. */
    val effectiveHeightMm: Double
        get() {
            val shortSide = minOf(widthMm, heightMm).coerceAtLeast(20.0)
            val longSide = maxOf(widthMm, heightMm).coerceAtLeast(20.0)
            return if (orientation == PaperOrientation.PORTRAIT) longSide else shortSide
        }

    val effectiveMarginLeftMm: Double
        get() = if (borderlessEnabled) margins.leftMm.coerceAtLeast(0.0)
        else max(margins.leftMm, printerArea.minLeftMm)

    val effectiveMarginRightMm: Double
        get() = if (borderlessEnabled) margins.rightMm.coerceAtLeast(0.0)
        else max(margins.rightMm, printerArea.minRightMm)

    val effectiveMarginTopMm: Double
        get() = if (borderlessEnabled) margins.topMm.coerceAtLeast(0.0)
        else max(margins.topMm, printerArea.minTopMm)

    val effectiveMarginBottomMm: Double
        get() = if (borderlessEnabled) margins.bottomMm.coerceAtLeast(0.0)
        else max(margins.bottomMm, printerArea.minBottomMm)

    val printableRectMm: PhysicalRectMm
        get() {
            val w = effectiveWidthMm
            val h = effectiveHeightMm
            val l = effectiveMarginLeftMm.coerceIn(0.0, w / 2.0)
            val t = effectiveMarginTopMm.coerceIn(0.0, h / 2.0)
            val r = (w - effectiveMarginRightMm).coerceIn(l, w)
            val b = (h - effectiveMarginBottomMm).coerceIn(t, h)
            return PhysicalRectMm(leftMm = l, topMm = t, rightMm = r, bottomMm = b)
        }
}

/**
 * Independently editable photo object placed on the sheet in physical millimetres.
 * Coordinates (xMm, yMm) represent the top-left corner of the unrotated box;
 * rotation rotates around the box center.
 */
@Serializable
data class PrintPhotoObject(
    val id: String,
    val sourceUriString: String,
    val label: String = "Photo",
    val sourceWidthPx: Int = 0,
    val sourceHeightPx: Int = 0,
    val xMm: Double,
    val yMm: Double,
    val widthMm: Double,
    val heightMm: Double,
    val rotationDegrees: Float = 0f,
    val aspectRatioLocked: Boolean = true,
    val locked: Boolean = false,
    val zIndex: Int = 0
) {
    val centerXMm: Double get() = xMm + widthMm / 2.0
    val centerYMm: Double get() = yMm + heightMm / 2.0

    /** Axis-aligned bounding box in sheet millimetres accounting for rotation. */
    fun boundingRectMm(): PhysicalRectMm {
        val rad = Math.toRadians(rotationDegrees.toDouble())
        val absCos = abs(cos(rad))
        val absSin = abs(sin(rad))
        val boundW = widthMm * absCos + heightMm * absSin
        val boundH = widthMm * absSin + heightMm * absCos
        val cx = centerXMm
        val cy = centerYMm
        return PhysicalRectMm(
            leftMm = cx - boundW / 2.0,
            topMm = cy - boundH / 2.0,
            rightMm = cx + boundW / 2.0,
            bottomMm = cy + boundH / 2.0
        )
    }
}

@Serializable
data class CuttingGuideSettings(
    val enabled: Boolean = true,
    val showCropMarks: Boolean = true,
    val showThinBorder: Boolean = true,
    val showDashedCuttingLines: Boolean = false,
    val showCenterAlignmentGuides: Boolean = false,
    val cuttingMarginMm: Double = 0.0,
    val borderlessPhotoLayout: Boolean = false,
    val showOnlyInPrintPreview: Boolean = false,
    val guideColorArgb: Long = 0xFF475569L
)

@Serializable
enum class PrintExportFormat(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    PDF("PDF (Exact Physical Size)", "pdf", "application/pdf"),
    JPEG("High-Res JPEG", "jpg", "image/jpeg"),
    PNG("High-Res PNG", "png", "image/png")
}

@Serializable
enum class PrintColorMode(val label: String) {
    COLOR("Color"),
    MONOCHROME("Grayscale")
}

@Serializable
enum class PrintQualityOption(val label: String) {
    PHOTO_HIGH("Photo High"),
    NORMAL("Normal")
}

@Serializable
data class PrintExportConfig(
    val format: PrintExportFormat = PrintExportFormat.PDF,
    val jpegQuality: Int = 95,
    val colorMode: PrintColorMode = PrintColorMode.COLOR,
    val printQuality: PrintQualityOption = PrintQualityOption.PHOTO_HIGH,
    val copies: Int = 1
)

@Serializable
data class PrintSnapSettings(
    val snapToGrid: Boolean = false,
    val gridStepMm: Double = 5.0,
    val snapToGuides: Boolean = true
)

/**
 * Complete serializable print composition project anchored strictly in physical millimetres.
 * Original photographs referenced by [PrintPhotoObject.sourceUriString] are never modified.
 */
@Serializable
data class PrintProject(
    val projectId: String = "print_${System.currentTimeMillis()}",
    val name: String = "Passport_Sheet",
    val paper: PaperConfig = PaperConfig(),
    val dpi: Int = 300,
    val horizontalSpacingMm: Double = 3.0,
    val verticalSpacingMm: Double = 3.0,
    val defaultPhotoWidthMm: Double = 35.0,
    val defaultPhotoHeightMm: Double = 45.0,
    val photoUnit: PhysicalUnit = PhysicalUnit.MILLIMETRES,
    val photos: List<PrintPhotoObject> = emptyList(),
    val cuttingGuides: CuttingGuideSettings = CuttingGuideSettings(),
    val snapSettings: PrintSnapSettings = PrintSnapSettings(),
    val exportConfig: PrintExportConfig = PrintExportConfig(),
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
data class SavedPrintProjectSummary(
    val projectId: String,
    val name: String,
    val paperLabel: String,
    val photoCount: Int,
    val dpi: Int,
    val updatedAtEpochMs: Long
)

enum class PrintStudioToolTab(val label: String) {
    ADD_PHOTO("Add Photo"),
    DUPLICATE("Duplicate"),
    DELETE("Delete"),
    RESIZE("Resize"),
    ROTATE("Rotate"),
    ALIGN("Align"),
    DISTRIBUTE("Distribute"),
    AUTO_ARRANGE("Auto Arrange"),
    SPACING("Spacing"),
    CUTTING_GUIDES("Cutting Guides"),
    PAPER_SETTINGS("Paper Settings"),
    PRINT("Print")
}
