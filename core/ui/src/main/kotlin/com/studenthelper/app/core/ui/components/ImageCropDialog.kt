package com.studenthelper.app.core.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.studenthelper.app.core.ui.R
import com.studenthelper.app.core.ui.i18n.labelRes
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Normalized crop rectangle in [0f, 1f] coordinates relative to the (rotated) source image.
 */
data class CropBounds(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    companion object {
        val FULL = CropBounds(0f, 0f, 1f, 1f)
    }
}

enum class CropAspectOption(val label: String, val ratio: Float?) {
    FREE("Free", null),
    PASSPORT("3.5 : 4.5", 35f / 45f),
    SQUARE("1 : 1", 1f),
    SIGNATURE("3 : 1", 3f),
    A4("A4", 210f / 297f),
    CARD_4X3("4 : 3", 4f / 3f)
}

enum class CropDragHandle {
    NONE,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_RIGHT,
    BOTTOM_LEFT,
    LEFT,
    TOP,
    RIGHT,
    BOTTOM,
    MOVE
}

data class ImageCropResult(
    val sourceUri: Uri,
    val cropBounds: CropBounds,
    val rotationDegrees: Int,
    val aspectOption: CropAspectOption,
    val detectedType: DetectedImageType = DetectedImageType.GENERAL,
    val selectionMode: CropSelectionMode = CropSelectionMode.FREE_RECT,
    val quad: CropQuad? = null
) {
    val requiresPerspectiveWarp: Boolean
        get() = selectionMode == CropSelectionMode.DOCUMENT_QUAD &&
            quad != null &&
            !quad.isAxisAlignedRectangle()
}

/**
 * Pure geometry helpers for interactive rectangle & 4-corner quad handle hit-testing,
 * aspect ratio fitting, and clamped drag resizing. Kept framework-free for unit tests.
 */
object ImageCropGeometry {
    const val MIN_FRACTION = 0.08f

    fun fitImageRect(
        containerWidth: Float,
        containerHeight: Float,
        imageWidth: Int,
        imageHeight: Int
    ): Rect {
        if (containerWidth <= 0f || containerHeight <= 0f || imageWidth <= 0 || imageHeight <= 0) {
            return Rect.Zero
        }
        val imageAspect = imageWidth.toFloat() / imageHeight.toFloat()
        val containerAspect = containerWidth / containerHeight
        val displayedWidth: Float
        val displayedHeight: Float
        if (imageAspect > containerAspect) {
            displayedWidth = containerWidth
            displayedHeight = containerWidth / imageAspect
        } else {
            displayedHeight = containerHeight
            displayedWidth = containerHeight * imageAspect
        }
        val left = (containerWidth - displayedWidth) / 2f
        val top = (containerHeight - displayedHeight) / 2f
        return Rect(left, top, left + displayedWidth, top + displayedHeight)
    }

    fun applyAspectRatio(
        current: CropBounds,
        targetAspect: Float?,
        imageAspect: Float
    ): CropBounds {
        if (targetAspect == null || targetAspect <= 0f || imageAspect <= 0f) {
            return clamp(current)
        }
        val normAspect = targetAspect / imageAspect
        val cx = (current.left + current.right) / 2f
        val cy = (current.top + current.bottom) / 2f
        val curW = current.width.coerceAtLeast(MIN_FRACTION)
        val curH = current.height.coerceAtLeast(MIN_FRACTION)

        var newW: Float
        var newH: Float
        if (curW / curH > normAspect) {
            newH = curH
            newW = newH * normAspect
        } else {
            newW = curW
            newH = newW / normAspect
        }

        if (newW > 1f) {
            newW = 1f
            newH = newW / normAspect
        }
        if (newH > 1f) {
            newH = 1f
            newW = newH * normAspect
        }

        val halfW = newW / 2f
        val halfH = newH / 2f
        val clampedCx = cx.coerceIn(halfW, 1f - halfW)
        val clampedCy = cy.coerceIn(halfH, 1f - halfH)
        return clamp(
            CropBounds(
                left = clampedCx - halfW,
                top = clampedCy - halfH,
                right = clampedCx + halfW,
                bottom = clampedCy + halfH
            )
        )
    }

    fun detectHandle(
        touch: Offset,
        cropRectPx: Rect,
        touchRadiusPx: Float
    ): CropDragHandle {
        val corners = listOf(
            CropDragHandle.TOP_LEFT to cropRectPx.topLeft,
            CropDragHandle.TOP_RIGHT to cropRectPx.topRight,
            CropDragHandle.BOTTOM_RIGHT to cropRectPx.bottomRight,
            CropDragHandle.BOTTOM_LEFT to cropRectPx.bottomLeft
        )
        val nearestCorner = corners
            .asSequence()
            .map { (h, pt) -> h to hypot(touch.x - pt.x, touch.y - pt.y) }
            .filter { (_, dist) -> dist <= touchRadiusPx }
            .minByOrNull { (_, dist) -> dist }
        if (nearestCorner != null) return nearestCorner.first

        val nearLeft = abs(touch.x - cropRectPx.left) <= touchRadiusPx &&
            touch.y in (cropRectPx.top - touchRadiusPx)..(cropRectPx.bottom + touchRadiusPx)
        val nearRight = abs(touch.x - cropRectPx.right) <= touchRadiusPx &&
            touch.y in (cropRectPx.top - touchRadiusPx)..(cropRectPx.bottom + touchRadiusPx)
        val nearTop = abs(touch.y - cropRectPx.top) <= touchRadiusPx &&
            touch.x in (cropRectPx.left - touchRadiusPx)..(cropRectPx.right + touchRadiusPx)
        val nearBottom = abs(touch.y - cropRectPx.bottom) <= touchRadiusPx &&
            touch.x in (cropRectPx.left - touchRadiusPx)..(cropRectPx.right + touchRadiusPx)

        return when {
            nearLeft -> CropDragHandle.LEFT
            nearRight -> CropDragHandle.RIGHT
            nearTop -> CropDragHandle.TOP
            nearBottom -> CropDragHandle.BOTTOM
            cropRectPx.contains(touch) -> CropDragHandle.MOVE
            else -> CropDragHandle.NONE
        }
    }

    fun detectQuadHandle(
        touch: Offset,
        quad: CropQuad,
        imageRect: Rect,
        touchRadiusPx: Float
    ): CropDragHandle {
        fun toPx(pt: CropPoint) = Offset(
            imageRect.left + pt.x * imageRect.width,
            imageRect.top + pt.y * imageRect.height
        )
        val tl = toPx(quad.topLeft)
        val tr = toPx(quad.topRight)
        val br = toPx(quad.bottomRight)
        val bl = toPx(quad.bottomLeft)

        val corners = listOf(
            CropDragHandle.TOP_LEFT to tl,
            CropDragHandle.TOP_RIGHT to tr,
            CropDragHandle.BOTTOM_RIGHT to br,
            CropDragHandle.BOTTOM_LEFT to bl
        )
        val nearestCorner = corners
            .asSequence()
            .map { (h, pt) -> h to hypot(touch.x - pt.x, touch.y - pt.y) }
            .filter { (_, dist) -> dist <= touchRadiusPx }
            .minByOrNull { (_, dist) -> dist }
        if (nearestCorner != null) return nearestCorner.first

        val midpoints = listOf(
            CropDragHandle.TOP to Offset((tl.x + tr.x) / 2f, (tl.y + tr.y) / 2f),
            CropDragHandle.RIGHT to Offset((tr.x + br.x) / 2f, (tr.y + br.y) / 2f),
            CropDragHandle.BOTTOM to Offset((br.x + bl.x) / 2f, (br.y + bl.y) / 2f),
            CropDragHandle.LEFT to Offset((bl.x + tl.x) / 2f, (bl.y + tl.y) / 2f)
        )
        val nearestEdge = midpoints
            .asSequence()
            .map { (h, pt) -> h to hypot(touch.x - pt.x, touch.y - pt.y) }
            .filter { (_, dist) -> dist <= touchRadiusPx }
            .minByOrNull { (_, dist) -> dist }
        if (nearestEdge != null) return nearestEdge.first

        if (isPointInsidePolygon(touch, listOf(tl, tr, br, bl))) {
            return CropDragHandle.MOVE
        }
        return CropDragHandle.NONE
    }

    fun updateQuadForDrag(
        quad: CropQuad,
        handle: CropDragHandle,
        dxNorm: Float,
        dyNorm: Float
    ): CropQuad {
        return when (handle) {
            CropDragHandle.NONE -> quad
            CropDragHandle.TOP_LEFT -> quad.copy(
                topLeft = CropPoint(quad.topLeft.x + dxNorm, quad.topLeft.y + dyNorm).clamped()
            )
            CropDragHandle.TOP_RIGHT -> quad.copy(
                topRight = CropPoint(quad.topRight.x + dxNorm, quad.topRight.y + dyNorm).clamped()
            )
            CropDragHandle.BOTTOM_RIGHT -> quad.copy(
                bottomRight = CropPoint(quad.bottomRight.x + dxNorm, quad.bottomRight.y + dyNorm).clamped()
            )
            CropDragHandle.BOTTOM_LEFT -> quad.copy(
                bottomLeft = CropPoint(quad.bottomLeft.x + dxNorm, quad.bottomLeft.y + dyNorm).clamped()
            )
            CropDragHandle.TOP -> quad.copy(
                topLeft = CropPoint(quad.topLeft.x, quad.topLeft.y + dyNorm).clamped(),
                topRight = CropPoint(quad.topRight.x, quad.topRight.y + dyNorm).clamped()
            )
            CropDragHandle.BOTTOM -> quad.copy(
                bottomLeft = CropPoint(quad.bottomLeft.x, quad.bottomLeft.y + dyNorm).clamped(),
                bottomRight = CropPoint(quad.bottomRight.x, quad.bottomRight.y + dyNorm).clamped()
            )
            CropDragHandle.LEFT -> quad.copy(
                topLeft = CropPoint(quad.topLeft.x + dxNorm, quad.topLeft.y).clamped(),
                bottomLeft = CropPoint(quad.bottomLeft.x + dxNorm, quad.bottomLeft.y).clamped()
            )
            CropDragHandle.RIGHT -> quad.copy(
                topRight = CropPoint(quad.topRight.x + dxNorm, quad.topRight.y).clamped(),
                bottomRight = CropPoint(quad.bottomRight.x + dxNorm, quad.bottomRight.y).clamped()
            )
            CropDragHandle.MOVE -> {
                val pts = quad.asList()
                val minX = pts.minOf { it.x }
                val maxX = pts.maxOf { it.x }
                val minY = pts.minOf { it.y }
                val maxY = pts.maxOf { it.y }
                val clampedDx = dxNorm.coerceIn(-minX, 1f - maxX)
                val clampedDy = dyNorm.coerceIn(-minY, 1f - maxY)
                CropQuad(
                    topLeft = CropPoint(quad.topLeft.x + clampedDx, quad.topLeft.y + clampedDy).clamped(),
                    topRight = CropPoint(quad.topRight.x + clampedDx, quad.topRight.y + clampedDy).clamped(),
                    bottomRight = CropPoint(quad.bottomRight.x + clampedDx, quad.bottomRight.y + clampedDy).clamped(),
                    bottomLeft = CropPoint(quad.bottomLeft.x + clampedDx, quad.bottomLeft.y + clampedDy).clamped()
                )
            }
        }
    }

    private fun isPointInsidePolygon(point: Offset, vertices: List<Offset>): Boolean {
        var inside = false
        var j = vertices.lastIndex
        for (i in vertices.indices) {
            val xi = vertices[i].x
            val yi = vertices[i].y
            val xj = vertices[j].x
            val yj = vertices[j].y
            val intersects = ((yi > point.y) != (yj > point.y)) &&
                (point.x < (xj - xi) * (point.y - yi) / ((yj - yi).takeIf { abs(it) > 1e-6f } ?: 1e-6f) + xi)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    fun updateBoundsForDrag(
        bounds: CropBounds,
        handle: CropDragHandle,
        dxNorm: Float,
        dyNorm: Float,
        lockedAspect: Float?,
        imageAspect: Float
    ): CropBounds {
        if (handle == CropDragHandle.NONE) return bounds

        if (handle == CropDragHandle.MOVE) {
            val w = bounds.width
            val h = bounds.height
            val newLeft = (bounds.left + dxNorm).coerceIn(0f, 1f - w)
            val newTop = (bounds.top + dyNorm).coerceIn(0f, 1f - h)
            return CropBounds(newLeft, newTop, newLeft + w, newTop + h)
        }

        if (lockedAspect == null || lockedAspect <= 0f || imageAspect <= 0f) {
            var l = bounds.left
            var t = bounds.top
            var r = bounds.right
            var b = bounds.bottom
            when (handle) {
                CropDragHandle.TOP_LEFT -> {
                    l = (l + dxNorm).coerceIn(0f, r - MIN_FRACTION)
                    t = (t + dyNorm).coerceIn(0f, b - MIN_FRACTION)
                }
                CropDragHandle.TOP_RIGHT -> {
                    r = (r + dxNorm).coerceIn(l + MIN_FRACTION, 1f)
                    t = (t + dyNorm).coerceIn(0f, b - MIN_FRACTION)
                }
                CropDragHandle.BOTTOM_RIGHT -> {
                    r = (r + dxNorm).coerceIn(l + MIN_FRACTION, 1f)
                    b = (b + dyNorm).coerceIn(t + MIN_FRACTION, 1f)
                }
                CropDragHandle.BOTTOM_LEFT -> {
                    l = (l + dxNorm).coerceIn(0f, r - MIN_FRACTION)
                    b = (b + dyNorm).coerceIn(t + MIN_FRACTION, 1f)
                }
                CropDragHandle.LEFT -> l = (l + dxNorm).coerceIn(0f, r - MIN_FRACTION)
                CropDragHandle.RIGHT -> r = (r + dxNorm).coerceIn(l + MIN_FRACTION, 1f)
                CropDragHandle.TOP -> t = (t + dyNorm).coerceIn(0f, b - MIN_FRACTION)
                CropDragHandle.BOTTOM -> b = (b + dyNorm).coerceIn(t + MIN_FRACTION, 1f)
                CropDragHandle.NONE, CropDragHandle.MOVE -> Unit
            }
            return clamp(CropBounds(l, t, r, b))
        }

        val normAspect = lockedAspect / imageAspect
        return resizeLockedAspect(bounds, handle, dxNorm, dyNorm, normAspect)
    }

    private fun resizeLockedAspect(
        bounds: CropBounds,
        handle: CropDragHandle,
        dxNorm: Float,
        dyNorm: Float,
        normAspect: Float
    ): CropBounds {
        val minW = max(MIN_FRACTION, MIN_FRACTION * normAspect)
        val minH = max(MIN_FRACTION, MIN_FRACTION / normAspect)

        fun fitWidthFromAnchor(desiredW: Float, maxW: Float, maxH: Float): Pair<Float, Float> {
            val cappedW = min(maxW, maxH * normAspect)
            val w = desiredW.coerceIn(min(minW, cappedW), cappedW)
            val h = (w / normAspect).coerceAtMost(maxH)
            return w to h
        }

        return when (handle) {
            CropDragHandle.TOP_LEFT -> {
                val anchorX = bounds.right
                val anchorY = bounds.bottom
                val desiredW = max(anchorX - (bounds.left + dxNorm), (anchorY - (bounds.top + dyNorm)) * normAspect)
                val (w, h) = fitWidthFromAnchor(desiredW, anchorX, anchorY)
                clamp(CropBounds(anchorX - w, anchorY - h, anchorX, anchorY))
            }
            CropDragHandle.TOP_RIGHT -> {
                val anchorX = bounds.left
                val anchorY = bounds.bottom
                val desiredW = max((bounds.right + dxNorm) - anchorX, (anchorY - (bounds.top + dyNorm)) * normAspect)
                val (w, h) = fitWidthFromAnchor(desiredW, 1f - anchorX, anchorY)
                clamp(CropBounds(anchorX, anchorY - h, anchorX + w, anchorY))
            }
            CropDragHandle.BOTTOM_RIGHT -> {
                val anchorX = bounds.left
                val anchorY = bounds.top
                val desiredW = max((bounds.right + dxNorm) - anchorX, ((bounds.bottom + dyNorm) - anchorY) * normAspect)
                val (w, h) = fitWidthFromAnchor(desiredW, 1f - anchorX, 1f - anchorY)
                clamp(CropBounds(anchorX, anchorY, anchorX + w, anchorY + h))
            }
            CropDragHandle.BOTTOM_LEFT -> {
                val anchorX = bounds.right
                val anchorY = bounds.top
                val desiredW = max(anchorX - (bounds.left + dxNorm), ((bounds.bottom + dyNorm) - anchorY) * normAspect)
                val (w, h) = fitWidthFromAnchor(desiredW, anchorX, 1f - anchorY)
                clamp(CropBounds(anchorX - w, anchorY, anchorX, anchorY + h))
            }
            CropDragHandle.LEFT, CropDragHandle.RIGHT -> {
                val newW = if (handle == CropDragHandle.LEFT) {
                    (bounds.right - (bounds.left + dxNorm)).coerceIn(minW, bounds.right)
                } else {
                    ((bounds.right + dxNorm) - bounds.left).coerceIn(minW, 1f - bounds.left)
                }
                val cy = (bounds.top + bounds.bottom) / 2f
                val maxH = min(1f, min(cy, 1f - cy) * 2f).coerceAtLeast(minH)
                val (w, h) = fitWidthFromAnchor(
                    newW,
                    if (handle == CropDragHandle.LEFT) bounds.right else 1f - bounds.left,
                    maxH
                )
                val l = if (handle == CropDragHandle.LEFT) bounds.right - w else bounds.left
                val r = l + w
                val t = (cy - h / 2f).coerceIn(0f, 1f - h)
                clamp(CropBounds(l, t, r, t + h))
            }
            CropDragHandle.TOP, CropDragHandle.BOTTOM -> {
                val newH = if (handle == CropDragHandle.TOP) {
                    (bounds.bottom - (bounds.top + dyNorm)).coerceIn(minH, bounds.bottom)
                } else {
                    ((bounds.bottom + dyNorm) - bounds.top).coerceIn(minH, 1f - bounds.top)
                }
                val cx = (bounds.left + bounds.right) / 2f
                val maxW = min(1f, min(cx, 1f - cx) * 2f).coerceAtLeast(minW)
                val (w, h) = fitWidthFromAnchor(
                    newH * normAspect,
                    maxW,
                    if (handle == CropDragHandle.TOP) bounds.bottom else 1f - bounds.top
                )
                val l = (cx - w / 2f).coerceIn(0f, 1f - w)
                val t = if (handle == CropDragHandle.TOP) bounds.bottom - h else bounds.top
                clamp(CropBounds(l, t, l + w, t + h))
            }
            CropDragHandle.NONE, CropDragHandle.MOVE -> bounds
        }
    }

    fun clamp(bounds: CropBounds): CropBounds {
        val l = bounds.left.coerceIn(0f, 1f - MIN_FRACTION)
        val t = bounds.top.coerceIn(0f, 1f - MIN_FRACTION)
        val r = bounds.right.coerceIn(l + MIN_FRACTION, 1f)
        val b = bounds.bottom.coerceIn(t + MIN_FRACTION, 1f)
        return CropBounds(l, t, r, b)
    }
}

/**
 * Offline EXIF-safe image decode, rectangular crop, and 4-corner perspective unwarp helpers.
 * Never modifies original source files.
 */
object ImageCropUtils {
    private const val PREVIEW_MAX_DIM = 1440
    private const val EXPORT_MAX_DIM = 3072

    fun createTempCameraCaptureUri(context: Context): Uri {
        val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    data class DecodedPreview(
        val bitmap: Bitmap,
        val originalWidth: Int,
        val originalHeight: Int
    )

    suspend fun decodePreviewWithExif(
        context: Context,
        uri: Uri,
        rotationDegrees: Int = 0
    ): DecodedPreview? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsStream = resolver.openInputStream(uri) ?: return@runCatching null
            boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            val exifOrientation = resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL

            val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, PREVIEW_MAX_DIM)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return@runCatching null

            var oriented = applyExifOrientation(raw, exifOrientation)
            val swapsExif = exifOrientation == ExifInterface.ORIENTATION_ROTATE_90 ||
                exifOrientation == ExifInterface.ORIENTATION_ROTATE_270 ||
                exifOrientation == ExifInterface.ORIENTATION_TRANSPOSE ||
                exifOrientation == ExifInterface.ORIENTATION_TRANSVERSE
            var origW = if (swapsExif) bounds.outHeight else bounds.outWidth
            var origH = if (swapsExif) bounds.outWidth else bounds.outHeight

            val normRot = ((rotationDegrees % 360) + 360) % 360
            if (normRot != 0) {
                oriented = rotateBitmap(oriented, normRot)
                if (normRot == 90 || normRot == 270) {
                    val tmp = origW
                    origW = origH
                    origH = tmp
                }
            }
            DecodedPreview(oriented, origW, origH)
        }.getOrNull()
    }

    suspend fun cropImageUriToFile(
        context: Context,
        sourceUri: Uri,
        cropBounds: CropBounds,
        rotationDegrees: Int,
        quad: CropQuad? = null,
        prefix: String = "crop"
    ): File = withContext(Dispatchers.IO) {
        val cropped = decodeRotateAndCropOrWarp(context, sourceUri, cropBounds, rotationDegrees, quad)
        try {
            val dir = File(context.cacheDir, "cropped_imports").apply { mkdirs() }
            val outFile = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { out ->
                cropped.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            outFile
        } finally {
            if (!cropped.isRecycled) cropped.recycle()
        }
    }

    suspend fun cropImageUriToJpegBytes(
        context: Context,
        sourceUri: Uri,
        cropBounds: CropBounds,
        rotationDegrees: Int,
        quad: CropQuad? = null
    ): ByteArray = withContext(Dispatchers.IO) {
        val cropped = decodeRotateAndCropOrWarp(context, sourceUri, cropBounds, rotationDegrees, quad)
        try {
            val baos = ByteArrayOutputStream()
            cropped.compress(Bitmap.CompressFormat.JPEG, 92, baos)
            baos.toByteArray()
        } finally {
            if (!cropped.isRecycled) cropped.recycle()
        }
    }

    private fun decodeRotateAndCropOrWarp(
        context: Context,
        sourceUri: Uri,
        cropBounds: CropBounds,
        rotationDegrees: Int,
        quad: CropQuad?
    ): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(sourceUri)
            ?: throw IllegalArgumentException("Unable to read image URI: $sourceUri")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Unsupported or unreadable image" }

        val exifOrientation = resolver.openInputStream(sourceUri)?.use {
            ExifInterface(it).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL

        val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, EXPORT_MAX_DIM)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = resolver.openInputStream(sourceUri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw IllegalStateException("Failed to decode image for cropping")

        var working = applyExifOrientation(raw, exifOrientation)
        val normRot = ((rotationDegrees % 360) + 360) % 360
        if (normRot != 0) {
            working = rotateBitmap(working, normRot)
        }

        if (quad != null && !quad.isFullImage() && !quad.isAxisAlignedRectangle()) {
            return perspectiveWarpBitmap(working, quad)
        }

        val effectiveBounds = quad?.boundingCropBounds() ?: cropBounds
        val clamped = ImageCropGeometry.clamp(effectiveBounds)
        val x = (clamped.left * working.width).roundToInt().coerceIn(0, working.width - 1)
        val y = (clamped.top * working.height).roundToInt().coerceIn(0, working.height - 1)
        val w = (clamped.width * working.width).roundToInt().coerceIn(1, working.width - x)
        val h = (clamped.height * working.height).roundToInt().coerceIn(1, working.height - y)

        if (x == 0 && y == 0 && w == working.width && h == working.height) {
            return working
        }
        val cropped = Bitmap.createBitmap(working, x, y, w, h)
        if (cropped !== working) working.recycle()
        return cropped
    }

    private fun perspectiveWarpBitmap(source: Bitmap, quad: CropQuad): Bitmap {
        val sw = source.width.toFloat()
        val sh = source.height.toFloat()

        val tlX = quad.topLeft.x * sw; val tlY = quad.topLeft.y * sh
        val trX = quad.topRight.x * sw; val trY = quad.topRight.y * sh
        val brX = quad.bottomRight.x * sw; val brY = quad.bottomRight.y * sh
        val blX = quad.bottomLeft.x * sw; val blY = quad.bottomLeft.y * sh

        val topWidth = hypot(trX - tlX, trY - tlY)
        val bottomWidth = hypot(brX - blX, brY - blY)
        val leftHeight = hypot(blX - tlX, blY - tlY)
        val rightHeight = hypot(brX - trX, brY - trY)

        val outW = max(topWidth, bottomWidth).roundToInt().coerceIn(64, EXPORT_MAX_DIM)
        val outH = max(leftHeight, rightHeight).roundToInt().coerceIn(64, EXPORT_MAX_DIM)

        val srcPts = floatArrayOf(tlX, tlY, trX, trY, brX, brY, blX, blY)
        val dstPts = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat()
        )
        val matrix = Matrix()
        val ok = matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)
        if (!ok) {
            val b = quad.boundingCropBounds()
            val x = (b.left * source.width).roundToInt().coerceIn(0, source.width - 1)
            val y = (b.top * source.height).roundToInt().coerceIn(0, source.height - 1)
            val w = (b.width * source.width).roundToInt().coerceIn(1, source.width - x)
            val h = (b.height * source.height).roundToInt().coerceIn(1, source.height - y)
            val fallback = Bitmap.createBitmap(source, x, y, w, h)
            if (fallback !== source) source.recycle()
            return fallback
        }

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        if (output !== source) source.recycle()
        return output
    }

    private fun computeInSampleSize(rawW: Int, rawH: Int, maxDim: Int): Int {
        var sample = 1
        while (max(rawW, rawH) / sample > maxDim) {
            sample *= 2
        }
        return sample
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) bitmap.recycle()
        return transformed
    }

    private fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (rotated !== source) source.recycle()
        return rotated
    }
}

/**
 * Full-screen interactive crop dialog with automatic on-device Document vs. Person Photo detection:
 * - Auto-detects documents (certificates, marksheets, ID/Admit cards) and snaps 4 freely draggable corners
 * - Auto-detects person portraits and frames head & shoulders (3.5:4.5 passport framing)
 * - Lets the user freely drag any corner, edge, or selection, switch modes (Document / Person / Free Crop),
 *   rotate 90°, pick aspect ratios, skip ("Use Original"), or confirm ("Apply Crop").
 */
@Composable
fun ImageCropDialog(
    imageUri: Uri,
    initialCropBounds: CropBounds = CropBounds.FULL,
    initialRotationDegrees: Int = 0,
    initialAspectOption: CropAspectOption = CropAspectOption.FREE,
    autoDetectOnOpen: Boolean = true,
    title: String? = null,
    onApplyCrop: (ImageCropResult) -> Unit,
    onUseOriginal: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val touchRadiusPx = with(density) { 38.dp.toPx() }
    val handleStrokePx = with(density) { 4.dp.toPx() }
    val handleLengthPx = with(density) { 22.dp.toPx() }
    val cornerRadiusPx = with(density) { 12.dp.toPx() }
    val edgeHandleRadiusPx = with(density) { 7.dp.toPx() }
    val borderStrokePx = with(density) { 2.dp.toPx() }
    val gridStrokePx = with(density) { 1.dp.toPx() }

    var rotationDegrees by remember(imageUri) { mutableIntStateOf(((initialRotationDegrees % 360) + 360) % 360) }
    var selectedAspect by remember(imageUri) { mutableStateOf(initialAspectOption) }
    var cropBounds by remember(imageUri) { mutableStateOf(ImageCropGeometry.clamp(initialCropBounds)) }
    var cropQuad by remember(imageUri) { mutableStateOf(CropQuad.fromBounds(ImageCropGeometry.clamp(initialCropBounds))) }
    var selectionMode by remember(imageUri) { mutableStateOf(CropSelectionMode.FREE_RECT) }
    var detectionAnalysis by remember(imageUri) { mutableStateOf<ImageDetectionAnalysis?>(null) }
    var isDetecting by remember(imageUri) { mutableStateOf(false) }
    var autoAppliedForRotation by remember(imageUri) { mutableIntStateOf(-1) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var activeHandle by remember { mutableStateOf(CropDragHandle.NONE) }

    val previewState by produceState<ImageCropUtils.DecodedPreview?>(
        initialValue = null,
        imageUri,
        rotationDegrees
    ) {
        value = ImageCropUtils.decodePreviewWithExif(context, imageUri, rotationDegrees)
    }

    val imageAspect = remember(previewState) {
        val p = previewState
        if (p != null && p.bitmap.height > 0) {
            p.bitmap.width.toFloat() / p.bitmap.height.toFloat()
        } else {
            1f
        }
    }

    fun applyDetection(analysis: ImageDetectionAnalysis) {
        when (analysis.detectedType) {
            DetectedImageType.DOCUMENT -> {
                selectionMode = CropSelectionMode.DOCUMENT_QUAD
                cropQuad = analysis.suggestedQuad
                cropBounds = analysis.suggestedQuad.boundingCropBounds()
                selectedAspect = CropAspectOption.FREE
            }
            DetectedImageType.PERSON_PHOTO -> {
                selectionMode = CropSelectionMode.PERSON_PORTRAIT
                cropBounds = analysis.suggestedPersonBounds
                cropQuad = CropQuad.fromBounds(analysis.suggestedPersonBounds)
                selectedAspect = if (initialAspectOption != CropAspectOption.FREE) {
                    initialAspectOption
                } else {
                    CropAspectOption.PASSPORT
                }
            }
            DetectedImageType.GENERAL -> {
                selectionMode = CropSelectionMode.FREE_RECT
                cropBounds = if (selectedAspect.ratio != null) {
                    ImageCropGeometry.applyAspectRatio(CropBounds.FULL, selectedAspect.ratio, imageAspect)
                } else {
                    CropBounds.FULL
                }
                cropQuad = CropQuad.fromBounds(cropBounds)
            }
        }
    }

    // Run offline Document vs. Person detection whenever the preview loads or rotates
    LaunchedEffect(previewState, rotationDegrees) {
        val preview = previewState ?: return@LaunchedEffect
        isDetecting = true
        val analysis = SmartImageDetector.analyzeBitmap(preview.bitmap)
        detectionAnalysis = analysis
        isDetecting = false

        val shouldApply = (autoDetectOnOpen && autoAppliedForRotation == -1) ||
            (autoAppliedForRotation != -1 && autoAppliedForRotation != rotationDegrees)
        if (shouldApply) {
            applyDetection(analysis)
            autoAppliedForRotation = rotationDegrees
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0E131B),
            contentColor = Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.crop_cd_cancel),
                                tint = Color.White
                            )
                        }
                        Text(
                            text = title ?: stringResource(R.string.crop_default_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                detectionAnalysis?.let(::applyDetection)
                            },
                            enabled = detectionAnalysis != null
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoFixHigh,
                                contentDescription = stringResource(R.string.crop_cd_auto_detect),
                                tint = Color(0xFF38BDF8)
                            )
                        }
                        IconButton(
                            onClick = {
                                rotationDegrees = (rotationDegrees + 90) % 360
                            }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.RotateRight,
                                contentDescription = stringResource(R.string.crop_cd_rotate_90),
                                tint = Color.White
                            )
                        }
                        IconButton(
                            onClick = {
                                selectedAspect = CropAspectOption.FREE
                                cropBounds = CropBounds.FULL
                                cropQuad = CropQuad.FULL
                                if (selectionMode == CropSelectionMode.PERSON_PORTRAIT) {
                                    selectionMode = CropSelectionMode.FREE_RECT
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = stringResource(R.string.crop_cd_reset),
                                tint = Color.White
                            )
                        }
                    }
                }

                // Auto-detection status banner (Document vs Person Photo)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        isDetecting -> Color(0xFF1E293B)
                        detectionAnalysis?.detectedType == DetectedImageType.DOCUMENT -> Color(0xFF102A43)
                        detectionAnalysis?.detectedType == DetectedImageType.PERSON_PHOTO -> Color(0xFF1A2E22)
                        else -> Color(0xFF1E293B)
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        when {
                            isDetecting -> {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color(0xFF38BDF8)
                                )
                                Text(
                                    text = stringResource(R.string.crop_auto_detecting),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFCBD5E1)
                                )
                            }
                            detectionAnalysis != null -> {
                                val info = detectionAnalysis!!
                                val icon = when (info.detectedType) {
                                    DetectedImageType.DOCUMENT -> Icons.Outlined.Description
                                    DetectedImageType.PERSON_PHOTO -> Icons.Outlined.Face
                                    DetectedImageType.GENERAL -> Icons.Outlined.Crop
                                }
                                val badgeColor = when (info.detectedType) {
                                    DetectedImageType.DOCUMENT -> Color(0xFF38BDF8)
                                    DetectedImageType.PERSON_PHOTO -> Color(0xFF4ADE80)
                                    DetectedImageType.GENERAL -> Color(0xFFCBD5E1)
                                }
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = badgeColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(
                                            R.string.crop_auto_detected,
                                            stringResource(info.detectedType.labelRes())
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = badgeColor
                                    )
                                    Text(
                                        text = info.summaryReason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFFCBD5E1)
                                    )
                                }
                            }
                        }
                    }
                }

                // Mode selector chips: Document (4-Corner) | Person | Free Crop
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CropSelectionMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectionMode == mode,
                            onClick = {
                                selectionMode = mode
                                when (mode) {
                                    CropSelectionMode.DOCUMENT_QUAD -> {
                                        selectedAspect = CropAspectOption.FREE
                                        cropQuad = detectionAnalysis?.takeIf { it.documentBoundaryFound }?.suggestedQuad
                                            ?: CropQuad.fromBounds(cropBounds)
                                    }
                                    CropSelectionMode.PERSON_PORTRAIT -> {
                                        selectedAspect = CropAspectOption.PASSPORT
                                        cropBounds = detectionAnalysis?.suggestedPersonBounds
                                            ?: ImageCropGeometry.applyAspectRatio(
                                                cropBounds,
                                                CropAspectOption.PASSPORT.ratio,
                                                imageAspect
                                            )
                                        cropQuad = CropQuad.fromBounds(cropBounds)
                                    }
                                    CropSelectionMode.FREE_RECT -> {
                                        selectedAspect = CropAspectOption.FREE
                                        cropBounds = cropQuad.boundingCropBounds()
                                    }
                                }
                            },
                            label = {
                                Text(
                                    stringResource(
                                        when (mode) {
                                            CropSelectionMode.DOCUMENT_QUAD -> R.string.crop_mode_document_quad
                                            CropSelectionMode.PERSON_PORTRAIT -> R.string.crop_mode_person
                                            CropSelectionMode.FREE_RECT -> R.string.crop_mode_free
                                        }
                                    )
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                labelColor = Color(0xFFE2E8F0),
                                selectedContainerColor = Color(0xFF155EEF),
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                // Live cropped pixel dimension readout
                previewState?.let { preview ->
                    val effectiveBounds = if (selectionMode == CropSelectionMode.DOCUMENT_QUAD) {
                        cropQuad.boundingCropBounds()
                    } else {
                        cropBounds
                    }
                    val estW = (preview.originalWidth * effectiveBounds.width).roundToInt().coerceAtLeast(1)
                    val estH = (preview.originalHeight * effectiveBounds.height).roundToInt().coerceAtLeast(1)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (selectionMode == CropSelectionMode.DOCUMENT_QUAD) {
                                stringResource(R.string.crop_hint_quad, estW.toString(), estH.toString())
                            } else {
                                stringResource(R.string.crop_hint_rect, estW.toString(), estH.toString())
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF94A3B8)
                        )
                    }
                }

                // Interactive crop canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(14.dp)
                        .onSizeChanged { containerSize = it },
                    contentAlignment = Alignment.Center
                ) {
                    val preview = previewState
                    if (preview == null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(color = Color.White)
                            Text(stringResource(R.string.crop_loading), color = Color(0xFFCBD5E1))
                        }
                    } else {
                        val imageBitmap = remember(preview.bitmap) { preview.bitmap.asImageBitmap() }
                        val imageRect = remember(containerSize, preview.bitmap.width, preview.bitmap.height) {
                            ImageCropGeometry.fitImageRect(
                                containerWidth = containerSize.width.toFloat(),
                                containerHeight = containerSize.height.toFloat(),
                                imageWidth = preview.bitmap.width,
                                imageHeight = preview.bitmap.height
                            )
                        }

                        Image(
                            bitmap = imageBitmap,
                            contentDescription = stringResource(R.string.crop_cd_preview),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )

                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(imageRect, selectionMode, selectedAspect, imageAspect) {
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            if (imageRect.width <= 0f || imageRect.height <= 0f) {
                                                activeHandle = CropDragHandle.NONE
                                                return@detectDragGestures
                                            }
                                            activeHandle = if (selectionMode == CropSelectionMode.DOCUMENT_QUAD) {
                                                ImageCropGeometry.detectQuadHandle(
                                                    touch = start,
                                                    quad = cropQuad,
                                                    imageRect = imageRect,
                                                    touchRadiusPx = touchRadiusPx
                                                )
                                            } else {
                                                val cropPx = Rect(
                                                    left = imageRect.left + cropBounds.left * imageRect.width,
                                                    top = imageRect.top + cropBounds.top * imageRect.height,
                                                    right = imageRect.left + cropBounds.right * imageRect.width,
                                                    bottom = imageRect.top + cropBounds.bottom * imageRect.height
                                                )
                                                ImageCropGeometry.detectHandle(
                                                    touch = start,
                                                    cropRectPx = cropPx,
                                                    touchRadiusPx = touchRadiusPx
                                                )
                                            }
                                        },
                                        onDrag = { change, dragAmount ->
                                            if (activeHandle == CropDragHandle.NONE) return@detectDragGestures
                                            if (imageRect.width <= 0f || imageRect.height <= 0f) return@detectDragGestures
                                            change.consume()
                                            val dxNorm = dragAmount.x / imageRect.width
                                            val dyNorm = dragAmount.y / imageRect.height
                                            if (selectionMode == CropSelectionMode.DOCUMENT_QUAD) {
                                                cropQuad = ImageCropGeometry.updateQuadForDrag(
                                                    quad = cropQuad,
                                                    handle = activeHandle,
                                                    dxNorm = dxNorm,
                                                    dyNorm = dyNorm
                                                )
                                                cropBounds = cropQuad.boundingCropBounds()
                                            } else {
                                                cropBounds = ImageCropGeometry.updateBoundsForDrag(
                                                    bounds = cropBounds,
                                                    handle = activeHandle,
                                                    dxNorm = dxNorm,
                                                    dyNorm = dyNorm,
                                                    lockedAspect = selectedAspect.ratio,
                                                    imageAspect = imageAspect
                                                )
                                                cropQuad = CropQuad.fromBounds(cropBounds)
                                            }
                                        },
                                        onDragEnd = { activeHandle = CropDragHandle.NONE },
                                        onDragCancel = { activeHandle = CropDragHandle.NONE }
                                    )
                                }
                        ) {
                            if (imageRect.width <= 0f || imageRect.height <= 0f) return@Canvas
                            val scrim = Color.Black.copy(alpha = 0.60f)
                            val accent = Color(0xFF38BDF8)
                            val gridColor = Color.White.copy(alpha = 0.42f)

                            if (selectionMode == CropSelectionMode.DOCUMENT_QUAD) {
                                fun toPx(pt: CropPoint) = Offset(
                                    imageRect.left + pt.x * imageRect.width,
                                    imageRect.top + pt.y * imageRect.height
                                )
                                val tl = toPx(cropQuad.topLeft)
                                val tr = toPx(cropQuad.topRight)
                                val br = toPx(cropQuad.bottomRight)
                                val bl = toPx(cropQuad.bottomLeft)

                                val quadPath = Path().apply {
                                    moveTo(tl.x, tl.y)
                                    lineTo(tr.x, tr.y)
                                    lineTo(br.x, br.y)
                                    lineTo(bl.x, bl.y)
                                    close()
                                }

                                // Mask outside the 4-corner document quad
                                clipPath(quadPath, clipOp = ClipOp.Difference) {
                                    drawRect(scrim, topLeft = Offset.Zero, size = size)
                                }

                                // Perspective rule-of-thirds lines inside quad
                                for (i in 1..2) {
                                    val t = i / 3f
                                    val topPt = Offset(tl.x + (tr.x - tl.x) * t, tl.y + (tr.y - tl.y) * t)
                                    val botPt = Offset(bl.x + (br.x - bl.x) * t, bl.y + (br.y - bl.y) * t)
                                    val leftPt = Offset(tl.x + (bl.x - tl.x) * t, tl.y + (bl.y - tl.y) * t)
                                    val rightPt = Offset(tr.x + (br.x - tr.x) * t, tr.y + (br.y - tr.y) * t)
                                    drawLine(gridColor, topPt, botPt, strokeWidth = gridStrokePx)
                                    drawLine(gridColor, leftPt, rightPt, strokeWidth = gridStrokePx)
                                }

                                // Crisp quad outline
                                drawPath(path = quadPath, color = accent, style = Stroke(width = borderStrokePx * 1.4f))

                                // Edge midpoint handles
                                val mids = listOf(
                                    Offset((tl.x + tr.x) / 2f, (tl.y + tr.y) / 2f),
                                    Offset((tr.x + br.x) / 2f, (tr.y + br.y) / 2f),
                                    Offset((br.x + bl.x) / 2f, (br.y + bl.y) / 2f),
                                    Offset((bl.x + tl.x) / 2f, (bl.y + tl.y) / 2f)
                                )
                                mids.forEach { mid ->
                                    drawCircle(color = Color.White, radius = edgeHandleRadiusPx, center = mid)
                                    drawCircle(color = accent, radius = edgeHandleRadiusPx * 0.65f, center = mid)
                                }

                                // Prominent 4 corner draggable handles
                                listOf(tl, tr, br, bl).forEach { corner ->
                                    drawCircle(color = Color.White, radius = cornerRadiusPx, center = corner)
                                    drawCircle(color = Color(0xFF155EEF), radius = cornerRadiusPx * 0.72f, center = corner)
                                }
                            } else {
                                val left = imageRect.left + cropBounds.left * imageRect.width
                                val top = imageRect.top + cropBounds.top * imageRect.height
                                val right = imageRect.left + cropBounds.right * imageRect.width
                                val bottom = imageRect.top + cropBounds.bottom * imageRect.height
                                val cropW = (right - left).coerceAtLeast(1f)
                                val cropH = (bottom - top).coerceAtLeast(1f)

                                drawRect(scrim, topLeft = Offset(0f, 0f), size = Size(size.width, top.coerceAtLeast(0f)))
                                drawRect(
                                    scrim,
                                    topLeft = Offset(0f, bottom),
                                    size = Size(size.width, (size.height - bottom).coerceAtLeast(0f))
                                )
                                drawRect(scrim, topLeft = Offset(0f, top), size = Size(left.coerceAtLeast(0f), cropH))
                                drawRect(
                                    scrim,
                                    topLeft = Offset(right, top),
                                    size = Size((size.width - right).coerceAtLeast(0f), cropH)
                                )

                                drawRect(
                                    color = Color.White,
                                    topLeft = Offset(left, top),
                                    size = Size(cropW, cropH),
                                    style = Stroke(width = borderStrokePx)
                                )

                                for (i in 1..2) {
                                    val gx = left + cropW * (i / 3f)
                                    val gy = top + cropH * (i / 3f)
                                    drawLine(gridColor, Offset(gx, top), Offset(gx, bottom), strokeWidth = gridStrokePx)
                                    drawLine(gridColor, Offset(left, gy), Offset(right, gy), strokeWidth = gridStrokePx)
                                }

                                val len = min(handleLengthPx, min(cropW, cropH) / 3f)
                                drawLine(accent, Offset(left, top), Offset(left + len, top), strokeWidth = handleStrokePx)
                                drawLine(accent, Offset(left, top), Offset(left, top + len), strokeWidth = handleStrokePx)
                                drawLine(accent, Offset(right - len, top), Offset(right, top), strokeWidth = handleStrokePx)
                                drawLine(accent, Offset(right, top), Offset(right, top + len), strokeWidth = handleStrokePx)
                                drawLine(accent, Offset(right - len, bottom), Offset(right, bottom), strokeWidth = handleStrokePx)
                                drawLine(accent, Offset(right, bottom - len), Offset(right, bottom), strokeWidth = handleStrokePx)
                                drawLine(accent, Offset(left, bottom), Offset(left + len, bottom), strokeWidth = handleStrokePx)
                                drawLine(accent, Offset(left, bottom - len), Offset(left, bottom), strokeWidth = handleStrokePx)
                            }

                            // Precision corner/edge magnifier loupe while dragging so finger never obscures the point
                            if (activeHandle != CropDragHandle.NONE && activeHandle != CropDragHandle.MOVE) {
                                val activeQuad = if (selectionMode == CropSelectionMode.DOCUMENT_QUAD) {
                                    cropQuad
                                } else {
                                    CropQuad.fromBounds(cropBounds)
                                }
                                val (focusNorm, adjacentNorms) = when (activeHandle) {
                                    CropDragHandle.TOP_LEFT -> activeQuad.topLeft to listOf(activeQuad.topRight, activeQuad.bottomLeft)
                                    CropDragHandle.TOP_RIGHT -> activeQuad.topRight to listOf(activeQuad.topLeft, activeQuad.bottomRight)
                                    CropDragHandle.BOTTOM_RIGHT -> activeQuad.bottomRight to listOf(activeQuad.topRight, activeQuad.bottomLeft)
                                    CropDragHandle.BOTTOM_LEFT -> activeQuad.bottomLeft to listOf(activeQuad.topLeft, activeQuad.bottomRight)
                                    CropDragHandle.TOP -> CropPoint(
                                        (activeQuad.topLeft.x + activeQuad.topRight.x) / 2f,
                                        (activeQuad.topLeft.y + activeQuad.topRight.y) / 2f
                                    ) to listOf(activeQuad.topLeft, activeQuad.topRight)
                                    CropDragHandle.RIGHT -> CropPoint(
                                        (activeQuad.topRight.x + activeQuad.bottomRight.x) / 2f,
                                        (activeQuad.topRight.y + activeQuad.bottomRight.y) / 2f
                                    ) to listOf(activeQuad.topRight, activeQuad.bottomRight)
                                    CropDragHandle.BOTTOM -> CropPoint(
                                        (activeQuad.bottomLeft.x + activeQuad.bottomRight.x) / 2f,
                                        (activeQuad.bottomLeft.y + activeQuad.bottomRight.y) / 2f
                                    ) to listOf(activeQuad.bottomLeft, activeQuad.bottomRight)
                                    CropDragHandle.LEFT -> CropPoint(
                                        (activeQuad.topLeft.x + activeQuad.bottomLeft.x) / 2f,
                                        (activeQuad.topLeft.y + activeQuad.bottomLeft.y) / 2f
                                    ) to listOf(activeQuad.topLeft, activeQuad.bottomLeft)
                                    else -> null to emptyList()
                                }
                                if (focusNorm != null) {
                                    val focusCanvasPos = Offset(
                                        imageRect.left + focusNorm.x * imageRect.width,
                                        imageRect.top + focusNorm.y * imageRect.height
                                    )
                                    drawCropCornerMagnifier(
                                        imageBitmap = imageBitmap,
                                        focusNormalized = focusNorm,
                                        focusCanvasPos = focusCanvasPos,
                                        renderedImageWidthPx = imageRect.width,
                                        adjacentNormalizedPoints = adjacentNorms,
                                        accentColor = accent
                                    )
                                }
                            }
                        }
                    }
                }

                // Aspect ratio selector bar (when in Person or Free Rect mode)
                if (selectionMode != CropSelectionMode.DOCUMENT_QUAD) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF161D29))
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CropAspectOption.entries.forEach { option ->
                            FilterChip(
                                selected = selectedAspect == option,
                                onClick = {
                                    selectedAspect = option
                                    if (option.ratio != null) {
                                        cropBounds = ImageCropGeometry.applyAspectRatio(
                                            current = cropBounds,
                                            targetAspect = option.ratio,
                                            imageAspect = imageAspect
                                        )
                                        cropQuad = CropQuad.fromBounds(cropBounds)
                                    }
                                },
                                label = {
                                    Text(
                                        if (option == CropAspectOption.FREE) {
                                            stringResource(R.string.editor_aspect_free)
                                        } else {
                                            option.label
                                        }
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    labelColor = Color(0xFFE2E8F0),
                                    selectedContainerColor = Color(0xFF155EEF),
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                }

                // Bottom actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF161D29))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { onUseOriginal(imageUri) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.crop_use_original), color = Color.White)
                    }
                    Button(
                        onClick = {
                            val finalQuad = if (selectionMode == CropSelectionMode.DOCUMENT_QUAD) {
                                cropQuad
                            } else {
                                null
                            }
                            val finalBounds = finalQuad?.boundingCropBounds() ?: cropBounds
                            onApplyCrop(
                                ImageCropResult(
                                    sourceUri = imageUri,
                                    cropBounds = finalBounds,
                                    rotationDegrees = rotationDegrees,
                                    aspectOption = if (selectionMode == CropSelectionMode.DOCUMENT_QUAD) {
                                        CropAspectOption.FREE
                                    } else {
                                        selectedAspect
                                    },
                                    detectedType = detectionAnalysis?.detectedType ?: DetectedImageType.GENERAL,
                                    selectionMode = selectionMode,
                                    quad = finalQuad
                                )
                            )
                        },
                        enabled = previewState != null,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.crop_apply))
                    }
                }
            }
        }
    }
}
