package com.studenthelper.app.feature.tools.printstudio.engine

import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import com.studenthelper.app.feature.tools.photoeditor.dpi.DpiDimensionCalculator
import com.studenthelper.app.feature.tools.printstudio.domain.PaperConfig
import com.studenthelper.app.feature.tools.printstudio.domain.PrintPhotoObject
import kotlin.math.min
import kotlin.math.roundToInt

data class PhotoResolutionReport(
    val photoId: String,
    val label: String,
    val outputWidthPx: Int,
    val outputHeightPx: Int,
    val effectiveDpi: Int?,
    val upscaleRatio: Double?,
    val warning: String?
)

data class SheetResolutionReport(
    val paperWidthMm: Double,
    val paperHeightMm: Double,
    val paperWidthPoints: Float,
    val paperHeightPoints: Float,
    val sheetWidthPx: Int,
    val sheetHeightPx: Int,
    val targetDpi: Int,
    val photoReports: List<PhotoResolutionReport>,
    val warnings: List<String>
)

/**
 * Integrates the existing [DpiDimensionCalculator] for Passport Photo Print Studio.
 * Computes exact physical -> pixel and physical -> PDF point conversions and flags upscaling/low-DPI photos.
 */
object PrintResolutionCalculator {

    const val POINTS_PER_INCH = 72.0
    const val MIN_PRINT_DPI = 72
    const val MAX_PRINT_DPI = 1200

    fun mmToPixels(mm: Double, dpi: Int): Int =
        DpiDimensionCalculator.physicalToPixels(mm, PhysicalUnit.MILLIMETRES, dpi.coerceIn(MIN_PRINT_DPI, MAX_PRINT_DPI))

    fun mmToPdfPoints(mm: Double): Float =
        ((mm / DpiDimensionCalculator.MM_PER_INCH) * POINTS_PER_INCH).toFloat()

    fun pdfPointsToMm(points: Float): Double =
        (points.toDouble() / POINTS_PER_INCH) * DpiDimensionCalculator.MM_PER_INCH

    fun formatPhysicalDimension(mm: Double, unit: PhysicalUnit): String {
        val v = DpiDimensionCalculator.convertUnit(mm, PhysicalUnit.MILLIMETRES, unit)
        return when (unit) {
            PhysicalUnit.MILLIMETRES -> "${"%.1f".format(v)} mm"
            PhysicalUnit.CENTIMETRES -> "${"%.2f".format(v)} cm"
            PhysicalUnit.INCHES -> "${"%.2f".format(v)} in"
        }
    }

    fun evaluateSheet(
        paper: PaperConfig,
        dpi: Int,
        photos: List<PrintPhotoObject>
    ): SheetResolutionReport {
        val safeDpi = dpi.coerceIn(MIN_PRINT_DPI, MAX_PRINT_DPI)
        val wMm = paper.effectiveWidthMm
        val hMm = paper.effectiveHeightMm

        val sheetWpx = mmToPixels(wMm, safeDpi)
        val sheetHpx = mmToPixels(hMm, safeDpi)
        val warnings = mutableListOf<String>()

        if (paper.borderlessEnabled) {
            warnings.add("Borderless printing is enabled. Not all printers support borderless output on every paper size.")
        }

        val reports = photos.map { photo ->
            val targetWpx = mmToPixels(photo.widthMm, safeDpi)
            val targetHpx = mmToPixels(photo.heightMm, safeDpi)

            val widthIn = photo.widthMm / DpiDimensionCalculator.MM_PER_INCH
            val heightIn = photo.heightMm / DpiDimensionCalculator.MM_PER_INCH

            val effectiveDpi: Int? = if (photo.sourceWidthPx > 0 && photo.sourceHeightPx > 0 && widthIn > 0.0 && heightIn > 0.0) {
                val dpiX = photo.sourceWidthPx / widthIn
                val dpiY = photo.sourceHeightPx / heightIn
                min(dpiX, dpiY).roundToInt()
            } else {
                null
            }

            val upscaleRatio: Double? = if (photo.sourceWidthPx > 0 && photo.sourceHeightPx > 0) {
                maxOf(
                    targetWpx.toDouble() / photo.sourceWidthPx.toDouble(),
                    targetHpx.toDouble() / photo.sourceHeightPx.toDouble()
                )
            } else {
                null
            }

            val photoWarning = when {
                effectiveDpi != null && effectiveDpi < 150 ->
                    "${photo.label}: Low print resolution (~$effectiveDpi effective DPI). Printing at $safeDpi DPI requires upscaling and may appear soft; changing DPI metadata alone does not add detail."
                upscaleRatio != null && upscaleRatio > 1.25 ->
                    "${photo.label}: Upscaling ${"%.2f".format(upscaleRatio)}× to reach $safeDpi DPI (effective ~${effectiveDpi ?: 0} DPI)."
                else -> null
            }
            if (photoWarning != null) warnings.add(photoWarning)

            PhotoResolutionReport(
                photoId = photo.id,
                label = photo.label,
                outputWidthPx = targetWpx,
                outputHeightPx = targetHpx,
                effectiveDpi = effectiveDpi,
                upscaleRatio = upscaleRatio,
                warning = photoWarning
            )
        }

        return SheetResolutionReport(
            paperWidthMm = wMm,
            paperHeightMm = hMm,
            paperWidthPoints = mmToPdfPoints(wMm),
            paperHeightPoints = mmToPdfPoints(hMm),
            sheetWidthPx = sheetWpx,
            sheetHeightPx = sheetHpx,
            targetDpi = safeDpi,
            photoReports = reports,
            warnings = warnings.distinct()
        )
    }
}
