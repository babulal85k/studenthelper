package com.studenthelper.app.feature.tools.photoeditor.filters

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorFilterPreset
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoAdjustments
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Non-destructive photo & document adjustment engine supporting:
 * Brightness, Contrast, Saturation, Exposure, Highlights, Shadows, Temperature, Tint,
 * Sharpness, Noise Reduction, Grayscale, Black & White, Document Enhancement, and Filter Presets.
 */
object PhotoAdjustmentEngine {

    fun applyAdjustments(source: Bitmap, adjustments: PhotoAdjustments): Bitmap {
        if (adjustments.isIdentity) return source

        // Merge preset defaults on top of user adjustments cleanly
        val effective = resolveEffectiveAdjustments(adjustments)

        var working = applyColorMatrixPass(source, effective)
        val afterCpu = applyCpuOnlyPassesInternal(working, effective, recycleIntermediateSource = working !== source)
        working = afterCpu
        return working
    }

    /**
     * Returns true when [adjustments] requires CPU pixel loops (Highlights, Shadows, B&W threshold,
     * Document Enhancement, Noise Reduction, or Sharpness). When false, the entire adjustment set
     * runs 100% on the GPU via [buildGpuColorMatrixArray] with zero bitmap allocations.
     */
    fun requiresCpuPixelPass(adjustments: PhotoAdjustments): Boolean {
        if (adjustments.isIdentity) return false
        val eff = resolveEffectiveAdjustments(adjustments)
        return abs(eff.highlights) > 0.01f ||
            abs(eff.shadows) > 0.01f ||
            eff.blackAndWhite ||
            eff.documentEnhancement ||
            eff.noiseReduction > 0.02f ||
            eff.sharpness > 0.02f
    }

    /**
     * Applies ONLY the CPU-only tonal/document/noise/sharpness passes onto a preview bitmap.
     * ColorMatrix adjustments (Brightness, Contrast, Saturation, Exposure, Temperature, Tint, Grayscale)
     * are intentionally left to the GPU [androidx.compose.ui.graphics.ColorFilter.colorMatrix] pass
     * for 60/120 FPS zero-allocation slider feedback.
     */
    fun applyCpuOnlyPasses(source: Bitmap, adjustments: PhotoAdjustments): Bitmap {
        if (!requiresCpuPixelPass(adjustments)) return source
        val effective = resolveEffectiveAdjustments(adjustments)
        return applyCpuOnlyPassesInternal(source, effective, recycleIntermediateSource = false)
    }

    /**
     * Builds the 20-element 4x5 RGBA ColorMatrix array for GPU-accelerated Compose preview rendering.
     * Returns null when the color matrix is identity (no GPU color filter needed).
     */
    fun buildGpuColorMatrixArray(adjustments: PhotoAdjustments): FloatArray? {
        if (adjustments.isIdentity) return null
        val eff = resolveEffectiveAdjustments(adjustments)
        val matrix = buildAndroidColorMatrix(eff) ?: return null
        return matrix.array.copyOf()
    }

    private fun applyCpuOnlyPassesInternal(
        source: Bitmap,
        effective: PhotoAdjustments,
        recycleIntermediateSource: Boolean
    ): Bitmap {
        var working = source
        var ownsWorking = recycleIntermediateSource

        if (abs(effective.highlights) > 0.01f ||
            abs(effective.shadows) > 0.01f ||
            effective.blackAndWhite ||
            effective.documentEnhancement
        ) {
            val next = applyTonalAndDocumentPass(working, effective)
            if (next !== working && ownsWorking && !working.isRecycled) working.recycle()
            working = next
            ownsWorking = true
        }

        if (effective.noiseReduction > 0.02f) {
            val next = applyNoiseReduction(working, effective.noiseReduction)
            if (next !== working && ownsWorking && !working.isRecycled) working.recycle()
            working = next
            ownsWorking = true
        }

        if (effective.sharpness > 0.02f) {
            val next = applyUnsharpMask(working, effective.sharpness)
            if (next !== working && ownsWorking && !working.isRecycled) working.recycle()
            working = next
        }

        return working
    }

    internal fun resolveEffectiveAdjustments(adj: PhotoAdjustments): PhotoAdjustments {
        return when (adj.filterPreset) {
            EditorFilterPreset.ORIGINAL -> adj
            EditorFilterPreset.DOCUMENT_CLEAN -> adj.copy(
                contrast = (adj.contrast * 1.18f).coerceIn(0.4f, 2.2f),
                brightness = (adj.brightness + 0.08f).coerceIn(-1f, 1f),
                sharpness = max(adj.sharpness, 0.35f),
                documentEnhancement = true
            )
            EditorFilterPreset.MAGIC_SCAN -> adj.copy(
                contrast = (adj.contrast * 1.32f).coerceIn(0.4f, 2.2f),
                saturation = (adj.saturation * 1.12f).coerceIn(0f, 2f),
                sharpness = max(adj.sharpness, 0.45f),
                documentEnhancement = true
            )
            EditorFilterPreset.GRAYSCALE -> adj.copy(grayscale = true)
            EditorFilterPreset.BLACK_AND_WHITE -> adj.copy(
                grayscale = true,
                blackAndWhite = true,
                contrast = max(adj.contrast, 1.35f)
            )
            EditorFilterPreset.PORTRAIT_CRISP -> adj.copy(
                contrast = (adj.contrast * 1.08f).coerceIn(0.4f, 2.2f),
                saturation = (adj.saturation * 1.08f).coerceIn(0f, 2f),
                shadows = (adj.shadows + 0.15f).coerceIn(-1f, 1f),
                sharpness = max(adj.sharpness, 0.25f)
            )
            EditorFilterPreset.WARM_NATURAL -> adj.copy(
                temperature = (adj.temperature + 0.28f).coerceIn(-1f, 1f),
                saturation = (adj.saturation * 1.06f).coerceIn(0f, 2f)
            )
            EditorFilterPreset.COOL_CLEAR -> adj.copy(
                temperature = (adj.temperature - 0.25f).coerceIn(-1f, 1f),
                contrast = (adj.contrast * 1.06f).coerceIn(0.4f, 2.2f)
            )
        }
    }

    private fun buildAndroidColorMatrix(adj: PhotoAdjustments): ColorMatrix? {
        val combined = ColorMatrix()
        var modified = false

        // Exposure multiplier (EV stops: 2^(ev * 0.5))
        if (abs(adj.exposure) > 0.01f) {
            val expGain = 2.0.pow((adj.exposure * 0.5).toDouble()).toFloat()
            combined.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        expGain, 0f, 0f, 0f, 0f,
                        0f, expGain, 0f, 0f, 0f,
                        0f, 0f, expGain, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            modified = true
        }

        // Temperature & Tint white-balance shifts
        if (abs(adj.temperature) > 0.01f || abs(adj.tint) > 0.01f) {
            val rScale = (1f + adj.temperature * 0.18f + adj.tint * 0.08f).coerceIn(0.6f, 1.5f)
            val gScale = (1f - adj.tint * 0.14f).coerceIn(0.6f, 1.5f)
            val bScale = (1f - adj.temperature * 0.18f + adj.tint * 0.08f).coerceIn(0.6f, 1.5f)
            combined.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        rScale, 0f, 0f, 0f, 0f,
                        0f, gScale, 0f, 0f, 0f,
                        0f, 0f, bScale, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            modified = true
        }

        // Saturation or Grayscale
        if (adj.grayscale || adj.blackAndWhite) {
            combined.postConcat(ColorMatrix().apply { setSaturation(0f) })
            modified = true
        } else if (abs(adj.saturation - 1f) > 0.01f) {
            combined.postConcat(ColorMatrix().apply { setSaturation(adj.saturation.coerceIn(0f, 2f)) })
            modified = true
        }

        // Contrast & Brightness
        val c = adj.contrast.coerceIn(0.4f, 2.2f)
        val b = adj.brightness.coerceIn(-1f, 1f) * 100f
        if (abs(c - 1f) > 0.01f || abs(b) > 0.5f) {
            val t = (1f - c) * 128f + b
            combined.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        c, 0f, 0f, 0f, t,
                        0f, c, 0f, 0f, t,
                        0f, 0f, c, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            modified = true
        }

        return if (modified) combined else null
    }

    private fun applyColorMatrixPass(source: Bitmap, adj: PhotoAdjustments): Bitmap {
        val combined = buildAndroidColorMatrix(adj) ?: return source
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(combined)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    private fun applyTonalAndDocumentPass(source: Bitmap, adj: PhotoAdjustments): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val shadowsAdj = adj.shadows.coerceIn(-1f, 1f)
        val highlightsAdj = adj.highlights.coerceIn(-1f, 1f)

        // Compute adaptive document luminance threshold if B&W or document enhancement is enabled
        var avgLuma = 128
        if (adj.blackAndWhite || adj.documentEnhancement) {
            var sum = 0L
            val step = max(1, pixels.size / 4000)
            var samples = 0
            var i = 0
            while (i < pixels.size) {
                val p = pixels[i]
                sum += (((p shr 16) and 0xFF) * 77 + ((p shr 8) and 0xFF) * 150 + (p and 0xFF) * 29) shr 8
                samples++
                i += step
            }
            if (samples > 0) avgLuma = (sum / samples).toInt()
        }

        val bwThreshold = (avgLuma - 14).coerceIn(95, 185)
        val docWhiteCutoff = (avgLuma + 28).coerceIn(165, 232)

        for (i in pixels.indices) {
            val px = pixels[i]
            val a = (px ushr 24) and 0xFF
            var r = (px shr 16) and 0xFF
            var g = (px shr 8) and 0xFF
            var b = px and 0xFF

            val luma = (r * 77 + g * 150 + b * 29) shr 8

            if (adj.blackAndWhite) {
                val v = if (luma >= bwThreshold) 255 else 14
                pixels[i] = Color.argb(a, v, v, v)
                continue
            }

            if (adj.documentEnhancement) {
                if (luma >= docWhiteCutoff) {
                    // Gently lift paper background toward crisp white without clipping ink
                    val lift = ((luma - docWhiteCutoff) * 1.4f).roundToInt()
                    r = min(255, r + lift)
                    g = min(255, g + lift)
                    b = min(255, b + lift)
                } else if (luma < avgLuma - 24) {
                    // Deepen ink strokes for legibility
                    r = (r * 0.86f).roundToInt().coerceIn(0, 255)
                    g = (g * 0.86f).roundToInt().coerceIn(0, 255)
                    b = (b * 0.86f).roundToInt().coerceIn(0, 255)
                }
            }

            if (abs(shadowsAdj) > 0.01f && luma < 128) {
                val weight = (1f - luma / 128f)
                val delta = (shadowsAdj * 52f * weight).roundToInt()
                r = (r + delta).coerceIn(0, 255)
                g = (g + delta).coerceIn(0, 255)
                b = (b + delta).coerceIn(0, 255)
            }

            if (abs(highlightsAdj) > 0.01f && luma > 128) {
                val weight = (luma - 128f) / 127f
                val delta = (highlightsAdj * 52f * weight).roundToInt()
                r = (r + delta).coerceIn(0, 255)
                g = (g + delta).coerceIn(0, 255)
                b = (b + delta).coerceIn(0, 255)
            }

            pixels[i] = Color.argb(a, r, g, b)
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyNoiseReduction(source: Bitmap, strength: Float): Bitmap {
        val alpha = (strength.coerceIn(0f, 1f) * 0.65f)
        val w = source.width
        val h = source.height
        if (w < 3 || h < 3) return source

        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        System.arraycopy(src, 0, dst, 0, src.size)

        // Edge-preserving 3x3 cross average (smooths flat noise while preserving text/face edges)
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val c = src[row + x]
                val a = (c ushr 24) and 0xFF
                val cr = (c shr 16) and 0xFF
                val cg = (c shr 8) and 0xFF
                val cb = c and 0xFF

                val n1 = src[row + x - 1]
                val n2 = src[row + x + 1]
                val n3 = src[row - w + x]
                val n4 = src[row + w + x]

                val avgR = (cr + ((n1 shr 16) and 0xFF) + ((n2 shr 16) and 0xFF) + ((n3 shr 16) and 0xFF) + ((n4 shr 16) and 0xFF)) / 5
                val avgG = (cg + ((n1 shr 8) and 0xFF) + ((n2 shr 8) and 0xFF) + ((n3 shr 8) and 0xFF) + ((n4 shr 8) and 0xFF)) / 5
                val avgB = (cb + (n1 and 0xFF) + (n2 and 0xFF) + (n3 and 0xFF) + (n4 and 0xFF)) / 5

                val edgeDiff = abs(cr - avgR) + abs(cg - avgG) + abs(cb - avgB)
                val localWeight = if (edgeDiff > 75) alpha * 0.2f else alpha

                val outR = (cr + (avgR - cr) * localWeight).roundToInt().coerceIn(0, 255)
                val outG = (cg + (avgG - cg) * localWeight).roundToInt().coerceIn(0, 255)
                val outB = (cb + (avgB - cb) * localWeight).roundToInt().coerceIn(0, 255)
                dst[row + x] = Color.argb(a, outR, outG, outB)
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(dst, 0, w, 0, 0, w, h)
        return out
    }

    private fun applyUnsharpMask(source: Bitmap, amount: Float): Bitmap {
        val k = amount.coerceIn(0f, 1f) * 0.85f
        val w = source.width
        val h = source.height
        if (w < 3 || h < 3) return source

        val src = IntArray(w * h)
        val dst = IntArray(w * h)
        source.getPixels(src, 0, w, 0, 0, w, h)
        System.arraycopy(src, 0, dst, 0, src.size)

        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val c = src[row + x]
                val a = (c ushr 24) and 0xFF
                val cr = (c shr 16) and 0xFF
                val cg = (c shr 8) and 0xFF
                val cb = c and 0xFF

                val l = src[row + x - 1]
                val r = src[row + x + 1]
                val u = src[row - w + x]
                val d = src[row + w + x]

                val blurR = (((l shr 16) and 0xFF) + ((r shr 16) and 0xFF) + ((u shr 16) and 0xFF) + ((d shr 16) and 0xFF)) / 4
                val blurG = (((l shr 8) and 0xFF) + ((r shr 8) and 0xFF) + ((u shr 8) and 0xFF) + ((d shr 8) and 0xFF)) / 4
                val blurB = ((l and 0xFF) + (r and 0xFF) + (u and 0xFF) + (d and 0xFF)) / 4

                val outR = (cr + (cr - blurR) * k).roundToInt().coerceIn(0, 255)
                val outG = (cg + (cg - blurG) * k).roundToInt().coerceIn(0, 255)
                val outB = (cb + (cb - blurB) * k).roundToInt().coerceIn(0, 255)
                dst[row + x] = Color.argb(a, outR, outG, outB)
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(dst, 0, w, 0, 0, w, h)
        return out
    }
}
