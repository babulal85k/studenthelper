package com.studenthelper.app.core.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Real offline photo enhancement presets designed for student portraits,
 * signatures, certificates, marksheets, and scanned exam documents.
 */
enum class PhotoEnhancePreset(val label: String) {
    NONE("Original"),
    AUTO_ENHANCE("Auto Enhance"),
    PASSPORT_STUDIO("Portrait / Passport"),
    DOCUMENT_CRISP("Document Crisp"),
    VIVID_COLOR("Vivid & Sharp")
}

/**
 * Pure Kotlin pixel-level enhancement routines (auto-levels, Gray-World white balance,
 * shadow gamma lift, and 3x3 unsharp mask sharpening) kept Android-free for fast unit tests.
 */
object PhotoEnhanceAlgorithms {

    fun applyAutoLevelsAndWhiteBalance(
        pixels: IntArray,
        levelStrength: Float = 0.75f,
        whiteBalanceStrength: Float = 0.55f,
        gamma: Float = 1.0f
    ): IntArray {
        if (pixels.isEmpty()) return pixels
        val out = IntArray(pixels.size)

        val hist = IntArray(256)
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0

        for (px in pixels) {
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            sumR += r
            sumG += g
            sumB += b
            val lum = ((299 * r + 587 * g + 114 * b) / 1000).coerceIn(0, 255)
            hist[lum]++
        }

        val total = pixels.size
        val lowTarget = (total * 0.02f).roundToInt()
        val highTarget = (total * 0.98f).roundToInt()

        var acc = 0
        var pLow = 0
        for (i in 0..255) {
            acc += hist[i]
            if (acc >= lowTarget) {
                pLow = i
                break
            }
        }
        acc = 0
        var pHigh = 255
        for (i in 0..255) {
            acc += hist[i]
            if (acc >= highTarget) {
                pHigh = i
                break
            }
        }

        val span = max(24, pHigh - pLow).toFloat()
        val avgR = (sumR / total).toFloat().coerceAtLeast(1f)
        val avgG = (sumG / total).toFloat().coerceAtLeast(1f)
        val avgB = (sumB / total).toFloat().coerceAtLeast(1f)
        val grayMean = (avgR + avgG + avgB) / 3f

        // Bounded Gray-World white balance gains so strongly tinted backgrounds never distort skin
        val rawGainR = (grayMean / avgR).coerceIn(0.84f, 1.18f)
        val rawGainG = (grayMean / avgG).coerceIn(0.88f, 1.14f)
        val rawGainB = (grayMean / avgB).coerceIn(0.84f, 1.18f)
        val wb = whiteBalanceStrength.coerceIn(0f, 1f)
        val gainR = 1f + (rawGainR - 1f) * wb
        val gainG = 1f + (rawGainG - 1f) * wb
        val gainB = 1f + (rawGainB - 1f) * wb

        val lvl = levelStrength.coerceIn(0f, 1f)
        val safeGamma = gamma.coerceIn(0.55f, 1.8f)

        // Precompute gamma LUT for fast per-pixel mapping
        val gammaLut = FloatArray(256) { i ->
            ((i / 255f).pow(safeGamma) * 255f)
        }

        fun mapChannel(value: Int, gain: Float): Int {
            val stretched = (((value - pLow) / span) * 255f).coerceIn(0f, 255f)
            val blended = value + (stretched - value) * lvl
            val balanced = (blended * gain).roundToInt().coerceIn(0, 255)
            return gammaLut[balanced].roundToInt().coerceIn(0, 255)
        }

        for (i in pixels.indices) {
            val px = pixels[i]
            val a = px and (0xFF shl 24)
            val r = mapChannel((px ushr 16) and 0xFF, gainR)
            val g = mapChannel((px ushr 8) and 0xFF, gainG)
            val b = mapChannel(px and 0xFF, gainB)
            out[i] = a or (r shl 16) or (g shl 8) or b
        }
        return out
    }

    /**
     * 3x3 Gaussian unsharp mask sharpening: out = orig + amount * (orig - blur3x3).
     * Makes soft portraits and document text noticeably crisper without ringing artifacts.
     */
    fun applyUnsharpMask(
        pixels: IntArray,
        width: Int,
        height: Int,
        amount: Float
    ): IntArray {
        val strength = amount.coerceIn(0f, 1.5f)
        if (strength <= 0.01f || width < 3 || height < 3 || pixels.size < width * height) {
            return pixels.copyOf()
        }

        val out = pixels.copyOf()
        for (y in 1 until height - 1) {
            val rowAbove = (y - 1) * width
            val rowCur = y * width
            val rowBelow = (y + 1) * width
            for (x in 1 until width - 1) {
                val c = pixels[rowCur + x]
                val tl = pixels[rowAbove + x - 1]
                val tc = pixels[rowAbove + x]
                val tr = pixels[rowAbove + x + 1]
                val ml = pixels[rowCur + x - 1]
                val mr = pixels[rowCur + x + 1]
                val bl = pixels[rowBelow + x - 1]
                val bc = pixels[rowBelow + x]
                val br = pixels[rowBelow + x + 1]

                val a = c and (0xFF shl 24)

                val cr = (c ushr 16) and 0xFF
                val blurR = (
                    ((tl ushr 16) and 0xFF) + 2 * ((tc ushr 16) and 0xFF) + ((tr ushr 16) and 0xFF) +
                        2 * ((ml ushr 16) and 0xFF) + 4 * cr + 2 * ((mr ushr 16) and 0xFF) +
                        ((bl ushr 16) and 0xFF) + 2 * ((bc ushr 16) and 0xFF) + ((br ushr 16) and 0xFF)
                    ) / 16f
                val nr = (cr + (cr - blurR) * strength).roundToInt().coerceIn(0, 255)

                val cg = (c ushr 8) and 0xFF
                val blurG = (
                    ((tl ushr 8) and 0xFF) + 2 * ((tc ushr 8) and 0xFF) + ((tr ushr 8) and 0xFF) +
                        2 * ((ml ushr 8) and 0xFF) + 4 * cg + 2 * ((mr ushr 8) and 0xFF) +
                        ((bl ushr 8) and 0xFF) + 2 * ((bc ushr 8) and 0xFF) + ((br ushr 8) and 0xFF)
                    ) / 16f
                val ng = (cg + (cg - blurG) * strength).roundToInt().coerceIn(0, 255)

                val cb = c and 0xFF
                val blurB = (
                    (tl and 0xFF) + 2 * (tc and 0xFF) + (tr and 0xFF) +
                        2 * (ml and 0xFF) + 4 * cb + 2 * (mr and 0xFF) +
                        (bl and 0xFF) + 2 * (bc and 0xFF) + (br and 0xFF)
                    ) / 16f
                val nb = (cb + (cb - blurB) * strength).roundToInt().coerceIn(0, 255)

                out[rowCur + x] = a or (nr shl 16) or (ng shl 8) or nb
            }
        }
        return out
    }
}

/**
 * Offline Bitmap and URI enhancer used by both Photo & Signature Studio and the middle Camera tab.
 * Always produces a new Bitmap / cached file and never overwrites source files.
 */
object PhotoEnhancer {

    fun enhanceBitmap(
        source: Bitmap,
        preset: PhotoEnhancePreset,
        extraSharpness: Float = 0f,
        saturation: Float = 1f,
        recycleSource: Boolean = false
    ): Bitmap {
        val clampedExtraSharp = extraSharpness.coerceIn(0f, 1f)
        val clampedSat = saturation.coerceIn(0f, 2f)
        if (preset == PhotoEnhancePreset.NONE && clampedExtraSharp <= 0.01f && kotlin.math.abs(clampedSat - 1f) <= 0.01f) {
            return source
        }

        val w = source.width
        val h = source.height
        var pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        var presetSharpness = 0f
        var presetSaturation = 1f
        var presetContrast = 1f
        var presetBrightness = 0f

        when (preset) {
            PhotoEnhancePreset.NONE -> Unit
            PhotoEnhancePreset.AUTO_ENHANCE -> {
                pixels = PhotoEnhanceAlgorithms.applyAutoLevelsAndWhiteBalance(
                    pixels = pixels,
                    levelStrength = 0.72f,
                    whiteBalanceStrength = 0.55f,
                    gamma = 0.94f
                )
                presetSharpness = 0.38f
                presetSaturation = 1.08f
                presetContrast = 1.05f
            }
            PhotoEnhancePreset.PASSPORT_STUDIO -> {
                pixels = PhotoEnhanceAlgorithms.applyAutoLevelsAndWhiteBalance(
                    pixels = pixels,
                    levelStrength = 0.58f,
                    whiteBalanceStrength = 0.65f,
                    gamma = 0.87f
                )
                presetSharpness = 0.42f
                presetSaturation = 1.04f
                presetContrast = 1.06f
                presetBrightness = 0.03f
            }
            PhotoEnhancePreset.DOCUMENT_CRISP -> {
                pixels = PhotoEnhanceAlgorithms.applyAutoLevelsAndWhiteBalance(
                    pixels = pixels,
                    levelStrength = 0.92f,
                    whiteBalanceStrength = 0.75f,
                    gamma = 0.85f
                )
                presetSharpness = 0.75f
                presetSaturation = 0.88f
                presetContrast = 1.24f
                presetBrightness = 0.04f
            }
            PhotoEnhancePreset.VIVID_COLOR -> {
                pixels = PhotoEnhanceAlgorithms.applyAutoLevelsAndWhiteBalance(
                    pixels = pixels,
                    levelStrength = 0.80f,
                    whiteBalanceStrength = 0.50f,
                    gamma = 0.95f
                )
                presetSharpness = 0.50f
                presetSaturation = 1.26f
                presetContrast = 1.12f
            }
        }

        val totalSharpness = min(1.35f, presetSharpness + clampedExtraSharp * 1.1f)
        if (totalSharpness > 0.01f) {
            pixels = PhotoEnhanceAlgorithms.applyUnsharpMask(pixels, w, h, totalSharpness)
        }

        val baseBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        baseBitmap.setPixels(pixels, 0, w, 0, 0, w, h)

        val finalSaturation = (presetSaturation * clampedSat).coerceIn(0f, 2.2f)
        val needsColorPass = kotlin.math.abs(finalSaturation - 1f) > 0.01f ||
            kotlin.math.abs(presetContrast - 1f) > 0.01f ||
            kotlin.math.abs(presetBrightness) > 0.005f

        val result = if (needsColorPass) {
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val cm = ColorMatrix()
            cm.setSaturation(finalSaturation)
            val c = presetContrast
            val t = (-0.5f * c + 0.5f) * 255f + presetBrightness * 255f
            cm.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        c, 0f, 0f, 0f, t,
                        0f, c, 0f, 0f, t,
                        0f, 0f, c, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            paint.colorFilter = ColorMatrixColorFilter(cm)
            canvas.drawBitmap(baseBitmap, 0f, 0f, paint)
            baseBitmap.recycle()
            out
        } else {
            baseBitmap
        }

        if (recycleSource && result !== source && !source.isRecycled) {
            source.recycle()
        }
        return result
    }

    suspend fun enhanceUriToFile(
        context: Context,
        sourceUri: Uri,
        preset: PhotoEnhancePreset,
        extraSharpness: Float = 0f,
        saturation: Float = 1f,
        prefix: String = "enhanced"
    ): File = withContext(Dispatchers.IO) {
        val decoded = ImageCropUtils.decodePreviewWithExif(context, sourceUri)?.bitmap
            ?: throw IllegalArgumentException("Unable to decode image for enhancement")
        val enhanced = enhanceBitmap(
            source = decoded,
            preset = preset,
            extraSharpness = extraSharpness,
            saturation = saturation,
            recycleSource = true
        )
        try {
            val dir = File(context.cacheDir, "cropped_imports").apply { mkdirs() }
            val outFile = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { out ->
                enhanced.compress(Bitmap.CompressFormat.JPEG, 94, out)
            }
            outFile
        } finally {
            if (!enhanced.isRecycled) enhanced.recycle()
        }
    }
}
