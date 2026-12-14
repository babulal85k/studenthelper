package com.studenthelper.app.feature.tools.photoeditor.dpi

import com.studenthelper.app.feature.tools.photoeditor.domain.DpiDimensionSettings
import com.studenthelper.app.feature.tools.photoeditor.domain.DpiOperationMode
import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Deterministic DPI and physical print dimension calculator.
 *
 * Exact formulas:
 * - Pixels = (Physical dimension in inches * DPI)
 * - Millimetres -> Pixels = (Dimension in mm / 25.4) * DPI
 * - Centimetres -> Pixels = (Dimension in cm / 2.54) * DPI
 */
object DpiDimensionCalculator {

    const val MM_PER_INCH = 25.4
    const val CM_PER_INCH = 2.54
    const val MIN_DPI = 36
    const val MAX_DPI = 2400
    const val MIN_PIXEL_DIM = 16
    const val MAX_PIXEL_DIM = 8192

    val DPI_PRESETS: List<Int> = listOf(72, 96, 150, 200, 300, 600)

    fun toInches(value: Double, unit: PhysicalUnit): Double = when (unit) {
        PhysicalUnit.INCHES -> value
        PhysicalUnit.MILLIMETRES -> value / MM_PER_INCH
        PhysicalUnit.CENTIMETRES -> value / CM_PER_INCH
    }

    fun fromInches(inches: Double, unit: PhysicalUnit): Double = when (unit) {
        PhysicalUnit.INCHES -> inches
        PhysicalUnit.MILLIMETRES -> inches * MM_PER_INCH
        PhysicalUnit.CENTIMETRES -> inches * CM_PER_INCH
    }

    fun convertUnit(value: Double, from: PhysicalUnit, to: PhysicalUnit): Double {
        if (from == to) return value
        return fromInches(toInches(value, from), to)
    }

    fun physicalToPixels(dimension: Double, unit: PhysicalUnit, dpi: Int): Int {
        val safeDpi = dpi.coerceIn(MIN_DPI, MAX_DPI)
        if (dimension <= 0.0) return MIN_PIXEL_DIM
        val pixels = (toInches(dimension, unit) * safeDpi).roundToInt()
        return pixels.coerceIn(MIN_PIXEL_DIM, MAX_PIXEL_DIM)
    }

    fun pixelsToPhysical(pixels: Int, dpi: Int, unit: PhysicalUnit): Double {
        val safeDpi = dpi.coerceIn(MIN_DPI, MAX_DPI)
        val inches = max(1, pixels).toDouble() / safeDpi.toDouble()
        return fromInches(inches, unit)
    }

    fun computeHeightForAspectLock(
        newWidth: Double,
        referenceWidth: Double,
        referenceHeight: Double
    ): Double {
        if (referenceWidth <= 0.0 || referenceHeight <= 0.0) return newWidth
        return newWidth * (referenceHeight / referenceWidth)
    }

    fun computeWidthForAspectLock(
        newHeight: Double,
        referenceWidth: Double,
        referenceHeight: Double
    ): Double {
        if (referenceWidth <= 0.0 || referenceHeight <= 0.0) return newHeight
        return newHeight * (referenceWidth / referenceHeight)
    }

    /**
     * Evaluates effective print dimensions and upscaling quality warnings for a given source pixel size
     * and requested [DpiDimensionSettings].
     */
    fun evaluateOutputMetrics(
        sourceWidthPx: Int,
        sourceHeightPx: Int,
        settings: DpiDimensionSettings
    ): DpiMetricsSummary {
        val safeDpi = settings.dpi.coerceIn(MIN_DPI, MAX_DPI)
        val safeSrcW = max(1, sourceWidthPx)
        val safeSrcH = max(1, sourceHeightPx)

        val finalWidthPx: Int
        val finalHeightPx: Int
        if (settings.operationMode == DpiOperationMode.METADATA_ONLY || !settings.useCustomOutputSize) {
            finalWidthPx = safeSrcW
            finalHeightPx = safeSrcH
        } else {
            finalWidthPx = settings.outputWidthPx.coerceIn(MIN_PIXEL_DIM, MAX_PIXEL_DIM)
            finalHeightPx = settings.outputHeightPx.coerceIn(MIN_PIXEL_DIM, MAX_PIXEL_DIM)
        }

        val printWidthMm = pixelsToPhysical(finalWidthPx, safeDpi, PhysicalUnit.MILLIMETRES)
        val printHeightMm = pixelsToPhysical(finalHeightPx, safeDpi, PhysicalUnit.MILLIMETRES)
        val printWidthIn = pixelsToPhysical(finalWidthPx, safeDpi, PhysicalUnit.INCHES)
        val printHeightIn = pixelsToPhysical(finalHeightPx, safeDpi, PhysicalUnit.INCHES)

        val widthScale = finalWidthPx.toDouble() / safeSrcW.toDouble()
        val heightScale = finalHeightPx.toDouble() / safeSrcH.toDouble()
        val maxUpscaleRatio = max(widthScale, heightScale)
        val isUpscaling = settings.operationMode == DpiOperationMode.RESAMPLE_PIXELS &&
            settings.useCustomOutputSize &&
            maxUpscaleRatio > 1.05

        val upscaleWarning = when {
            isUpscaling && maxUpscaleRatio >= 1.5 ->
                "Upscaling by ${"%.1f".format(maxUpscaleRatio)}× (${safeSrcW}×${safeSrcH} → ${finalWidthPx}×${finalHeightPx} px) will noticeably reduce image sharpness."
            isUpscaling ->
                "Upscaling (${safeSrcW}×${safeSrcH} → ${finalWidthPx}×${finalHeightPx} px) interpolates new pixels and may soften fine details."
            else -> null
        }

        val metadataNote = if (settings.operationMode == DpiOperationMode.METADATA_ONLY) {
            "Metadata-only mode updates print DPI ($safeDpi DPI) without changing actual pixel count (${finalWidthPx}×${finalHeightPx} px)."
        } else {
            null
        }

        return DpiMetricsSummary(
            finalWidthPx = finalWidthPx,
            finalHeightPx = finalHeightPx,
            dpi = safeDpi,
            printWidthMm = printWidthMm,
            printHeightMm = printHeightMm,
            printWidthInches = printWidthIn,
            printHeightInches = printHeightIn,
            isUpscaling = isUpscaling,
            upscaleRatio = maxUpscaleRatio,
            upscaleWarning = upscaleWarning,
            metadataNote = metadataNote
        )
    }

    fun updateSettingsFromDpi(
        current: DpiDimensionSettings,
        newDpi: Int,
        sourceWidthPx: Int,
        sourceHeightPx: Int
    ): DpiDimensionSettings {
        val clampedDpi = newDpi.coerceIn(MIN_DPI, MAX_DPI)
        return if (current.operationMode == DpiOperationMode.METADATA_ONLY) {
            // Preserve pixel dimensions; recalculate physical print size at the new DPI
            val wPx = if (current.useCustomOutputSize) current.outputWidthPx else max(1, sourceWidthPx)
            val hPx = if (current.useCustomOutputSize) current.outputHeightPx else max(1, sourceHeightPx)
            current.copy(
                dpi = clampedDpi,
                outputWidthPx = wPx,
                outputHeightPx = hPx,
                physicalWidth = pixelsToPhysical(wPx, clampedDpi, current.unit),
                physicalHeight = pixelsToPhysical(hPx, clampedDpi, current.unit)
            )
        } else {
            // Resample mode: preserve physical dimensions; recalculate target pixels at the new DPI
            current.copy(
                dpi = clampedDpi,
                useCustomOutputSize = true,
                outputWidthPx = physicalToPixels(current.physicalWidth, current.unit, clampedDpi),
                outputHeightPx = physicalToPixels(current.physicalHeight, current.unit, clampedDpi)
            )
        }
    }

    fun updateSettingsFromPhysicalWidth(
        current: DpiDimensionSettings,
        newWidth: Double
    ): DpiDimensionSettings {
        val safeW = newWidth.coerceAtLeast(1.0)
        val newH = if (current.lockAspectRatio && current.physicalWidth > 0.0 && current.physicalHeight > 0.0) {
            computeHeightForAspectLock(safeW, current.physicalWidth, current.physicalHeight)
        } else {
            current.physicalHeight
        }
        return current.copy(
            physicalWidth = safeW,
            physicalHeight = newH,
            useCustomOutputSize = true,
            operationMode = DpiOperationMode.RESAMPLE_PIXELS,
            outputWidthPx = physicalToPixels(safeW, current.unit, current.dpi),
            outputHeightPx = physicalToPixels(newH, current.unit, current.dpi)
        )
    }

    fun updateSettingsFromPhysicalHeight(
        current: DpiDimensionSettings,
        newHeight: Double
    ): DpiDimensionSettings {
        val safeH = newHeight.coerceAtLeast(1.0)
        val newW = if (current.lockAspectRatio && current.physicalWidth > 0.0 && current.physicalHeight > 0.0) {
            computeWidthForAspectLock(safeH, current.physicalWidth, current.physicalHeight)
        } else {
            current.physicalWidth
        }
        return current.copy(
            physicalWidth = newW,
            physicalHeight = safeH,
            useCustomOutputSize = true,
            operationMode = DpiOperationMode.RESAMPLE_PIXELS,
            outputWidthPx = physicalToPixels(newW, current.unit, current.dpi),
            outputHeightPx = physicalToPixels(safeH, current.unit, current.dpi)
        )
    }

    fun updateSettingsFromPixels(
        current: DpiDimensionSettings,
        newWidthPx: Int?,
        newHeightPx: Int?
    ): DpiDimensionSettings {
        val refW = max(1, current.outputWidthPx).toDouble()
        val refH = max(1, current.outputHeightPx).toDouble()
        val finalW: Int
        val finalH: Int
        when {
            newWidthPx != null && newHeightPx != null -> {
                finalW = newWidthPx.coerceIn(MIN_PIXEL_DIM, MAX_PIXEL_DIM)
                finalH = newHeightPx.coerceIn(MIN_PIXEL_DIM, MAX_PIXEL_DIM)
            }
            newWidthPx != null -> {
                finalW = newWidthPx.coerceIn(MIN_PIXEL_DIM, MAX_PIXEL_DIM)
                finalH = if (current.lockAspectRatio) {
                    computeHeightForAspectLock(finalW.toDouble(), refW, refH)
                        .roundToInt()
                        .coerceIn(MIN_PIXEL_DIM, MAX_PIXEL_DIM)
                } else {
                    current.outputHeightPx
                }
            }
            newHeightPx != null -> {
                finalH = newHeightPx.coerceIn(MIN_PIXEL_DIM, MAX_PIXEL_DIM)
                finalW = if (current.lockAspectRatio) {
                    computeWidthForAspectLock(finalH.toDouble(), refW, refH)
                        .roundToInt()
                        .coerceIn(MIN_PIXEL_DIM, MAX_PIXEL_DIM)
                } else {
                    current.outputWidthPx
                }
            }
            else -> return current
        }

        return current.copy(
            outputWidthPx = finalW,
            outputHeightPx = finalH,
            useCustomOutputSize = true,
            operationMode = DpiOperationMode.RESAMPLE_PIXELS,
            physicalWidth = pixelsToPhysical(finalW, current.dpi, current.unit),
            physicalHeight = pixelsToPhysical(finalH, current.dpi, current.unit)
        )
    }

    fun switchUnit(current: DpiDimensionSettings, newUnit: PhysicalUnit): DpiDimensionSettings {
        if (current.unit == newUnit) return current
        return current.copy(
            unit = newUnit,
            physicalWidth = convertUnit(current.physicalWidth, current.unit, newUnit),
            physicalHeight = convertUnit(current.physicalHeight, current.unit, newUnit)
        )
    }
}

data class DpiMetricsSummary(
    val finalWidthPx: Int,
    val finalHeightPx: Int,
    val dpi: Int,
    val printWidthMm: Double,
    val printHeightMm: Double,
    val printWidthInches: Double,
    val printHeightInches: Double,
    val isUpscaling: Boolean,
    val upscaleRatio: Double,
    val upscaleWarning: String?,
    val metadataNote: String?
)
