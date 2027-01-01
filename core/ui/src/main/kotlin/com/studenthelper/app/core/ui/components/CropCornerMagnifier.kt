package com.studenthelper.app.core.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure geometry helpers for placing and sampling a circular finger-clearing corner magnifier loupe.
 */
object CropMagnifierMath {

    /**
     * Computes the loupe center inside a canvas of size ([canvasWidth], [canvasHeight]):
     * - By default, floats directly above [focusCanvasPos] by [fingerClearancePx] + [radiusPx]
     *   so the user's finger below the handle never blocks the magnified view.
     * - If placing it above would clip past the top edge (e.g., dragging Top-Left or Top-Right near
     *   the top of the screen), flips cleanly into the opposite top corner away from the finger.
     */
    fun computeLoupeCenter(
        focusCanvasPos: Offset,
        canvasWidth: Float,
        canvasHeight: Float,
        radiusPx: Float,
        fingerClearancePx: Float,
        marginPx: Float
    ): Offset {
        if (canvasWidth <= 0f || canvasHeight <= 0f) return Offset.Zero
        val safeMinX = (radiusPx + marginPx).coerceAtMost(canvasWidth / 2f)
        val safeMaxX = (canvasWidth - radiusPx - marginPx).coerceAtLeast(safeMinX)
        val safeMinY = (radiusPx + marginPx).coerceAtMost(canvasHeight / 2f)
        val safeMaxY = (canvasHeight - radiusPx - marginPx).coerceAtLeast(safeMinY)

        val aboveY = focusCanvasPos.y - fingerClearancePx - radiusPx
        return if (aboveY >= safeMinY) {
            Offset(
                x = focusCanvasPos.x.coerceIn(safeMinX, safeMaxX),
                y = aboveY.coerceIn(safeMinY, safeMaxY)
            )
        } else {
            // Finger is near top edge: flip to opposite top corner so thumb/finger never covers loupe
            val placeRight = focusCanvasPos.x < canvasWidth * 0.5f
            Offset(
                x = if (placeRight) safeMaxX else safeMinX,
                y = safeMinY
            )
        }
    }
}

/**
 * Draws a crisp circular optical magnifier loupe showing a zoomed-in view of [imageBitmap]
 * centered on [focusNormalized] with magnified adjacent crop edges and a precision crosshair.
 */
fun DrawScope.drawCropCornerMagnifier(
    imageBitmap: ImageBitmap,
    focusNormalized: CropPoint,
    focusCanvasPos: Offset,
    renderedImageWidthPx: Float,
    adjacentNormalizedPoints: List<CropPoint> = emptyList(),
    zoomFactor: Float = 2.6f,
    loupeRadiusDp: Dp = 56.dp,
    accentColor: Color = Color(0xFF38BDF8),
    reusableClipPath: Path? = null
) {
    val bmpW = imageBitmap.width
    val bmpH = imageBitmap.height
    if (bmpW <= 0 || bmpH <= 0 || renderedImageWidthPx <= 0f || size.width <= 0f || size.height <= 0f) {
        return
    }

    val radiusPx = loupeRadiusDp.toPx().coerceAtMost(minOf(size.width, size.height) * 0.28f)
    if (radiusPx < 16f) return

    val fingerClearancePx = 46.dp.toPx()
    val marginPx = 12.dp.toPx()
    val loupeCenter = CropMagnifierMath.computeLoupeCenter(
        focusCanvasPos = focusCanvasPos,
        canvasWidth = size.width,
        canvasHeight = size.height,
        radiusPx = radiusPx,
        fingerClearancePx = fingerClearancePx,
        marginPx = marginPx
    )

    val cx = loupeCenter.x
    val cy = loupeCenter.y

    // Soft outer drop shadow ring for legibility over bright paper
    drawCircle(
        color = Color(0x88000000),
        radius = radiusPx + 4.dp.toPx(),
        center = loupeCenter
    )

    val clipCircle = (reusableClipPath ?: Path()).apply {
        rewind()
        addOval(Rect(cx - radiusPx, cy - radiusPx, cx + radiusPx, cy + radiusPx))
    }

    val baseScale = renderedImageWidthPx / bmpW.toFloat()
    val pxPerBmpPx = max(baseScale * zoomFactor, 0.5f)
    val focusBmpX = focusNormalized.x.coerceIn(0f, 1f) * bmpW
    val focusBmpY = focusNormalized.y.coerceIn(0f, 1f) * bmpH
    val halfSpanBmp = radiusPx / pxPerBmpPx

    val srcL = floor(focusBmpX - halfSpanBmp).toInt().coerceIn(0, bmpW - 1)
    val srcT = floor(focusBmpY - halfSpanBmp).toInt().coerceIn(0, bmpH - 1)
    val srcR = ceil(focusBmpX + halfSpanBmp).toInt().coerceIn(srcL + 1, bmpW)
    val srcB = ceil(focusBmpY + halfSpanBmp).toInt().coerceIn(srcT + 1, bmpH)

    val dstL = cx + (srcL - focusBmpX) * pxPerBmpPx
    val dstT = cy + (srcT - focusBmpY) * pxPerBmpPx
    val dstW = (srcR - srcL) * pxPerBmpPx
    val dstH = (srcB - srcT) * pxPerBmpPx

    clipPath(clipCircle) {
        // Dark backdrop for out-of-image borders when dragging right onto an image corner
        drawRect(
            color = Color(0xFF0E131B),
            topLeft = Offset(cx - radiusPx, cy - radiusPx),
            size = Size(radiusPx * 2f, radiusPx * 2f)
        )

        // Magnified image patch
        drawImage(
            image = imageBitmap,
            srcOffset = IntOffset(srcL, srcT),
            srcSize = IntSize(srcR - srcL, srcB - srcT),
            dstOffset = IntOffset(dstL.roundToInt(), dstT.roundToInt()),
            dstSize = IntSize(dstW.roundToInt().coerceAtLeast(1), dstH.roundToInt().coerceAtLeast(1)),
            filterQuality = FilterQuality.Medium
        )

        // Magnified crop boundary lines radiating from this corner for exact edge alignment
        val edgeStrokePx = 2.dp.toPx()
        adjacentNormalizedPoints.forEach { adj ->
            val dx = (adj.x - focusNormalized.x) * bmpW * pxPerBmpPx
            val dy = (adj.y - focusNormalized.y) * bmpH * pxPerBmpPx
            drawLine(
                color = accentColor.copy(alpha = 0.90f),
                start = loupeCenter,
                end = Offset(cx + dx, cy + dy),
                strokeWidth = edgeStrokePx
            )
        }

        // Precision open-center crosshair with dark contrast outline so exact pixel stays visible
        val armInner = 6.dp.toPx()
        val armOuter = 18.dp.toPx()
        val outlineStroke = 2.5.dp.toPx()
        val crossStroke = 1.25.dp.toPx()
        val darkHalo = Color(0xAA000000)

        fun drawCrossArm(start: Offset, end: Offset) {
            drawLine(darkHalo, start, end, strokeWidth = outlineStroke)
            drawLine(Color.White, start, end, strokeWidth = crossStroke)
        }

        drawCrossArm(Offset(cx - armOuter, cy), Offset(cx - armInner, cy))
        drawCrossArm(Offset(cx + armInner, cy), Offset(cx + armOuter, cy))
        drawCrossArm(Offset(cx, cy - armOuter), Offset(cx, cy - armInner))
        drawCrossArm(Offset(cx, cy + armInner), Offset(cx, cy + armOuter))

        // Open target ring + pinpoint center dot right on the exact corner coordinate
        drawCircle(
            color = darkHalo,
            radius = armInner,
            center = loupeCenter,
            style = Stroke(width = 2.2.dp.toPx())
        )
        drawCircle(
            color = accentColor,
            radius = armInner,
            center = loupeCenter,
            style = Stroke(width = 1.4.dp.toPx())
        )
        drawCircle(
            color = accentColor,
            radius = 1.8.dp.toPx(),
            center = loupeCenter
        )
    }

    // Crisp outer rim rings
    drawCircle(
        color = Color.White,
        radius = radiusPx,
        center = loupeCenter,
        style = Stroke(width = 2.5.dp.toPx())
    )
    drawCircle(
        color = accentColor,
        radius = radiusPx - 1.5.dp.toPx(),
        center = loupeCenter,
        style = Stroke(width = 1.2.dp.toPx())
    )
}
