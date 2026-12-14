package com.studenthelper.app.feature.tools.photoeditor.crop

import android.graphics.Bitmap
import com.studenthelper.app.feature.tools.photoeditor.domain.CropAspectPreset
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorPoint
import com.studenthelper.app.feature.tools.photoeditor.domain.PerspectiveQuad
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class QuadCorner {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_RIGHT,
    BOTTOM_LEFT
}

data class BoundaryDetectionResult(
    val quad: PerspectiveQuad,
    val confidence: Float,
    val detectedAutomatic: Boolean
)

/**
 * Smart 4-corner document boundary detector and accurate touch-to-image coordinate mapper.
 * Runs entirely on-device on a memory-safe downsampled grid to avoid OOM on high-MP photos.
 */
object CropAndBoundaryEngine {

    /**
     * Detects the 4 extreme document corners from luminance gradients on a downsampled bitmap.
     * Falls back cleanly to a gentle 6% inset quad if no clear document border is present.
     */
    fun detectDocumentBoundary(bitmap: Bitmap): BoundaryDetectionResult {
        val sampleMax = 240
        val scale = min(1f, sampleMax.toFloat() / max(1, max(bitmap.width, bitmap.height)).toFloat())
        val sw = max(32, (bitmap.width * scale).roundToInt())
        val sh = max(32, (bitmap.height * scale).roundToInt())

        val small = if (sw < bitmap.width || sh < bitmap.height) {
            Bitmap.createScaledBitmap(bitmap, sw, sh, true)
        } else {
            bitmap
        }

        return try {
            val pixels = IntArray(sw * sh)
            small.getPixels(pixels, 0, sw, 0, 0, sw, sh)
            val luma = IntArray(sw * sh) { i ->
                val c = pixels[i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                (r * 77 + g * 150 + b * 29) shr 8
            }
            detectQuadFromLuminanceGrid(luma, sw, sh)
        } finally {
            if (small !== bitmap && !small.isRecycled) {
                small.recycle()
            }
        }
    }

    /**
     * Pure JVM-testable 4-corner contour boundary detector operating on a grayscale luminance grid.
     * Uses directional extremes (min(x+y), max(x-y), max(x+y), min(x-y)) over strong Sobel edge pixels
     * to locate skewed perspective document corners accurately.
     */
    internal fun detectQuadFromLuminanceGrid(
        luma: IntArray,
        width: Int,
        height: Int
    ): BoundaryDetectionResult {
        if (width < 16 || height < 16 || luma.size < width * height) {
            return BoundaryDetectionResult(defaultInsetQuad(), 0f, false)
        }

        // Compute Sobel gradient magnitude and adaptive threshold
        val grads = IntArray(width * height)
        var maxGrad = 0
        var sumGrad = 0L
        var count = 0
        for (y in 2 until height - 2) {
            for (x in 2 until width - 2) {
                val gx = -luma[(y - 1) * width + (x - 1)] + luma[(y - 1) * width + (x + 1)] -
                    2 * luma[y * width + (x - 1)] + 2 * luma[y * width + (x + 1)] -
                    luma[(y + 1) * width + (x - 1)] + luma[(y + 1) * width + (x + 1)]
                val gy = -luma[(y - 1) * width + (x - 1)] - 2 * luma[(y - 1) * width + x] - luma[(y - 1) * width + (x + 1)] +
                    luma[(y + 1) * width + (x - 1)] + 2 * luma[(y + 1) * width + x] + luma[(y + 1) * width + (x + 1)]
                val mag = abs(gx) + abs(gy)
                grads[y * width + x] = mag
                if (mag > maxGrad) maxGrad = mag
                sumGrad += mag
                count++
            }
        }

        if (maxGrad < 60 || count == 0) {
            return BoundaryDetectionResult(defaultInsetQuad(), 0.1f, false)
        }

        val meanGrad = (sumGrad / count).toInt()
        val threshold = max(90, max(meanGrad * 3, (maxGrad * 0.28f).toInt()))

        var tlScore = Int.MAX_VALUE
        var trScore = Int.MIN_VALUE
        var brScore = Int.MIN_VALUE
        var blScore = Int.MAX_VALUE

        var tlX = (width * 0.06f).toInt()
        var tlY = (height * 0.06f).toInt()
        var trX = (width * 0.94f).toInt()
        var trY = (height * 0.06f).toInt()
        var brX = (width * 0.94f).toInt()
        var brY = (height * 0.94f).toInt()
        var blX = (width * 0.06f).toInt()
        var blY = (height * 0.94f).toInt()

        var edgePixels = 0
        for (y in 2 until height - 2) {
            for (x in 2 until width - 2) {
                if (grads[y * width + x] >= threshold) {
                    edgePixels++
                    val sum = x + y
                    val diff = x - y
                    if (sum < tlScore) {
                        tlScore = sum; tlX = x; tlY = y
                    }
                    if (diff > trScore) {
                        trScore = diff; trX = x; trY = y
                    }
                    if (sum > brScore) {
                        brScore = sum; brX = x; brY = y
                    }
                    if (diff < blScore) {
                        blScore = diff; blX = x; blY = y
                    }
                }
            }
        }

        if (edgePixels < 24) {
            return BoundaryDetectionResult(defaultInsetQuad(), 0.2f, false)
        }

        val candidate = PerspectiveQuad(
            topLeft = EditorPoint(tlX.toFloat() / width, tlY.toFloat() / height),
            topRight = EditorPoint(trX.toFloat() / width, trY.toFloat() / height),
            bottomRight = EditorPoint(brX.toFloat() / width, brY.toFloat() / height),
            bottomLeft = EditorPoint(blX.toFloat() / width, blY.toFloat() / height)
        ).clamped()

        val area = computeQuadArea(candidate)
        if (area < 0.14f || area > 0.97f || !isValidConvexQuad(candidate)) {
            return BoundaryDetectionResult(defaultInsetQuad(), 0.25f, false)
        }

        val confidence = ((area * 0.6f) + min(0.4f, edgePixels / 400f)).coerceIn(0.45f, 0.95f)
        return BoundaryDetectionResult(
            quad = candidate,
            confidence = confidence,
            detectedAutomatic = true
        )
    }

    /**
     * Builds a centered rectangular quad matching [preset] inside an image of size [imageWidth]×[imageHeight].
     */
    fun buildQuadForAspectPreset(
        preset: CropAspectPreset,
        imageWidth: Int,
        imageHeight: Int
    ): PerspectiveQuad {
        val ratio = preset.ratioWidthToHeight ?: return PerspectiveQuad.FULL
        if (imageWidth <= 0 || imageHeight <= 0) return PerspectiveQuad.FULL

        val imageRatio = imageWidth.toFloat() / imageHeight.toFloat()
        val (normW, normH) = if (imageRatio > ratio) {
            // Image is wider than target ratio -> full height, narrower width
            val w = (ratio / imageRatio).coerceIn(0.1f, 1f)
            w to 1f
        } else {
            // Image is taller than target ratio -> full width, shorter height
            val h = (imageRatio / ratio).coerceIn(0.1f, 1f)
            1f to h
        }

        val left = (1f - normW) / 2f
        val top = (1f - normH) / 2f
        val right = left + normW
        val bottom = top + normH

        return PerspectiveQuad(
            topLeft = EditorPoint(left, top),
            topRight = EditorPoint(right, top),
            bottomRight = EditorPoint(right, bottom),
            bottomLeft = EditorPoint(left, bottom)
        ).clamped()
    }

    /**
     * Updates a dragged corner safely without inverting or collapsing the quadrilateral.
     * When [lockedAspectRatio] is non-null (non-freeform rectangular crop), maintains the aspect ratio cleanly.
     */
    fun updateQuadCorner(
        quad: PerspectiveQuad,
        corner: QuadCorner,
        newPoint: EditorPoint,
        lockedAspectRatio: Float? = null,
        imageWidth: Int = 1000,
        imageHeight: Int = 1000
    ): PerspectiveQuad {
        val pt = newPoint.clamped()
        val minGap = 0.08f

        if (lockedAspectRatio != null && imageWidth > 0 && imageHeight > 0) {
            // Keep rectangular crop locked to target aspect ratio
            val imgRatio = imageWidth.toFloat() / imageHeight.toFloat()
            val normRatio = lockedAspectRatio / imgRatio // normWidth / normHeight

            var left = min(quad.topLeft.x, quad.bottomLeft.x)
            var right = max(quad.topRight.x, quad.bottomRight.x)
            var top = min(quad.topLeft.y, quad.topRight.y)
            var bottom = max(quad.bottomLeft.y, quad.bottomRight.y)

            when (corner) {
                QuadCorner.TOP_LEFT -> {
                    left = pt.x.coerceIn(0f, right - minGap)
                    val w = right - left
                    val h = (w / normRatio).coerceIn(minGap, bottom)
                    top = (bottom - h).coerceIn(0f, bottom - minGap)
                    left = (right - (bottom - top) * normRatio).coerceIn(0f, right - minGap)
                }
                QuadCorner.TOP_RIGHT -> {
                    right = pt.x.coerceIn(left + minGap, 1f)
                    val w = right - left
                    val h = (w / normRatio).coerceIn(minGap, bottom)
                    top = (bottom - h).coerceIn(0f, bottom - minGap)
                    right = (left + (bottom - top) * normRatio).coerceIn(left + minGap, 1f)
                }
                QuadCorner.BOTTOM_RIGHT -> {
                    right = pt.x.coerceIn(left + minGap, 1f)
                    val w = right - left
                    val h = (w / normRatio).coerceIn(minGap, 1f - top)
                    bottom = (top + h).coerceIn(top + minGap, 1f)
                    right = (left + (bottom - top) * normRatio).coerceIn(left + minGap, 1f)
                }
                QuadCorner.BOTTOM_LEFT -> {
                    left = pt.x.coerceIn(0f, right - minGap)
                    val w = right - left
                    val h = (w / normRatio).coerceIn(minGap, 1f - top)
                    bottom = (top + h).coerceIn(top + minGap, 1f)
                    left = (right - (bottom - top) * normRatio).coerceIn(0f, right - minGap)
                }
            }

            return PerspectiveQuad(
                topLeft = EditorPoint(left, top),
                topRight = EditorPoint(right, top),
                bottomRight = EditorPoint(right, bottom),
                bottomLeft = EditorPoint(left, bottom)
            ).clamped()
        }

        // Freeform 4-corner perspective adjustment
        val updated = when (corner) {
            QuadCorner.TOP_LEFT -> quad.copy(
                topLeft = EditorPoint(
                    x = pt.x.coerceAtMost(quad.topRight.x - minGap),
                    y = pt.y.coerceAtMost(quad.bottomLeft.y - minGap)
                )
            )
            QuadCorner.TOP_RIGHT -> quad.copy(
                topRight = EditorPoint(
                    x = pt.x.coerceAtLeast(quad.topLeft.x + minGap),
                    y = pt.y.coerceAtMost(quad.bottomRight.y - minGap)
                )
            )
            QuadCorner.BOTTOM_RIGHT -> quad.copy(
                bottomRight = EditorPoint(
                    x = pt.x.coerceAtLeast(quad.bottomLeft.x + minGap),
                    y = pt.y.coerceAtLeast(quad.topRight.y + minGap)
                )
            )
            QuadCorner.BOTTOM_LEFT -> quad.copy(
                bottomLeft = EditorPoint(
                    x = pt.x.coerceAtMost(quad.bottomRight.x - minGap),
                    y = pt.y.coerceAtLeast(quad.topLeft.y + minGap)
                )
            )
        }.clamped()

        return if (isValidConvexQuad(updated)) updated else quad
    }

    /**
     * Accurate touch-to-normalized-image coordinate transformation accounting for fit-to-screen
     * letterboxing, pinch zoom [zoomScale], and [panOffsetX]/[panOffsetY].
     */
    fun canvasToNormalizedImagePoint(
        touchX: Float,
        touchY: Float,
        canvasWidth: Float,
        canvasHeight: Float,
        imageWidth: Int,
        imageHeight: Int,
        zoomScale: Float = 1f,
        panOffsetX: Float = 0f,
        panOffsetY: Float = 0f
    ): EditorPoint {
        if (canvasWidth <= 0f || canvasHeight <= 0f || imageWidth <= 0 || imageHeight <= 0) {
            return EditorPoint(0.5f, 0.5f)
        }
        val fitRect = computeFitImageRect(canvasWidth, canvasHeight, imageWidth, imageHeight)
        val cx = canvasWidth / 2f
        val cy = canvasHeight / 2f
        val safeZoom = zoomScale.coerceAtLeast(0.5f)

        // Invert zoom/pan transform around canvas center
        val unpannedX = (touchX - cx - panOffsetX) / safeZoom + cx
        val unpannedY = (touchY - cy - panOffsetY) / safeZoom + cy

        val normX = ((unpannedX - fitRect.left) / fitRect.width).coerceIn(0f, 1f)
        val normY = ((unpannedY - fitRect.top) / fitRect.height).coerceIn(0f, 1f)
        return EditorPoint(normX, normY)
    }

    fun normalizedImagePointToCanvas(
        point: EditorPoint,
        canvasWidth: Float,
        canvasHeight: Float,
        imageWidth: Int,
        imageHeight: Int,
        zoomScale: Float = 1f,
        panOffsetX: Float = 0f,
        panOffsetY: Float = 0f
    ): Pair<Float, Float> {
        val fitRect = computeFitImageRect(canvasWidth, canvasHeight, imageWidth, imageHeight)
        val baseX = fitRect.left + point.x * fitRect.width
        val baseY = fitRect.top + point.y * fitRect.height
        val cx = canvasWidth / 2f
        val cy = canvasHeight / 2f
        val finalX = (baseX - cx) * zoomScale + cx + panOffsetX
        val finalY = (baseY - cy) * zoomScale + cy + panOffsetY
        return finalX to finalY
    }

    data class FittedImageRect(
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float
    )

    fun computeFitImageRect(
        canvasWidth: Float,
        canvasHeight: Float,
        imageWidth: Int,
        imageHeight: Int
    ): FittedImageRect {
        if (canvasWidth <= 0f || canvasHeight <= 0f || imageWidth <= 0 || imageHeight <= 0) {
            return FittedImageRect(0f, 0f, max(1f, canvasWidth), max(1f, canvasHeight))
        }
        val imgRatio = imageWidth.toFloat() / imageHeight.toFloat()
        val canvasRatio = canvasWidth / canvasHeight
        return if (imgRatio > canvasRatio) {
            val drawW = canvasWidth
            val drawH = drawW / imgRatio
            FittedImageRect(0f, (canvasHeight - drawH) / 2f, drawW, drawH)
        } else {
            val drawH = canvasHeight
            val drawW = drawH * imgRatio
            FittedImageRect((canvasWidth - drawW) / 2f, 0f, drawW, drawH)
        }
    }

    fun computeQuadArea(q: PerspectiveQuad): Float {
        // Shoelace area in normalized [0..1] square
        val x1 = q.topLeft.x; val y1 = q.topLeft.y
        val x2 = q.topRight.x; val y2 = q.topRight.y
        val x3 = q.bottomRight.x; val y3 = q.bottomRight.y
        val x4 = q.bottomLeft.x; val y4 = q.bottomLeft.y
        return 0.5f * abs(
            (x1 * y2 - x2 * y1) +
                (x2 * y3 - x3 * y2) +
                (x3 * y4 - x4 * y3) +
                (x4 * y1 - x1 * y4)
        )
    }

    fun isValidConvexQuad(q: PerspectiveQuad): Boolean {
        val pts = listOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft)
        var sign = 0
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) < 1e-4f) return false
            val currSign = if (cross > 0f) 1 else -1
            if (sign == 0) sign = currSign else if (sign != currSign) return false
        }
        return true
    }

    private fun defaultInsetQuad(): PerspectiveQuad = PerspectiveQuad(
        topLeft = EditorPoint(0.06f, 0.06f),
        topRight = EditorPoint(0.94f, 0.06f),
        bottomRight = EditorPoint(0.94f, 0.94f),
        bottomLeft = EditorPoint(0.06f, 0.94f)
    )
}
