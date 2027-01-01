package com.studenthelper.app.core.ui.components

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageProxy
import androidx.compose.ui.geometry.Rect
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.label.ImageLabel
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class LiveSceneCategory(val tag: String) {
    SCANNING("Scanning"),
    PERSON("Person"),
    DOCUMENT("Document"),
    SIGNATURE("Signature"),
    OBJECT("Object")
}

data class IdentifiedObjectLabel(
    val name: String,
    val confidence: Float
)

data class DetectedCameraObject(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val label: String,
    val confidence: Float,
    val isPersonFace: Boolean = false
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val area: Float get() = width * height
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

data class LiveSceneDetection(
    val category: LiveSceneCategory = LiveSceneCategory.SCANNING,
    val headline: String = "Scanning scene…",
    val topLabels: List<IdentifiedObjectLabel> = emptyList(),
    val detectedObjects: List<DetectedCameraObject> = emptyList(),
    val uprightImageWidth: Int = 1,
    val uprightImageHeight: Int = 1,
    val primarySubjectCenter: CropPoint? = null
)

/**
 * Pure Kotlin fusion & coordinate-mapping engine combining ML Kit Image Labels,
 * Object Bounding Boxes, and Face Boxes into real-time "what the camera sees" intelligence.
 */
object LiveSceneFusionEngine {

    private val documentKeywords = setOf(
        "paper", "document", "text", "receipt", "newspaper", "book", "magazine",
        "poster", "screenshot", "letter", "font", "page", "notebook", "envelope",
        "card", "business card", "identity document", "certificate", "menu", "flyer"
    )

    private val signatureKeywords = setOf(
        "handwriting", "calligraphy", "ink", "signature", "writing", "pen"
    )

    private val personKeywords = setOf(
        "person", "face", "selfie", "smile", "human", "man", "woman", "portrait",
        "skin", "hair", "beard", "eyebrow", "eyelash", "mouth", "nose", "forehead",
        "chin", "cheek", "head", "ear"
    )

    private val genericNoiseLabels = setOf(
        "room", "indoor", "pattern", "material", "rectangle", "square", "wall",
        "floor", "ceiling", "color", "light", "darkness", "shadow", "space", "line",
        "angle", "shape", "surface", "background"
    )

    fun fuse(
        labels: List<IdentifiedObjectLabel>,
        rawObjects: List<DetectedCameraObject>,
        faceBoxes: List<NormalizedFaceBox>,
        uprightWidth: Int,
        uprightHeight: Int,
        isModelDownloading: Boolean = false
    ): LiveSceneDetection {
        val sortedLabels = labels
            .filter { it.name.isNotBlank() && it.confidence >= 0.48f }
            .sortedByDescending { it.confidence }

        val cleanLabels = sortedLabels
            .filterNot { it.name.lowercase() in genericNoiseLabels }
            .ifEmpty { sortedLabels }
            .distinctBy { it.name.lowercase() }
            .take(4)

        val largestFace = faceBoxes.maxByOrNull { it.areaFraction }
        val hasDocumentLabel = sortedLabels.any { lbl ->
            lbl.confidence >= 0.55f && documentKeywords.any { kw -> lbl.name.lowercase().contains(kw) }
        }
        val hasSignatureLabel = sortedLabels.any { lbl ->
            lbl.confidence >= 0.55f && signatureKeywords.any { kw -> lbl.name.lowercase().contains(kw) }
        }
        val topSpecificObjectLabel = cleanLabels.firstOrNull { lbl ->
            val lower = lbl.name.lowercase()
            lower !in personKeywords
        }

        // Convert faces into drawable person boxes
        val faceObjects = faceBoxes
            .sortedByDescending { it.areaFraction }
            .take(2)
            .map { face ->
                DetectedCameraObject(
                    left = face.left,
                    top = face.top,
                    right = face.right,
                    bottom = face.bottom,
                    label = "Person",
                    confidence = 0.95f,
                    isPersonFace = true
                )
            }

        // Enhance generic object box labels ("Object" / "Home good") with top specific scene label when helpful
        val enrichedObjects = rawObjects
            .filter { it.area >= 0.015f }
            .sortedByDescending { it.area }
            .take(4)
            .map { obj ->
                val isGenericObj = obj.label.isBlank() ||
                    obj.label.equals("Object", ignoreCase = true) ||
                    obj.label.equals("Home good", ignoreCase = true)
                val resolvedLabel = if (isGenericObj && topSpecificObjectLabel != null) {
                    topSpecificObjectLabel.name
                } else if (obj.label.isBlank()) {
                    "Object"
                } else {
                    obj.label
                }
                val resolvedConf = if (isGenericObj && topSpecificObjectLabel != null) {
                    topSpecificObjectLabel.confidence
                } else {
                    obj.confidence
                }
                obj.copy(label = resolvedLabel, confidence = resolvedConf)
            }

        // Merge face boxes + non-overlapping object boxes
        val mergedBoxes = buildList {
            addAll(faceObjects)
            enrichedObjects.forEach { obj ->
                val overlapsFace = faceObjects.any { face ->
                    intersectionOverUnion(face, obj) > 0.45f
                }
                if (!overlapsFace) {
                    add(obj)
                }
            }
        }.take(4)

        // Classify what the camera is primarily seeing
        val isProminentPerson = largestFace != null &&
            (largestFace.areaFraction >= 0.04f || (!hasDocumentLabel && largestFace.areaFraction >= 0.015f))

        val category: LiveSceneCategory
        val headline: String
        when {
            isProminentPerson -> {
                category = LiveSceneCategory.PERSON
                val extra = cleanLabels.firstOrNull { it.name.lowercase() !in personKeywords }
                headline = if (extra != null && extra.confidence >= 0.72f) {
                    "Seeing: Person (${extra.name})"
                } else {
                    "Seeing: Person"
                }
            }
            hasSignatureLabel && hasDocumentLabel -> {
                category = LiveSceneCategory.SIGNATURE
                headline = "Seeing: Handwriting / Signature"
            }
            hasDocumentLabel -> {
                category = LiveSceneCategory.DOCUMENT
                val docLabel = cleanLabels.firstOrNull { lbl ->
                    documentKeywords.any { kw -> lbl.name.lowercase().contains(kw) }
                }?.name ?: "Document"
                headline = if (largestFace != null) {
                    "Seeing: ID / Document ($docLabel)"
                } else {
                    "Seeing: Document ($docLabel)"
                }
            }
            cleanLabels.isNotEmpty() -> {
                category = LiveSceneCategory.OBJECT
                headline = "Seeing: ${cleanLabels.first().name}"
            }
            mergedBoxes.isNotEmpty() -> {
                category = LiveSceneCategory.OBJECT
                headline = "Seeing: ${mergedBoxes.first().label}"
            }
            isModelDownloading -> {
                category = LiveSceneCategory.SCANNING
                headline = "Preparing on-device AI model…"
            }
            else -> {
                category = LiveSceneCategory.SCANNING
                headline = "Point camera at document, person, or object"
            }
        }

        val primaryCenter = when {
            largestFace != null && isProminentPerson -> CropPoint(largestFace.centerX, largestFace.centerY)
            mergedBoxes.isNotEmpty() -> CropPoint(mergedBoxes.first().centerX, mergedBoxes.first().centerY)
            else -> null
        }

        return LiveSceneDetection(
            category = category,
            headline = headline,
            topLabels = cleanLabels,
            detectedObjects = mergedBoxes,
            uprightImageWidth = max(1, uprightWidth),
            uprightImageHeight = max(1, uprightHeight),
            primarySubjectCenter = primaryCenter
        )
    }

    /**
     * Maps a normalized upright ML Kit bounding box [0..1] into PreviewView pixels
     * using exact FILL_CENTER (center-crop) scaling and front-camera mirroring.
     */
    fun mapUprightBoxToPreviewFillCenter(
        box: DetectedCameraObject,
        uprightWidth: Int,
        uprightHeight: Int,
        previewWidth: Float,
        previewHeight: Float,
        isFrontCamera: Boolean
    ): Rect {
        if (uprightWidth <= 0 || uprightHeight <= 0 || previewWidth <= 0f || previewHeight <= 0f) {
            return Rect.Zero
        }
        val scale = max(previewWidth / uprightWidth.toFloat(), previewHeight / uprightHeight.toFloat())
        val scaledW = uprightWidth * scale
        val scaledH = uprightHeight * scale
        val offsetX = (previewWidth - scaledW) / 2f
        val offsetY = (previewHeight - scaledH) / 2f

        val normLeft = if (isFrontCamera) 1f - box.right else box.left
        val normRight = if (isFrontCamera) 1f - box.left else box.right

        val l = (offsetX + normLeft * scaledW).coerceIn(0f, previewWidth)
        val t = (offsetY + box.top * scaledH).coerceIn(0f, previewHeight)
        val r = (offsetX + normRight * scaledW).coerceIn(l, previewWidth)
        val b = (offsetY + box.bottom * scaledH).coerceIn(t, previewHeight)
        return Rect(l, t, r, b)
    }

    private fun intersectionOverUnion(a: DetectedCameraObject, b: DetectedCameraObject): Float {
        val interL = max(a.left, b.left)
        val interT = max(a.top, b.top)
        val interR = kotlin.math.min(a.right, b.right)
        val interB = kotlin.math.min(a.bottom, b.bottom)
        if (interR <= interL || interB <= interT) return 0f
        val interArea = (interR - interL) * (interB - interT)
        val unionArea = a.area + b.area - interArea
        return if (unionArea <= 0f) 0f else interArea / unionArea
    }
}

/**
 * Lightweight on-device Play Services ML Kit runner that executes Image Labeling (400+ objects),
 * Face Detection (exact portrait boxes), and fast Y-plane salient subject localization in parallel
 * on live CameraX frames without bundling large native ML binaries in the APK.
 */
class LiveSceneMlRunner(
    private val appContext: Context? = null
) {

    private val moduleInstallRequested = AtomicBoolean(false)
    private val loggedErrorOnce = AtomicBoolean(false)

    private val imageLabeler by lazy {
        val options = ImageLabelerOptions.Builder()
            .setConfidenceThreshold(0.48f)
            .build()
        ImageLabeling.getClient(options)
    }

    private val faceDetector by lazy {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setMinFaceSize(0.10f)
            .build()
        FaceDetection.getClient(options)
    }

    private fun ensureOptionalModulesRequested() {
        val ctx = appContext ?: return
        if (!moduleInstallRequested.compareAndSet(false, true)) return
        runCatching {
            val request = ModuleInstallRequest.newBuilder()
                .addApi(imageLabeler)
                .addApi(faceDetector)
                .build()
            ModuleInstall.getClient(ctx).installModules(request)
                .addOnFailureListener { err ->
                    Log.w(TAG, "Optional ML Kit module install request failed: ${err.message}")
                }
        }.onFailure { err ->
            Log.w(TAG, "Unable to request ML Kit module install: ${err.message}")
        }
    }

    private fun isModuleUnavailable(error: Throwable?): Boolean {
        val mlKitErr = error as? MlKitException ?: return false
        return mlKitErr.errorCode == MlKitException.UNAVAILABLE
    }

    @OptIn(ExperimentalGetImage::class)
    fun processFrameAsync(
        image: ImageProxy,
        onResult: (LiveSceneDetection) -> Unit,
        onFinished: () -> Unit
    ) {
        val mediaImage = image.image
        if (mediaImage == null) {
            image.close()
            onFinished()
            return
        }

        val rotation = image.imageInfo.rotationDegrees
        val swapsAxes = rotation == 90 || rotation == 270
        val uprightW = if (swapsAxes) image.height else image.width
        val uprightH = if (swapsAxes) image.width else image.height

        // Fast salient object localization from Y-plane luminance contrast (0 MB binary overhead)
        val salientObjectBox = runCatching { extractSalientSubjectBox(image, rotation) }.getOrNull()

        try {
            val inputImage = InputImage.fromMediaImage(mediaImage, rotation)
            val labelTask = imageLabeler.process(inputImage)
            val faceTask = faceDetector.process(inputImage)

            Tasks.whenAllComplete(labelTask, faceTask).addOnCompleteListener {
                try {
                    val labelUnavailable = !labelTask.isSuccessful && isModuleUnavailable(labelTask.exception)
                    val faceUnavailable = !faceTask.isSuccessful && isModuleUnavailable(faceTask.exception)
                    if (labelUnavailable || faceUnavailable) {
                        ensureOptionalModulesRequested()
                    }
                    if (!labelTask.isSuccessful && loggedErrorOnce.compareAndSet(false, true)) {
                        Log.w(TAG, "Image labeling frame failed", labelTask.exception)
                    }

                    val labels: List<IdentifiedObjectLabel> = if (labelTask.isSuccessful) {
                        labelTask.result.orEmpty().map { lbl: ImageLabel ->
                            IdentifiedObjectLabel(name = lbl.text, confidence = lbl.confidence)
                        }
                    } else {
                        emptyList()
                    }

                    val faces: List<NormalizedFaceBox> = if (faceTask.isSuccessful) {
                        faceTask.result.orEmpty().mapNotNull { face: Face ->
                            val box = face.boundingBox
                            val l = (box.left.toFloat() / uprightW).coerceIn(0f, 1f)
                            val t = (box.top.toFloat() / uprightH).coerceIn(0f, 1f)
                            val r = (box.right.toFloat() / uprightW).coerceIn(0f, 1f)
                            val b = (box.bottom.toFloat() / uprightH).coerceIn(0f, 1f)
                            if (r > l && b > t) NormalizedFaceBox(l, t, r, b) else null
                        }
                    } else {
                        emptyList()
                    }

                    val rawObjects: List<DetectedCameraObject> = if (salientObjectBox != null && labels.isNotEmpty()) {
                        listOf(salientObjectBox)
                    } else {
                        emptyList()
                    }

                    val fused = LiveSceneFusionEngine.fuse(
                        labels = labels,
                        rawObjects = rawObjects,
                        faceBoxes = faces,
                        uprightWidth = uprightW,
                        uprightHeight = uprightH,
                        isModelDownloading = (labelUnavailable || faceUnavailable) && labels.isEmpty() && faces.isEmpty()
                    )
                    onResult(fused)
                } finally {
                    image.close()
                    onFinished()
                }
            }
        } catch (err: Throwable) {
            if (loggedErrorOnce.compareAndSet(false, true)) {
                Log.w(TAG, "Live ML Kit scene detection failed", err)
            }
            val fallback = LiveSceneFusionEngine.fuse(
                labels = emptyList(),
                rawObjects = listOfNotNull(salientObjectBox),
                faceBoxes = emptyList(),
                uprightWidth = uprightW,
                uprightHeight = uprightH
            )
            onResult(fallback)
            image.close()
            onFinished()
        }
    }

    /**
     * Computes a normalized upright bounding box around the dominant high-contrast foreground
     * object/document from the CameraX Y-plane in < 2ms.
     */
    private fun extractSalientSubjectBox(
        image: ImageProxy,
        rotationDegrees: Int
    ): DetectedCameraObject? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer.duplicate()
        val width = image.width
        val height = image.height
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        if (width < 32 || height < 32) return null

        val gridW = 24
        val gridH = 24
        val luma = IntArray(gridW * gridH)
        var borderSum = 0L
        var borderCount = 0

        for (gy in 0 until gridH) {
            val py = (gy * (height - 1)) / (gridH - 1)
            for (gx in 0 until gridW) {
                val px = (gx * (width - 1)) / (gridW - 1)
                val idx = py * rowStride + px * pixelStride
                if (idx !in 0 until buffer.limit()) continue
                val v = buffer.get(idx).toInt() and 0xFF
                luma[gy * gridW + gx] = v
                if (gx == 0 || gx == gridW - 1 || gy == 0 || gy == gridH - 1) {
                    borderSum += v
                    borderCount++
                }
            }
        }
        if (borderCount == 0) return null
        val borderMean = (borderSum / borderCount).toInt()

        var minX = gridW
        var minY = gridH
        var maxX = -1
        var maxY = -1
        var activeCount = 0

        for (gy in 1 until gridH - 1) {
            for (gx in 1 until gridW - 1) {
                val v = luma[gy * gridW + gx]
                val gradX = abs(luma[gy * gridW + gx + 1] - luma[gy * gridW + gx - 1])
                val gradY = abs(luma[(gy + 1) * gridW + gx] - luma[(gy - 1) * gridW + gx])
                val contrast = abs(v - borderMean)
                if (gradX + gradY >= 34 || contrast >= 38) {
                    if (gx < minX) minX = gx
                    if (gx > maxX) maxX = gx
                    if (gy < minY) minY = gy
                    if (gy > maxY) maxY = gy
                    activeCount++
                }
            }
        }

        val interiorCells = (gridW - 2) * (gridH - 2)
        val ratio = activeCount.toFloat() / interiorCells.toFloat()
        if (ratio < 0.06f || ratio > 0.92f || maxX <= minX || maxY <= minY) return null

        val nL = (minX.toFloat() / (gridW - 1)).coerceIn(0.05f, 0.90f)
        val nT = (minY.toFloat() / (gridH - 1)).coerceIn(0.05f, 0.90f)
        val nR = (maxX.toFloat() / (gridW - 1)).coerceIn(nL + 0.08f, 0.95f)
        val nB = (maxY.toFloat() / (gridH - 1)).coerceIn(nT + 0.08f, 0.95f)

        // Map sensor-space rect to upright normalized rect according to rotationDegrees
        val (uL, uT, uR, uB) = when ((rotationDegrees % 360 + 360) % 360) {
            90 -> floatArrayOf(1f - nB, nL, 1f - nT, nR)
            180 -> floatArrayOf(1f - nR, 1f - nB, 1f - nL, 1f - nT)
            270 -> floatArrayOf(nT, 1f - nR, nB, 1f - nL)
            else -> floatArrayOf(nL, nT, nR, nB)
        }
        val boxW = uR - uL
        val boxH = uB - uT
        if (boxW < 0.14f || boxH < 0.14f || boxW * boxH > 0.88f) return null

        return DetectedCameraObject(
            left = min(uL, uR).coerceIn(0.04f, 0.96f),
            top = min(uT, uB).coerceIn(0.04f, 0.96f),
            right = max(uL, uR).coerceIn(0.04f, 0.96f),
            bottom = max(uT, uB).coerceIn(0.04f, 0.96f),
            label = "Object",
            confidence = 0.72f,
            isPersonFace = false
        )
    }

    fun close() {
        runCatching { imageLabeler.close() }
        runCatching { faceDetector.close() }
    }

    private companion object {
        const val TAG = "LiveSceneMlRunner"
    }
}
