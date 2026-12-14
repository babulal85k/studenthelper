package com.studenthelper.app.feature.tools.scanner

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight luminance-gradient bounding quad detector for CameraX ImageAnalysis.
 * Evaluates frame edge energy along a downsampled grid to locate a document boundary
 * and notifies when the quad remains stable across consecutive frames for auto-capture.
 */
class DocumentEdgeAnalyzer(
    private val onQuadUpdated: (DocumentQuad?, isStableForAutoCapture: Boolean) -> Unit
) : ImageAnalysis.Analyzer {

    private val stabilityTracker = QuadStabilityTracker()

    override fun analyze(image: ImageProxy) {
        try {
            val plane = image.planes.firstOrNull()
            if (plane == null) {
                onQuadUpdated(null, false)
                return
            }

            val width = image.width
            val height = image.height
            val buffer = plane.buffer
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride

            val detected = detectQuadFromLuma(
                width = width,
                height = height,
                rowStride = rowStride,
                pixelStride = pixelStride,
                sampleAt = { x, y ->
                    val offset = y * rowStride + x * pixelStride
                    if (offset in 0 until buffer.limit()) {
                        buffer.get(offset).toInt() and 0xFF
                    } else 0
                }
            )
            val rotated = detected?.let { rotateQuadForSensor(it, image.imageInfo.rotationDegrees) }
            val stable = stabilityTracker.record(rotated)
            onQuadUpdated(rotated, stable)
        } finally {
            image.close()
        }
    }

    internal fun detectQuadFromLuma(
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        sampleAt: (x: Int, y: Int) -> Int
    ): DocumentQuad? {
        if (width < 32 || height < 32 || rowStride <= 0 || pixelStride <= 0) return null

        val stepX = max(4, width / 40)
        val stepY = max(4, height / 40)

        var minX = width
        var minY = height
        var maxX = 0
        var maxY = 0
        var strongEdgeCount = 0

        var y = stepY
        while (y < height - stepY) {
            var x = stepX
            while (x < width - stepX) {
                val gx = abs(sampleAt(x + stepX, y) - sampleAt(x - stepX, y))
                val gy = abs(sampleAt(x, y + stepY) - sampleAt(x, y - stepY))
                if (gx + gy > 55) {
                    strongEdgeCount++
                    minX = min(minX, x)
                    minY = min(minY, y)
                    maxX = max(maxX, x)
                    maxY = max(maxY, y)
                }
                x += stepX
            }
            y += stepY
        }

        if (strongEdgeCount < 18) return null
        val areaFraction = ((maxX - minX).toFloat() / width) * ((maxY - minY).toFloat() / height)
        if (areaFraction < 0.12f || areaFraction > 0.96f) return null

        val left = (minX.toFloat() / width).coerceIn(0.03f, 0.45f)
        val top = (minY.toFloat() / height).coerceIn(0.03f, 0.45f)
        val right = (maxX.toFloat() / width).coerceIn(0.55f, 0.97f)
        val bottom = (maxY.toFloat() / height).coerceIn(0.55f, 0.97f)

        return DocumentQuad(
            topLeft = NormalizedPoint(left, top),
            topRight = NormalizedPoint(right, top),
            bottomRight = NormalizedPoint(right, bottom),
            bottomLeft = NormalizedPoint(left, bottom)
        )
    }

    private fun rotateQuadForSensor(quad: DocumentQuad, rotationDegrees: Int): DocumentQuad {
        fun rotatePt(p: NormalizedPoint): NormalizedPoint = when (((rotationDegrees % 360) + 360) % 360) {
            90 -> NormalizedPoint(1f - p.y, p.x)
            180 -> NormalizedPoint(1f - p.x, 1f - p.y)
            270 -> NormalizedPoint(p.y, 1f - p.x)
            else -> p
        }
        return DocumentQuad(
            topLeft = rotatePt(quad.topLeft),
            topRight = rotatePt(quad.topRight),
            bottomRight = rotatePt(quad.bottomRight),
            bottomLeft = rotatePt(quad.bottomLeft)
        )
    }
}

internal class QuadStabilityTracker(
    private val requiredStableFrames: Int = 6,
    private val maxCornerDelta: Float = 0.045f
) {
    private var previousQuad: DocumentQuad? = null
    private var stableFrames = 0

    fun record(quad: DocumentQuad?): Boolean {
        if (quad == null) {
            previousQuad = null
            stableFrames = 0
            return false
        }
        val prev = previousQuad
        previousQuad = quad
        if (prev == null) {
            stableFrames = 1
            return false
        }

        val maxDelta = maxOf(
            abs(quad.topLeft.x - prev.topLeft.x),
            abs(quad.topLeft.y - prev.topLeft.y),
            abs(quad.topRight.x - prev.topRight.x),
            abs(quad.topRight.y - prev.topRight.y),
            abs(quad.bottomRight.x - prev.bottomRight.x),
            abs(quad.bottomRight.y - prev.bottomRight.y),
            abs(quad.bottomLeft.x - prev.bottomLeft.x),
            abs(quad.bottomLeft.y - prev.bottomLeft.y)
        )

        stableFrames = if (maxDelta <= maxCornerDelta) stableFrames + 1 else 1
        return stableFrames >= requiredStableFrames
    }

    fun reset() {
        previousQuad = null
        stableFrames = 0
    }
}
