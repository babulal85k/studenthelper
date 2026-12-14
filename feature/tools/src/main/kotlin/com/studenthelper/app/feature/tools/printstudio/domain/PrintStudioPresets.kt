package com.studenthelper.app.feature.tools.printstudio.domain

import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import kotlinx.serialization.Serializable

/**
 * Editable convenience photo size preset for Print Studio.
 * Explicitly NOT a universal government mandate — users can adjust width, height, and unit
 * to match their official application or institution requirements.
 */
@Serializable
data class PrintPhotoSizePreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val widthMm: Double,
    val heightMm: Double,
    val displayUnit: PhysicalUnit
)

object PrintStudioPresets {

    const val CONVENIENCE_DISCLAIMER =
        "Convenience presets only — verify exact photo dimensions from your official exam or application notice."

    val dpiPresets: List<Int> = listOf(150, 200, 300, 600)

    val examplePhotoSizes: List<PrintPhotoSizePreset> = listOf(
        PrintPhotoSizePreset(
            id = "passport_35x45",
            name = "35 × 45 mm",
            subtitle = "Common passport photo",
            widthMm = 35.0,
            heightMm = 45.0,
            displayUnit = PhysicalUnit.MILLIMETRES
        ),
        PrintPhotoSizePreset(
            id = "square_2x2in",
            name = "2 × 2 in",
            subtitle = "50.8 × 50.8 mm photo",
            widthMm = 50.8,
            heightMm = 50.8,
            displayUnit = PhysicalUnit.INCHES
        ),
        PrintPhotoSizePreset(
            id = "stamp_25x35",
            name = "25 × 35 mm",
            subtitle = "Small ID / stamp size",
            widthMm = 25.0,
            heightMm = 35.0,
            displayUnit = PhysicalUnit.MILLIMETRES
        ),
        PrintPhotoSizePreset(
            id = "id_30x40",
            name = "30 × 40 mm",
            subtitle = "Compact ID photo",
            widthMm = 30.0,
            heightMm = 40.0,
            displayUnit = PhysicalUnit.MILLIMETRES
        ),
        PrintPhotoSizePreset(
            id = "signature_35x15",
            name = "35 × 15 mm",
            subtitle = "Signature strip",
            widthMm = 35.0,
            heightMm = 15.0,
            displayUnit = PhysicalUnit.MILLIMETRES
        )
    )
}
