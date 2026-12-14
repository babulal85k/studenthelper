package com.studenthelper.app.feature.tools.photoeditor.perspective

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import com.studenthelper.app.feature.tools.photoeditor.domain.CropTransformSpec
import com.studenthelper.app.feature.tools.photoeditor.domain.PerspectiveQuad
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Performs orientation (90° rotate, horizontal/vertical flip), 4-corner perspective homography warp,
 * rectangular crop, and fine straighten rotation with largest-inscribed-rectangle auto-crop.
 */
object PerspectiveTransformEngine {

    private const val MAX_WARP_DIM = 3600

    /**
     * Applies orientation + crop/perspective + straighten cleanly without mutating [source].
     * Always returns a new bitmap (or [source] if all transforms are identity).
     */
    fun applyAllTransforms(
        source: Bitmap,
        spec: CropTransformSpec,
        applyCropQuad: Boolean = true
    ): Bitmap {
        var working = applyOrientationAndFlip(
            source = source,
            rotationDegrees = spec.rotationDegrees,
            flipHorizontal = spec.flipHorizontal,
            flipVertical = spec.flipVertical
        )

        if (applyCropQuad && !spec.quad.isFullFrame) {
            val cropped = if (spec.perspectiveEnabled) {
                warpPerspective(working, spec.quad)
            } else {
                cropBoundingRect(working, spec.quad)
            }
            if (cropped !== working && working !== source && !working.isRecycled) {
                working.recycle()
            }
            working = cropped
        }

        if (abs(spec.straightenDegrees) >= 0.05f) {
            val straightened = applyStraighten(working, spec.straightenDegrees)
            if (straightened !== working && working !== source && !working.isRecycled) {
                working.recycle()
            }
            working = straightened
        }

        return working
    }

    fun applyOrientationAndFlip(
        source: Bitmap,
        rotationDegrees: Int,
        flipHorizontal: Boolean,
        flipVertical: Boolean
    ): Bitmap {
        val normRot = ((rotationDegrees % 360) + 360) % 360
        if (normRot == 0 && !flipHorizontal && !flipVertical) return source

        val matrix = Matrix()
        if (normRot != 0) {
            matrix.postRotate(normRot.toFloat())
        }
        if (flipHorizontal || flipVertical) {
            matrix.postScale(
                if (flipHorizontal) -1f else 1f,
                if (flipVertical) -1f else 1f
            )
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    fun warpPerspective(source: Bitmap, quad: PerspectiveQuad): Bitmap {
        val q = quad.clamped()
        val w = source.width.toFloat()
        val h = source.height.toFloat()

        val src = floatArrayOf(
            q.topLeft.x * w, q.topLeft.y * h,
            q.topRight.x * w, q.topRight.y * h,
            q.bottomRight.x * w, q.bottomRight.y * h,
            q.bottomLeft.x * w, q.bottomLeft.y * h
        )

        val topEdge = hypot((src[2] - src[0]).toDouble(), (src[3] - src[1]).toDouble())
        val bottomEdge = hypot((src[4] - src[6]).toDouble(), (src[5] - src[7]).toDouble())
        val leftEdge = hypot((src[6] - src[0]).toDouble(), (src[7] - src[1]).toDouble())
        val rightEdge = hypot((src[4] - src[2]).toDouble(), (src[5] - src[3]).toDouble())

        var outW = max(topEdge, bottomEdge).roundToInt().coerceAtLeast(32)
        var outH = max(leftEdge, rightEdge).roundToInt().coerceAtLeast(32)

        val maxSide = max(outW, outH)
        if (maxSide > MAX_WARP_DIM) {
            val scale = MAX_WARP_DIM.toFloat() / maxSide.toFloat()
            outW = max(32, (outW * scale).roundToInt())
            outH = max(32, (outH * scale).roundToInt())
        }

        val dst = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat()
        )

        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(src, 0, dst, 0, 4)
        if (!ok) {
            return cropBoundingRect(source, q)
        }

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return output
    }

    fun cropBoundingRect(source: Bitmap, quad: PerspectiveQuad): Bitmap {
        val q = quad.clamped()
        val left = (min(q.topLeft.x, q.bottomLeft.x) * source.width).roundToInt()
            .coerceIn(0, max(0, source.width - 2))
        val top = (min(q.topLeft.y, q.topRight.y) * source.height).roundToInt()
            .coerceIn(0, max(0, source.height - 2))
        val right = (max(q.topRight.x, q.bottomRight.x) * source.width).roundToInt()
            .coerceIn(left + 1, source.width)
        val bottom = (max(q.bottomLeft.y, q.bottomRight.y) * source.height).roundToInt()
            .coerceIn(top + 1, source.height)
        return Bitmap.createBitmap(source, left, top, right - left, bottom - top)
    }

    fun applyStraighten(source: Bitmap, angleDegrees: Float): Bitmap {
        val clampedAngle = angleDegrees.coerceIn(-45f, 45f)
        if (abs(clampedAngle) < 0.05f) return source

        val (cropW, cropH) = computeInscribedRectDimensions(
            source.width,
            source.height,
            clampedAngle
        )

        val output = Bitmap.createBitmap(cropW, cropH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val matrix = Matrix().apply {
            postTranslate(-source.width / 2f, -source.height / 2f)
            postRotate(clampedAngle)
            postTranslate(cropW / 2f, cropH / 2f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return output
    }

    /**
     * Computes the largest axis-aligned rectangle (preserving original aspect ratio)
     * that fits completely inside a rectangle of [width]×[height] rotated by [angleDegrees].
     */
    fun computeInscribedRectDimensions(
        width: Int,
        height: Int,
        angleDegrees: Float
    ): Pair<Int, Int> {
        val w = max(1, width).toDouble()
        val h = max(1, height).toDouble()
        val rad = Math.toRadians(abs(angleDegrees.toDouble()))
        val sinA = sin(rad)
        val cosA = cos(rad)
        if (sinA < 1e-6) return width to height

        val wRot = w * cosA + h * sinA
        val hRot = w * sinA + h * cosA
        val scale = min(w / wRot, h / hRot)

        val outW = (w * scale).roundToInt().coerceIn(16, max(16, width))
        val outH = (h * scale).roundToInt().coerceIn(16, max(16, height))
        return outW to outH
    }
}
