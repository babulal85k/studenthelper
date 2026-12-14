package com.studenthelper.app.core.ui.components

import android.graphics.Bitmap
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Normalized 2D point in [0f, 1f] coordinates relative to the displayed/rotated image.
 */
data class CropPoint(
    val x: Float,
    val y: Float
) {
    fun clamped(): CropPoint = CropPoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
}

/**
 * Four freely draggable corners of a document selection in clockwise order:
 * topLeft -> topRight -> bottomRight -> bottomLeft.
 */
data class CropQuad(
    val topLeft: CropPoint = CropPoint(0.05f, 0.05f),
    val topRight: CropPoint = CropPoint(0.95f, 0.05f),
    val bottomRight: CropPoint = CropPoint(0.95f, 0.95f),
    val bottomLeft: CropPoint = CropPoint(0.05f, 0.95f)
) {
    fun asList(): List<CropPoint> = listOf(topLeft, topRight, bottomRight, bottomLeft)

    fun boundingCropBounds(): CropBounds {
        val xs = listOf(topLeft.x, topRight.x, bottomRight.x, bottomLeft.x)
        val ys = listOf(topLeft.y, topRight.y, bottomRight.y, bottomLeft.y)
        return ImageCropGeometry.clamp(
            CropBounds(
                left = xs.min(),
                top = ys.min(),
                right = xs.max(),
                bottom = ys.max()
            )
        )
    }

    fun isAxisAlignedRectangle(tolerance: Float = 0.012f): Boolean =
        abs(topLeft.x - bottomLeft.x) <= tolerance &&
            abs(topRight.x - bottomRight.x) <= tolerance &&
            abs(topLeft.y - topRight.y) <= tolerance &&
            abs(bottomLeft.y - bottomRight.y) <= tolerance

    fun isFullImage(tolerance: Float = 0.01f): Boolean =
        topLeft.x <= tolerance && topLeft.y <= tolerance &&
            topRight.x >= 1f - tolerance && topRight.y <= tolerance &&
            bottomRight.x >= 1f - tolerance && bottomRight.y >= 1f - tolerance &&
            bottomLeft.x <= tolerance && bottomLeft.y >= 1f - tolerance

    companion object {
        val FULL = CropQuad(
            topLeft = CropPoint(0f, 0f),
            topRight = CropPoint(1f, 0f),
            bottomRight = CropPoint(1f, 1f),
            bottomLeft = CropPoint(0f, 1f)
        )

        fun fromBounds(bounds: CropBounds): CropQuad = CropQuad(
            topLeft = CropPoint(bounds.left, bounds.top),
            topRight = CropPoint(bounds.right, bounds.top),
            bottomRight = CropPoint(bounds.right, bounds.bottom),
            bottomLeft = CropPoint(bounds.left, bounds.bottom)
        )
    }
}

enum class DetectedImageType(val label: String) {
    DOCUMENT("Document"),
    PERSON_PHOTO("Person Photo"),
    GENERAL("Photo")
}

enum class CropSelectionMode(val label: String) {
    DOCUMENT_QUAD("Document"),
    PERSON_PORTRAIT("Person"),
    FREE_RECT("Free Crop")
}

data class NormalizedFaceBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val areaFraction: Float get() = width * height
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

data class DocumentBoundaryResult(
    val quad: CropQuad?,
    val confidence: Float,
    val paperPixelFraction: Float,
    val hasStrongBoundary: Boolean
)

data class ImageDetectionAnalysis(
    val detectedType: DetectedImageType,
    val confidence: Float,
    val suggestedQuad: CropQuad,
    val suggestedPersonBounds: CropBounds,
    val primaryFace: NormalizedFaceBox?,
    val documentBoundaryFound: Boolean,
    val summaryReason: String
)

/**
 * Pure Kotlin computer-vision detector for rectangular/tilted documents (paper sheets,
 * certificates, marksheets, ID cards) on arbitrary backgrounds.
 */
object DocumentBoundaryDetector {

    fun detectFromArgbPixels(
        pixels: IntArray,
        width: Int,
        height: Int
    ): DocumentBoundaryResult {
        if (width < 24 || height < 24 || pixels.size < width * height) {
            return DocumentBoundaryResult(null, 0f, 0f, false)
        }

        val total = width * height
        val luma = FloatArray(total)
        val sat = FloatArray(total)
        val rArr = FloatArray(total)
        val gArr = FloatArray(total)
        val bArr = FloatArray(total)

        var paperLikeCount = 0
        for (i in 0 until total) {
            val c = pixels[i]
            val r = ((c shr 16) and 0xFF).toFloat()
            val g = ((c shr 8) and 0xFF).toFloat()
            val b = (c and 0xFF).toFloat()
            rArr[i] = r
            gArr[i] = g
            bArr[i] = b
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            val s = maxOf(r, g, b) - minOf(r, g, b)
            luma[i] = y
            sat[i] = s
            if (y > 145f && s < 58f) {
                paperLikeCount++
            }
        }
        val paperFraction = paperLikeCount.toFloat() / total.toFloat()

        // 1. Sample outer border pixels to model the table/desk/hand background
        val borderMarginX = max(2, (width * 0.04f).roundToInt())
        val borderMarginY = max(2, (height * 0.04f).roundToInt())
        val borderIndices = ArrayList<Int>(width * 4 + height * 4)
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (x < borderMarginX || x >= width - borderMarginX ||
                    y < borderMarginY || y >= height - borderMarginY
                ) {
                    borderIndices.add(y * width + x)
                }
            }
        }
        val bgR = medianOf(borderIndices.map { rArr[it] })
        val bgG = medianOf(borderIndices.map { gArr[it] })
        val bgB = medianOf(borderIndices.map { bArr[it] })
        val bgLuma = 0.299f * bgR + 0.587f * bgG + 0.114f * bgB

        val borderDists = borderIndices.map { idx ->
            colorDistance(rArr[idx], gArr[idx], bArr[idx], bgR, bgG, bgB)
        }
        val bgSpread = medianOf(borderDists).coerceIn(8f, 55f)
        val distThreshold = max(30f, bgSpread * 1.65f)

        // 2. Build foreground document mask
        val mask = BooleanArray(total)
        for (i in 0 until total) {
            val dist = colorDistance(rArr[i], gArr[i], bArr[i], bgR, bgG, bgB)
            val lumaBoost = luma[i] - bgLuma
            val isBrightPaper = luma[i] > 140f && sat[i] < 60f && lumaBoost > 20f
            val isContrastingCard = dist > distThreshold
            mask[i] = isBrightPaper || isContrastingCard
        }

        // Light 3x3 majority smoothing to bridge printed text lines inside a paper sheet
        val smoothed = BooleanArray(total)
        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                var count = 0
                for (dy in -1..1) {
                    val nr = (y + dy) * width
                    for (dx in -1..1) {
                        if (mask[nr + x + dx]) count++
                    }
                }
                smoothed[row + x] = count >= 4
            }
        }

        // 3. Find largest connected component in smoothed mask
        val visited = BooleanArray(total)
        val queue = IntArray(total)
        var bestPixels: IntArray? = null
        var bestCount = 0
        var bestBboxArea = 1

        for (y in 2 until height - 2) {
            for (x in 2 until width - 2) {
                val start = y * width + x
                if (!smoothed[start] || visited[start]) continue

                var head = 0
                var tail = 0
                queue[tail++] = start
                visited[start] = true

                var minX = x
                var maxX = x
                var minY = y
                var maxY = y

                while (head < tail) {
                    val cur = queue[head++]
                    val cx = cur % width
                    val cy = cur / width
                    if (cx < minX) minX = cx
                    if (cx > maxX) maxX = cx
                    if (cy < minY) minY = cy
                    if (cy > maxY) maxY = cy

                    // 4-connected neighbors
                    if (cx > 1) {
                        val n = cur - 1
                        if (smoothed[n] && !visited[n]) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (cx < width - 2) {
                        val n = cur + 1
                        if (smoothed[n] && !visited[n]) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (cy > 1) {
                        val n = cur - width
                        if (smoothed[n] && !visited[n]) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                    if (cy < height - 2) {
                        val n = cur + width
                        if (smoothed[n] && !visited[n]) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    }
                }

                val compAreaFrac = tail.toFloat() / total.toFloat()
                val bboxW = max(1, maxX - minX + 1)
                val bboxH = max(1, maxY - minY + 1)
                val bboxArea = bboxW * bboxH
                val fillRatio = tail.toFloat() / bboxArea.toFloat()

                // Valid document/card component: 8%..95% of frame and reasonably compact
                if (compAreaFrac in 0.08f..0.95f && fillRatio >= 0.42f && tail > bestCount) {
                    bestCount = tail
                    bestBboxArea = bboxArea
                    bestPixels = queue.copyOf(tail)
                }
            }
        }

        if (bestPixels != null && bestCount > 0) {
            val quad = extractCornersFromComponent(bestPixels, width, height)
            if (quad != null && isValidQuad(quad)) {
                val fillRatio = bestCount.toFloat() / bestBboxArea.toFloat()
                val areaFrac = bestCount.toFloat() / total.toFloat()
                val confidence = (0.55f + 0.25f * fillRatio.coerceIn(0f, 1f) +
                    if (paperFraction > 0.20f) 0.15f else 0.05f).coerceIn(0f, 0.98f)
                return DocumentBoundaryResult(
                    quad = quad,
                    confidence = confidence,
                    paperPixelFraction = paperFraction,
                    hasStrongBoundary = areaFrac in 0.08f..0.92f && fillRatio >= 0.50f
                )
            }
        }

        // 4. Sobel edge-projection fallback (e.g., white paper on light gray desk)
        val edgeQuad = detectQuadByEdgeProjection(luma, width, height)
        if (edgeQuad != null && isValidQuad(edgeQuad)) {
            return DocumentBoundaryResult(
                quad = edgeQuad,
                confidence = if (paperFraction > 0.25f) 0.74f else 0.58f,
                paperPixelFraction = paperFraction,
                hasStrongBoundary = true
            )
        }

        // 5. Full-frame document heuristic (paper/text fills entire shot)
        val textEdgeDensity = computeInteriorEdgeDensity(luma, width, height)
        if (paperFraction >= 0.45f && textEdgeDensity >= 0.03f) {
            return DocumentBoundaryResult(
                quad = CropQuad(
                    topLeft = CropPoint(0.03f, 0.03f),
                    topRight = CropPoint(0.97f, 0.03f),
                    bottomRight = CropPoint(0.97f, 0.97f),
                    bottomLeft = CropPoint(0.03f, 0.97f)
                ),
                confidence = 0.65f,
                paperPixelFraction = paperFraction,
                hasStrongBoundary = false
            )
        }

        return DocumentBoundaryResult(
            quad = null,
            confidence = 0f,
            paperPixelFraction = paperFraction,
            hasStrongBoundary = false
        )
    }

    /**
     * Extracts 4 tilted corners from a foreground mask component using diagonal extremes:
     * min(x+y) -> topLeft, max(x-y) -> topRight, max(x+y) -> bottomRight, min(x-y) -> bottomLeft.
     */
    private fun extractCornersFromComponent(
        componentPixels: IntArray,
        width: Int,
        height: Int
    ): CropQuad? {
        if (componentPixels.size < 20) return null

        var minSum = Int.MAX_VALUE
        var maxSum = Int.MIN_VALUE
        var maxDiff = Int.MIN_VALUE
        var minDiff = Int.MAX_VALUE

        var tlX = 0; var tlY = 0
        var trX = 0; var trY = 0
        var brX = 0; var brY = 0
        var blX = 0; var blY = 0

        for (idx in componentPixels) {
            val x = idx % width
            val y = idx / width
            val sum = x + y
            val diff = x - y
            if (sum < minSum) { minSum = sum; tlX = x; tlY = y }
            if (sum > maxSum) { maxSum = sum; brX = x; brY = y }
            if (diff > maxDiff) { maxDiff = diff; trX = x; trY = y }
            if (diff < minDiff) { minDiff = diff; blX = x; blY = y }
        }

        val wf = (width - 1).coerceAtLeast(1).toFloat()
        val hf = (height - 1).coerceAtLeast(1).toFloat()
        return CropQuad(
            topLeft = CropPoint(tlX / wf, tlY / hf).clamped(),
            topRight = CropPoint(trX / wf, trY / hf).clamped(),
            bottomRight = CropPoint(brX / wf, brY / hf).clamped(),
            bottomLeft = CropPoint(blX / wf, blY / hf).clamped()
        )
    }

    private fun detectQuadByEdgeProjection(
        luma: FloatArray,
        width: Int,
        height: Int
    ): CropQuad? {
        val rowEnergy = FloatArray(height)
        val colEnergy = FloatArray(width)
        var maxRow = 0f
        var maxCol = 0f

        for (y in 2 until height - 2) {
            for (x in 2 until width - 2) {
                val gx = abs(luma[y * width + (x + 1)] - luma[y * width + (x - 1)])
                val gy = abs(luma[(y + 1) * width + x] - luma[(y - 1) * width + x])
                if (gy > 26f) rowEnergy[y] += gy
                if (gx > 26f) colEnergy[x] += gx
            }
            if (rowEnergy[y] > maxRow) maxRow = rowEnergy[y]
        }
        for (x in 2 until width - 2) {
            if (colEnergy[x] > maxCol) maxCol = colEnergy[x]
        }

        if (maxRow < width * 3.5f || maxCol < height * 3.5f) return null

        val rowThresh = maxRow * 0.35f
        val colThresh = maxCol * 0.35f
        val padX = max(2, (width * 0.02f).roundToInt())
        val padY = max(2, (height * 0.02f).roundToInt())

        val topY = (padY until height / 2).firstOrNull { rowEnergy[it] >= rowThresh } ?: return null
        val bottomY = (height - padY - 1 downTo height / 2).firstOrNull { rowEnergy[it] >= rowThresh } ?: return null
        val leftX = (padX until width / 2).firstOrNull { colEnergy[it] >= colThresh } ?: return null
        val rightX = (width - padX - 1 downTo width / 2).firstOrNull { colEnergy[it] >= colThresh } ?: return null

        val l = leftX.toFloat() / (width - 1)
        val t = topY.toFloat() / (height - 1)
        val r = rightX.toFloat() / (width - 1)
        val b = bottomY.toFloat() / (height - 1)
        val area = (r - l) * (b - t)
        if (area < 0.12f || area > 0.94f) return null

        return CropQuad.fromBounds(CropBounds(l, t, r, b))
    }

    private fun computeInteriorEdgeDensity(
        luma: FloatArray,
        width: Int,
        height: Int
    ): Float {
        var strong = 0
        var count = 0
        val x0 = (width * 0.1f).roundToInt()
        val x1 = (width * 0.9f).roundToInt()
        val y0 = (height * 0.1f).roundToInt()
        val y1 = (height * 0.9f).roundToInt()
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val gx = abs(luma[y * width + (x + 1)] - luma[y * width + (x - 1)])
                val gy = abs(luma[(y + 1) * width + x] - luma[(y - 1) * width + x])
                if (gx + gy > 45f) strong++
                count++
            }
        }
        return if (count == 0) 0f else strong.toFloat() / count.toFloat()
    }

    internal fun isValidQuad(quad: CropQuad): Boolean {
        val pts = quad.asList()
        // Minimum side length 10%
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            if (hypot(b.x - a.x, b.y - a.y) < 0.10f) return false
        }
        // Shoelace signed area check (positive in screen coordinates for clockwise quad)
        var area2 = 0f
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            area2 += (a.x * b.y - b.x * a.y)
        }
        val area = abs(area2) * 0.5f
        if (area < 0.08f || area > 0.98f) return false

        // Convexity check: all cross products should have the same sign
        var sign = 0
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) < 1e-4f) return false
            val s = if (cross > 0f) 1 else -1
            if (sign == 0) sign = s else if (sign != s) return false
        }
        return true
    }

    private fun colorDistance(
        r1: Float, g1: Float, b1: Float,
        r2: Float, g2: Float, b2: Float
    ): Float {
        val dr = r1 - r2
        val dg = g1 - g2
        val db = b1 - b2
        return sqrt(dr * dr + dg * dg + db * db)
    }

    private fun medianOf(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }
}

/**
 * Pure Kotlin classifier combining detected faces and document boundaries to decide whether
 * an image is a Document (including ID/Admit cards with a tiny photo) or a Person Photo,
 * and computing passport head-and-shoulders framing around a detected person.
 */
object SmartImageClassifier {

    private const val PASSPORT_ASPECT = 35f / 45f

    fun buildPersonPortraitBounds(
        face: NormalizedFaceBox,
        imageAspect: Float
    ): CropBounds {
        val safeAspect = if (imageAspect > 0.05f) imageAspect else 1f
        // Generous head-and-shoulders passport framing
        val desiredTop = (face.top - face.height * 0.58f).coerceAtLeast(0f)
        val desiredBottom = (face.bottom + face.height * 1.05f).coerceAtMost(1f)
        val rawH = (desiredBottom - desiredTop).coerceAtLeast(0.25f)

        // Convert target passport pixel aspect ratio (W/H = 35/45) into normalized coordinates
        val normAspect = PASSPORT_ASPECT / safeAspect
        var targetH = rawH
        var targetW = max(face.width * 2.1f, targetH * normAspect)

        // Adjust to passport aspect while fitting inside [0, 1] x [0, 1]
        targetH = targetW / normAspect
        if (targetW > 0.96f) {
            targetW = 0.96f
            targetH = targetW / normAspect
        }
        if (targetH > 0.96f) {
            targetH = 0.96f
            targetW = targetH * normAspect
        }

        val left = (face.centerX - targetW / 2f).coerceIn(0f, (1f - targetW).coerceAtLeast(0f))
        val top = (desiredTop).coerceIn(0f, (1f - targetH).coerceAtLeast(0f))
        return ImageCropGeometry.clamp(
            CropBounds(
                left = left,
                top = top,
                right = (left + targetW).coerceAtMost(1f),
                bottom = (top + targetH).coerceAtMost(1f)
            )
        )
    }

    fun classify(
        faces: List<NormalizedFaceBox>,
        docResult: DocumentBoundaryResult,
        imageAspect: Float
    ): ImageDetectionAnalysis {
        val largestFace = faces.maxByOrNull { it.areaFraction }
        val defaultDocQuad = docResult.quad ?: CropQuad(
            topLeft = CropPoint(0.05f, 0.05f),
            topRight = CropPoint(0.95f, 0.05f),
            bottomRight = CropPoint(0.95f, 0.95f),
            bottomLeft = CropPoint(0.05f, 0.95f)
        )
        val personBounds = largestFace?.let { buildPersonPortraitBounds(it, imageAspect) }
            ?: ImageCropGeometry.applyAspectRatio(CropBounds.FULL, PASSPORT_ASPECT, imageAspect)

        if (largestFace != null) {
            val faceArea = largestFace.areaFraction
            // Prominent portrait/selfie/passport photo (not a tiny stamp on an ID/Admit card)
            val isPortraitPhoto = faceArea >= 0.045f ||
                (faceArea >= 0.018f && !docResult.hasStrongBoundary && docResult.paperPixelFraction < 0.50f)

            if (isPortraitPhoto) {
                return ImageDetectionAnalysis(
                    detectedType = DetectedImageType.PERSON_PHOTO,
                    confidence = (0.78f + min(0.20f, faceArea * 1.5f)).coerceAtMost(0.98f),
                    suggestedQuad = CropQuad.fromBounds(personBounds),
                    suggestedPersonBounds = personBounds,
                    primaryFace = largestFace,
                    documentBoundaryFound = docResult.quad != null,
                    summaryReason = "Person detected — passport head & shoulders framed"
                )
            }
        }

        if (docResult.quad != null) {
            return ImageDetectionAnalysis(
                detectedType = DetectedImageType.DOCUMENT,
                confidence = docResult.confidence.coerceAtLeast(0.60f),
                suggestedQuad = docResult.quad,
                suggestedPersonBounds = personBounds,
                primaryFace = largestFace,
                documentBoundaryFound = true,
                summaryReason = if (largestFace != null) {
                    "Document/ID card detected — 4 corners auto-selected"
                } else {
                    "Document detected — drag any corner freely before confirming"
                }
            )
        }

        return ImageDetectionAnalysis(
            detectedType = DetectedImageType.GENERAL,
            confidence = 0.50f,
            suggestedQuad = defaultDocQuad,
            suggestedPersonBounds = personBounds,
            primaryFace = largestFace,
            documentBoundaryFound = false,
            summaryReason = "No clear face or sheet edge — adjust crop freely"
        )
    }
}

/**
 * On-device offline orchestrator running ML Kit Face Detection + Document Boundary Detection.
 */
object SmartImageDetector {
    private const val ANALYSIS_MAX_DIM = 240

    private val faceDetector by lazy {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setMinFaceSize(0.08f)
            .build()
        FaceDetection.getClient(options)
    }

    suspend fun analyzeBitmap(bitmap: Bitmap): ImageDetectionAnalysis = withContext(Dispatchers.Default) {
        val imgW = bitmap.width.coerceAtLeast(1)
        val imgH = bitmap.height.coerceAtLeast(1)
        val imageAspect = imgW.toFloat() / imgH.toFloat()

        // 1. Run ML Kit offline Face Detection safely
        val faces: List<NormalizedFaceBox> = runCatching {
            val input = InputImage.fromBitmap(bitmap, 0)
            val detected = faceDetector.process(input).awaitResult()
            detected.mapNotNull { face ->
                val box = face.boundingBox
                val l = (box.left.toFloat() / imgW).coerceIn(0f, 1f)
                val t = (box.top.toFloat() / imgH).coerceIn(0f, 1f)
                val r = (box.right.toFloat() / imgW).coerceIn(0f, 1f)
                val b = (box.bottom.toFloat() / imgH).coerceIn(0f, 1f)
                if (r > l && b > t) NormalizedFaceBox(l, t, r, b) else null
            }
        }.getOrDefault(emptyList())

        // 2. Downsample to <= 240px and run fast document boundary detection
        val scale = min(1f, ANALYSIS_MAX_DIM.toFloat() / max(imgW, imgH).toFloat())
        val smallW = max(24, (imgW * scale).roundToInt())
        val smallH = max(24, (imgH * scale).roundToInt())
        val smallBitmap = if (scale < 0.99f) {
            Bitmap.createScaledBitmap(bitmap, smallW, smallH, true)
        } else {
            bitmap
        }

        val docResult = try {
            val pixels = IntArray(smallBitmap.width * smallBitmap.height)
            smallBitmap.getPixels(pixels, 0, smallBitmap.width, 0, 0, smallBitmap.width, smallBitmap.height)
            DocumentBoundaryDetector.detectFromArgbPixels(pixels, smallBitmap.width, smallBitmap.height)
        } finally {
            if (smallBitmap !== bitmap && !smallBitmap.isRecycled) {
                smallBitmap.recycle()
            }
        }

        SmartImageClassifier.classify(
            faces = faces,
            docResult = docResult,
            imageAspect = imageAspect
        )
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { error ->
            if (cont.isActive) cont.resumeWithException(error)
        }
    }
}
