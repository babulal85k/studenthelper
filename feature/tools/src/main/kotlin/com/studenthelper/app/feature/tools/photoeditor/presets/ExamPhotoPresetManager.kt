package com.studenthelper.app.feature.tools.photoeditor.presets

import com.studenthelper.app.feature.tools.photoeditor.domain.CropAspectPreset
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorBackgroundMode
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorExportFormat
import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import com.studenthelper.app.feature.tools.photoeditor.dpi.DpiDimensionCalculator
import kotlinx.serialization.Serializable

/**
 * Configurable exam document preset.
 *
 * IMPORTANT: Built-in entries are configurable starting examples — NOT mandatory universal standards.
 * Always verify exact pixel, DPI, background, and KB limits from your target application form.
 */
@Serializable
data class ExamDocumentPreset(
    val id: String,
    val name: String,
    val description: String,
    val widthPhysical: Double,
    val heightPhysical: Double,
    val unit: PhysicalUnit,
    val dpi: Int,
    val maxFileSizeKb: Int,
    val minFileSizeKb: Int? = null,
    val acceptedFormats: List<EditorExportFormat> = listOf(EditorExportFormat.JPEG),
    val aspectPreset: CropAspectPreset = CropAspectPreset.FREE,
    val backgroundRequirement: EditorBackgroundMode = EditorBackgroundMode.ORIGINAL,
    val minWidthPx: Int? = null,
    val minHeightPx: Int? = null,
    val isCustomUserPreset: Boolean = false
) {
    val computedWidthPx: Int
        get() = DpiDimensionCalculator.physicalToPixels(widthPhysical, unit, dpi)

    val computedHeightPx: Int
        get() = DpiDimensionCalculator.physicalToPixels(heightPhysical, unit, dpi)
}

object ExamPhotoPresetDefaults {

    const val OFFICIAL_NOTICE_DISCLAIMER =
        "Presets are configurable starting examples. Always verify exact dimensions, DPI, background, and KB limits against your target application form."

    /**
     * Configurable initial example presets covering common exam form uploads.
     * Users can edit or create custom presets from any official portal instruction.
     */
    val configurableExamples: List<ExamDocumentPreset> = listOf(
        ExamDocumentPreset(
            id = "example_passport_photo",
            name = "Passport Photograph (Example)",
            description = "Common 35×45 mm portrait photo @ 300 DPI — check official notice before upload",
            widthPhysical = 35.0,
            heightPhysical = 45.0,
            unit = PhysicalUnit.MILLIMETRES,
            dpi = 300,
            maxFileSizeKb = 100,
            minFileSizeKb = 20,
            acceptedFormats = listOf(EditorExportFormat.JPEG, EditorExportFormat.PNG),
            aspectPreset = CropAspectPreset.PASSPORT_35X45,
            backgroundRequirement = EditorBackgroundMode.WHITE,
            minWidthPx = 200,
            minHeightPx = 230
        ),
        ExamDocumentPreset(
            id = "example_candidate_photo",
            name = "Candidate Photograph (Example)",
            description = "Compact 3.5×4.5 cm portrait @ 200 DPI, <= 50 KB example",
            widthPhysical = 3.5,
            heightPhysical = 4.5,
            unit = PhysicalUnit.CENTIMETRES,
            dpi = 200,
            maxFileSizeKb = 50,
            minFileSizeKb = 10,
            acceptedFormats = listOf(EditorExportFormat.JPEG),
            aspectPreset = CropAspectPreset.PASSPORT_35X45,
            backgroundRequirement = EditorBackgroundMode.WHITE,
            minWidthPx = 200,
            minHeightPx = 230
        ),
        ExamDocumentPreset(
            id = "example_signature",
            name = "Signature (Example)",
            description = "Horizontal 35×15 mm ink signature on white background @ 200 DPI",
            widthPhysical = 35.0,
            heightPhysical = 15.0,
            unit = PhysicalUnit.MILLIMETRES,
            dpi = 200,
            maxFileSizeKb = 20,
            minFileSizeKb = 4,
            acceptedFormats = listOf(EditorExportFormat.JPEG),
            aspectPreset = CropAspectPreset.SIGNATURE,
            backgroundRequirement = EditorBackgroundMode.WHITE,
            minWidthPx = 140,
            minHeightPx = 60
        ),
        ExamDocumentPreset(
            id = "example_left_thumb",
            name = "Left Thumb Impression (Example)",
            description = "30×30 mm left thumb impression @ 200 DPI on clean white paper",
            widthPhysical = 30.0,
            heightPhysical = 30.0,
            unit = PhysicalUnit.MILLIMETRES,
            dpi = 200,
            maxFileSizeKb = 50,
            minFileSizeKb = 10,
            acceptedFormats = listOf(EditorExportFormat.JPEG),
            aspectPreset = CropAspectPreset.SQUARE,
            backgroundRequirement = EditorBackgroundMode.WHITE,
            minWidthPx = 200,
            minHeightPx = 200
        ),
        ExamDocumentPreset(
            id = "example_right_thumb",
            name = "Right Thumb Impression (Example)",
            description = "30×30 mm right thumb impression @ 200 DPI on clean white paper",
            widthPhysical = 30.0,
            heightPhysical = 30.0,
            unit = PhysicalUnit.MILLIMETRES,
            dpi = 200,
            maxFileSizeKb = 50,
            minFileSizeKb = 10,
            acceptedFormats = listOf(EditorExportFormat.JPEG),
            aspectPreset = CropAspectPreset.SQUARE,
            backgroundRequirement = EditorBackgroundMode.WHITE,
            minWidthPx = 200,
            minHeightPx = 200
        ),
        ExamDocumentPreset(
            id = "example_handwritten_declaration",
            name = "Handwritten Declaration (Example)",
            description = "100×50 mm handwritten declaration @ 200 DPI, <= 100 KB example",
            widthPhysical = 100.0,
            heightPhysical = 50.0,
            unit = PhysicalUnit.MILLIMETRES,
            dpi = 200,
            maxFileSizeKb = 100,
            minFileSizeKb = 20,
            acceptedFormats = listOf(EditorExportFormat.JPEG),
            aspectPreset = CropAspectPreset.FREE,
            backgroundRequirement = EditorBackgroundMode.ORIGINAL,
            minWidthPx = 600,
            minHeightPx = 300
        ),
        ExamDocumentPreset(
            id = "example_custom_document",
            name = "Custom A4 Certificate / Document",
            description = "Full A4 (210×297 mm) @ 150 DPI for marksheets, caste/domicile certificates",
            widthPhysical = 210.0,
            heightPhysical = 297.0,
            unit = PhysicalUnit.MILLIMETRES,
            dpi = 150,
            maxFileSizeKb = 300,
            minFileSizeKb = null,
            acceptedFormats = listOf(EditorExportFormat.PDF, EditorExportFormat.JPEG),
            aspectPreset = CropAspectPreset.DOCUMENT_A4,
            backgroundRequirement = EditorBackgroundMode.ORIGINAL
        )
    )
}
