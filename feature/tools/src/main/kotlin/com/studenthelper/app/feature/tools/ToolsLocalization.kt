package com.studenthelper.app.feature.tools

import androidx.annotation.StringRes
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.feature.tools.pdf.PdfToolMode
import com.studenthelper.app.feature.tools.photoeditor.domain.CropAspectPreset
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorBackgroundMode
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorFilterPreset
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorToolTab
import com.studenthelper.app.feature.tools.printstudio.domain.PrintStudioToolTab

@StringRes
fun EditorToolTab.labelRes(): Int = when (this) {
    EditorToolTab.RETAKE -> CoreUiR.string.editor_tab_retake
    EditorToolTab.CROP -> CoreUiR.string.editor_tab_crop
    EditorToolTab.ROTATE -> CoreUiR.string.editor_tab_rotate
    EditorToolTab.ADJUST -> CoreUiR.string.editor_tab_adjust
    EditorToolTab.TEXT -> CoreUiR.string.editor_tab_text
    EditorToolTab.FILTERS -> CoreUiR.string.editor_tab_filters
    EditorToolTab.BACKGROUND -> CoreUiR.string.editor_tab_background
    EditorToolTab.ERASER -> CoreUiR.string.editor_tab_eraser
    EditorToolTab.DPI_AND_SIZE -> CoreUiR.string.editor_tab_dpi_size
    EditorToolTab.EXPORT -> CoreUiR.string.action_export
}

@StringRes
fun EditorFilterPreset.labelRes(): Int = when (this) {
    EditorFilterPreset.ORIGINAL -> CoreUiR.string.editor_filter_original
    EditorFilterPreset.DOCUMENT_CLEAN -> CoreUiR.string.editor_doc_enhance
    EditorFilterPreset.MAGIC_SCAN -> CoreUiR.string.editor_filter_magic_scan
    EditorFilterPreset.GRAYSCALE -> CoreUiR.string.editor_grayscale
    EditorFilterPreset.BLACK_AND_WHITE -> CoreUiR.string.editor_filter_bw_crisp
    EditorFilterPreset.PORTRAIT_CRISP -> CoreUiR.string.editor_filter_portrait
    EditorFilterPreset.WARM_NATURAL -> CoreUiR.string.editor_filter_warm
    EditorFilterPreset.COOL_CLEAR -> CoreUiR.string.editor_filter_cool
}

@StringRes
fun EditorBackgroundMode.labelRes(): Int = when (this) {
    EditorBackgroundMode.ORIGINAL -> CoreUiR.string.editor_filter_original
    EditorBackgroundMode.WHITE -> CoreUiR.string.editor_bg_white
    EditorBackgroundMode.LIGHT_BLUE -> CoreUiR.string.editor_bg_light_blue
    EditorBackgroundMode.CUSTOM_SOLID -> CoreUiR.string.editor_bg_custom
    EditorBackgroundMode.TRANSPARENT -> CoreUiR.string.editor_bg_transparent
}

@StringRes
fun CropAspectPreset.labelResOrNull(): Int? = when (this) {
    CropAspectPreset.FREE -> CoreUiR.string.editor_aspect_free
    CropAspectPreset.SIGNATURE -> CoreUiR.string.editor_aspect_signature
    else -> null
}

@StringRes
fun adjustmentControlChipRes(key: String): Int = when (key) {
    "Brightness" -> CoreUiR.string.adj_brightness
    "Contrast" -> CoreUiR.string.adj_contrast
    "Saturation" -> CoreUiR.string.adj_saturation
    "Exposure" -> CoreUiR.string.adj_exposure
    "Highlights" -> CoreUiR.string.adj_highlights
    "Shadows" -> CoreUiR.string.adj_shadows
    "Temperature" -> CoreUiR.string.adj_temperature
    "Tint" -> CoreUiR.string.adj_tint
    "Sharpness" -> CoreUiR.string.adj_sharpness
    "Noise" -> CoreUiR.string.adj_noise_chip
    else -> CoreUiR.string.adj_brightness
}

@StringRes
fun PrintStudioToolTab.labelRes(): Int = when (this) {
    PrintStudioToolTab.ADD_PHOTO -> CoreUiR.string.print_tab_photo
    PrintStudioToolTab.DUPLICATE -> CoreUiR.string.print_tab_edit
    PrintStudioToolTab.DELETE -> CoreUiR.string.action_delete
    PrintStudioToolTab.RESIZE -> CoreUiR.string.print_tab_size
    PrintStudioToolTab.ROTATE -> CoreUiR.string.print_tab_rotate
    PrintStudioToolTab.ALIGN -> CoreUiR.string.print_tab_align
    PrintStudioToolTab.DISTRIBUTE -> CoreUiR.string.print_distribute_title
    PrintStudioToolTab.AUTO_ARRANGE -> CoreUiR.string.print_tab_auto
    PrintStudioToolTab.SPACING -> CoreUiR.string.print_tab_spacing
    PrintStudioToolTab.CUTTING_GUIDES -> CoreUiR.string.print_tab_guides
    PrintStudioToolTab.PAPER_SETTINGS -> CoreUiR.string.print_tab_paper
    PrintStudioToolTab.PRINT -> CoreUiR.string.action_print
}

@StringRes
fun PdfToolMode.labelRes(): Int = when (this) {
    PdfToolMode.IMG_TO_PDF -> CoreUiR.string.pdf_mode_images_to_pdf
    PdfToolMode.PDF_TO_IMG -> CoreUiR.string.pdf_mode_pdf_to_images
    PdfToolMode.MERGE -> CoreUiR.string.pdf_mode_merge
    PdfToolMode.SPLIT -> CoreUiR.string.pdf_mode_split
    PdfToolMode.COMPRESS -> CoreUiR.string.pdf_mode_compress
    PdfToolMode.PAGES -> CoreUiR.string.pdf_mode_pages
    PdfToolMode.ROTATE_SIZE_NUM -> CoreUiR.string.pdf_mode_rotate_size
}
