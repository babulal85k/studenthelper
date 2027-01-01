package com.studenthelper.app.feature.tools.scanner

import java.io.File
import java.util.UUID

data class NormalizedPoint(
    val x: Float,
    val y: Float
) {
    fun clamped(): NormalizedPoint = NormalizedPoint(
        x = x.coerceIn(0f, 1f),
        y = y.coerceIn(0f, 1f)
    )
}

data class DocumentQuad(
    val topLeft: NormalizedPoint = NormalizedPoint(0.08f, 0.08f),
    val topRight: NormalizedPoint = NormalizedPoint(0.92f, 0.08f),
    val bottomRight: NormalizedPoint = NormalizedPoint(0.92f, 0.92f),
    val bottomLeft: NormalizedPoint = NormalizedPoint(0.08f, 0.92f)
) {
    fun asList(): List<NormalizedPoint> = listOf(topLeft, topRight, bottomRight, bottomLeft)

    companion object {
        val FULL = DocumentQuad(
            topLeft = NormalizedPoint(0f, 0f),
            topRight = NormalizedPoint(1f, 0f),
            bottomRight = NormalizedPoint(1f, 1f),
            bottomLeft = NormalizedPoint(0f, 1f)
        )
    }
}

enum class ScanFilterMode(val label: String) {
    ORIGINAL("Original"),
    SHADOW_CORRECTION("Shadow Fix"),
    GRAYSCALE("Grayscale"),
    BLACK_AND_WHITE("Black & White"),
    COLOR_ENHANCE("Color Boost")
}

enum class OcrScriptOption(val label: String) {
    LATIN_ENGLISH("English / Latin"),
    DEVANAGARI("Devanagari (Hindi / Marathi / Chhattisgarhi)")
}

data class ScannedPage(
    val id: String = UUID.randomUUID().toString(),
    val rawImageFile: File,
    val processedImageFile: File,
    val quad: DocumentQuad = DocumentQuad(),
    val rotationDegrees: Int = 0,
    val filterMode: ScanFilterMode = ScanFilterMode.COLOR_ENHANCE,
    val recognizedText: String? = null
)
