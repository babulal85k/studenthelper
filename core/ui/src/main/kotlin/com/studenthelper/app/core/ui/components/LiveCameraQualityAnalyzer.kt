package com.studenthelper.app.core.ui.components

import android.content.Context
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class LightingStatus(val shortLabel: String) {
    TOO_DARK("Too Dark"),
    DIM("Low Light"),
    TOO_BRIGHT("Too Bright / Glare"),
    UNEVEN_SHADOW("Shadow / Uneven"),
    GOOD("Lighting Good")
}

enum class FocusStatus(val shortLabel: String) {
    MOVING("Hold Steady"),
    BLURRY("Out of Focus"),
    SOFT("Focusing…"),
    SHARP("Sharp Focus")
}

data class CameraQualityState(
    val lightingStatus: LightingStatus = LightingStatus.GOOD,
    val focusStatus: FocusStatus = FocusStatus.SOFT,
    val averageLuma: Float = 128f,
    val sharpnessScore: Float = 0f,
    val motionScore: Float = 0f,
    val quadrantImbalance: Float = 0f,
    val subjectFocusPoint: CropPoint = CropPoint(0.5f, 0.5f),
    val hasAnalyzedFrame: Boolean = false
) {
    val needsTorchAssist: Boolean
        get() = hasAnalyzedFrame &&
            (lightingStatus == LightingStatus.TOO_DARK || lightingStatus == LightingStatus.DIM)

    val needsFocusAssist: Boolean
        get() = hasAnalyzedFrame &&
            focusStatus == FocusStatus.BLURRY

    val isReadyToCapture: Boolean
        get() = hasAnalyzedFrame &&
            lightingStatus == LightingStatus.GOOD &&
            focusStatus == FocusStatus.SHARP

    val lightingProgress: Float
        get() = (averageLuma / 255f).coerceIn(0f, 1f)

    val primaryGuidance: String
        get() = when {
            !hasAnalyzedFrame -> "Checking lighting & focus…"
            focusStatus == FocusStatus.MOVING -> "Hold phone steady for a crisp photo"
            lightingStatus == LightingStatus.TOO_DARK -> "Too dark — turn on Torch or move to brighter light"
            lightingStatus == LightingStatus.TOO_BRIGHT -> "Glare detected — tilt slightly away from bright light"
            lightingStatus == LightingStatus.UNEVEN_SHADOW -> "Uneven shadow on subject — adjust angle or light"
            focusStatus == FocusStatus.BLURRY -> "Subject blurry — tap subject or Focus Assist"
            lightingStatus == LightingStatus.DIM -> "Slightly dim — Torch recommended for clearer text"
            focusStatus == FocusStatus.SOFT -> "Refining focus on subject — hold still"
            else -> "Lighting & focus look great — ready to capture"
        }
}

/**
 * Pure Kotlin luminance-plane analyzer for real-time lighting quality, uneven shadow/glare,
 * subject focus sharpness (Laplacian energy over center ROI), hand motion, and subject centroid.
 * Designed for deterministic JVM testing with fake frame samplers.
 */
class CameraFrameQualityEngine {
    private var previousSignature: FloatArray? = null

    fun reset() {
        previousSignature = null
    }

    fun analyzeLumaGrid(
        width: Int,
        height: Int,
        rotationDegrees: Int = 0,
        isFrontCamera: Boolean = false,
        sampleAt: (x: Int, y: Int) -> Int
    ): CameraQualityState {
        if (width < 16 || height < 16) {
            return CameraQualityState(hasAnalyzedFrame = false)
        }

        val gridCols = 24
        val gridRows = 24
        val stepX = max(2, width / (gridCols + 2))
        val stepY = max(2, height / (gridRows + 2))
        val signature = FloatArray(gridCols * gridRows)

        var lumaSum = 0.0
        var totalSamples = 0
        var darkCount = 0
        var brightCount = 0

        var leftSum = 0.0; var leftCount = 0
        var rightSum = 0.0; var rightCount = 0
        var topSum = 0.0; var topCount = 0
        var bottomSum = 0.0; var bottomCount = 0

        // Center subject ROI: 20%..80% horizontally and vertically
        val roiMinX = (width * 0.20f).toInt()
        val roiMaxX = (width * 0.80f).toInt()
        val roiMinY = (height * 0.20f).toInt()
        val roiMaxY = (height * 0.80f).toInt()

        var laplacianSum = 0.0
        var laplacianSqSum = 0.0
        var laplacianCount = 0

        var weightedX = 0.0
        var weightedY = 0.0
        var weightTotal = 0.0

        val lapStep = max(1, min(stepX, stepY) / 3)
        var sigIdx = 0

        for (gy in 0 until gridRows) {
            val y = ((gy + 1) * stepY).coerceIn(lapStep, height - 1 - lapStep)
            for (gx in 0 until gridCols) {
                val x = ((gx + 1) * stepX).coerceIn(lapStep, width - 1 - lapStep)
                val c = sampleAt(x, y).coerceIn(0, 255)
                signature[sigIdx++] = c.toFloat()

                lumaSum += c
                totalSamples++
                if (c < 45) darkCount++
                if (c > 235) brightCount++

                if (x < width / 2) { leftSum += c; leftCount++ } else { rightSum += c; rightCount++ }
                if (y < height / 2) { topSum += c; topCount++ } else { bottomSum += c; bottomCount++ }

                if (x in roiMinX..roiMaxX && y in roiMinY..roiMaxY) {
                    val l = sampleAt(x - lapStep, y)
                    val r = sampleAt(x + lapStep, y)
                    val u = sampleAt(x, y - lapStep)
                    val d = sampleAt(x, y + lapStep)
                    val lap = (4 * c - l - r - u - d).toDouble()
                    laplacianSum += lap
                    laplacianSqSum += lap * lap
                    laplacianCount++

                    val edgeWeight = abs(lap)
                    if (edgeWeight > 18.0) {
                        weightedX += (x.toDouble() / width.toDouble()) * edgeWeight
                        weightedY += (y.toDouble() / height.toDouble()) * edgeWeight
                        weightTotal += edgeWeight
                    }
                }
            }
        }

        val avgLuma = if (totalSamples > 0) (lumaSum / totalSamples).toFloat() else 128f
        val darkFrac = if (totalSamples > 0) darkCount.toFloat() / totalSamples else 0f
        val brightFrac = if (totalSamples > 0) brightCount.toFloat() / totalSamples else 0f

        val leftAvg = if (leftCount > 0) (leftSum / leftCount).toFloat() else avgLuma
        val rightAvg = if (rightCount > 0) (rightSum / rightCount).toFloat() else avgLuma
        val topAvg = if (topCount > 0) (topSum / topCount).toFloat() else avgLuma
        val bottomAvg = if (bottomCount > 0) (bottomSum / bottomCount).toFloat() else avgLuma
        val quadrantImbalance = max(abs(leftAvg - rightAvg), abs(topAvg - bottomAvg))

        // Laplacian variance in center subject ROI measures edge crispness / focus
        val sharpnessVariance = if (laplacianCount > 0) {
            val mean = laplacianSum / laplacianCount
            ((laplacianSqSum / laplacianCount) - mean * mean).coerceAtLeast(0.0).toFloat()
        } else {
            0f
        }

        // Frame-to-frame motion score
        val prev = previousSignature
        val motion = if (prev != null && prev.size == signature.size) {
            var diffSum = 0f
            for (i in signature.indices) {
                diffSum += abs(signature[i] - prev[i])
            }
            diffSum / signature.size
        } else {
            0f
        }
        previousSignature = signature

        // Subject focus target point (transformed to display coordinates)
        val rawFocusPt = if (weightTotal > 120.0) {
            CropPoint(
                x = (weightedX / weightTotal).toFloat().coerceIn(0.22f, 0.78f),
                y = (weightedY / weightTotal).toFloat().coerceIn(0.22f, 0.78f)
            )
        } else {
            CropPoint(0.5f, 0.5f)
        }
        val displayFocusPt = mapSensorPointToDisplay(rawFocusPt, rotationDegrees, isFrontCamera)

        val lightingStatus = when {
            avgLuma < 62f || darkFrac > 0.55f -> LightingStatus.TOO_DARK
            avgLuma > 220f || brightFrac > 0.36f -> LightingStatus.TOO_BRIGHT
            quadrantImbalance > 58f -> LightingStatus.UNEVEN_SHADOW
            avgLuma < 92f -> LightingStatus.DIM
            else -> LightingStatus.GOOD
        }

        val focusStatus = when {
            motion > 16f -> FocusStatus.MOVING
            sharpnessVariance < 95f -> FocusStatus.BLURRY
            sharpnessVariance < 185f -> FocusStatus.SOFT
            else -> FocusStatus.SHARP
        }

        return CameraQualityState(
            lightingStatus = lightingStatus,
            focusStatus = focusStatus,
            averageLuma = avgLuma,
            sharpnessScore = sharpnessVariance,
            motionScore = motion,
            quadrantImbalance = quadrantImbalance,
            subjectFocusPoint = displayFocusPt,
            hasAnalyzedFrame = true
        )
    }

    internal fun mapSensorPointToDisplay(
        point: CropPoint,
        rotationDegrees: Int,
        isFrontCamera: Boolean
    ): CropPoint {
        val rotated = when (((rotationDegrees % 360) + 360) % 360) {
            90 -> CropPoint(1f - point.y, point.x)
            180 -> CropPoint(1f - point.x, 1f - point.y)
            270 -> CropPoint(point.y, 1f - point.x)
            else -> point
        }
        return if (isFrontCamera) {
            CropPoint(1f - rotated.x, rotated.y).clamped()
        } else {
            rotated.clamped()
        }
    }
}

/**
 * CameraX ImageAnalysis.Analyzer that computes real-time lighting and focus quality
 * directly from the Y plane and runs throttled offline ML Kit scene/object/face identification
 * without blocking or leaking CameraX frames.
 */
class LiveCameraQualityAnalyzer(
    private val context: Context? = null,
    private val isFrontCameraProvider: () -> Boolean,
    private val minIntervalMs: Long = 180L,
    private val minMlIntervalMs: Long = 360L,
    private val onSceneDetected: ((LiveSceneDetection) -> Unit)? = null,
    private val onQualityUpdated: (CameraQualityState) -> Unit
) : ImageAnalysis.Analyzer {

    private val engine = CameraFrameQualityEngine()
    private val mlRunner = LiveSceneMlRunner(context)
    private val isMlBusy = AtomicBoolean(false)
    private var lastAnalyzedMs = 0L
    private var lastMlMs = 0L

    fun resetMotionHistory() {
        engine.reset()
    }

    fun close() {
        mlRunner.close()
    }

    override fun analyze(image: ImageProxy) {
        var handedOffToMl = false
        try {
            val now = System.currentTimeMillis()
            if (now - lastAnalyzedMs >= minIntervalMs) {
                lastAnalyzedMs = now
                val plane = image.planes.firstOrNull()
                if (plane != null) {
                    val width = image.width
                    val height = image.height
                    val buffer = plane.buffer
                    val rowStride = plane.rowStride
                    val pixelStride = plane.pixelStride
                    val limit = buffer.limit()

                    val state = engine.analyzeLumaGrid(
                        width = width,
                        height = height,
                        rotationDegrees = image.imageInfo.rotationDegrees,
                        isFrontCamera = isFrontCameraProvider()
                    ) { x, y ->
                        val offset = y * rowStride + x * pixelStride
                        if (offset in 0 until limit) buffer.get(offset).toInt() and 0xFF else 0
                    }
                    onQualityUpdated(state)
                }
            }

            val sceneCallback = onSceneDetected
            if (sceneCallback != null &&
                now - lastMlMs >= minMlIntervalMs &&
                isMlBusy.compareAndSet(false, true)
            ) {
                lastMlMs = now
                handedOffToMl = true
                mlRunner.processFrameAsync(
                    image = image,
                    onResult = sceneCallback,
                    onFinished = { isMlBusy.set(false) }
                )
            }
        } finally {
            if (!handedOffToMl) {
                image.close()
            }
        }
    }
}
