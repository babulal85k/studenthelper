package com.studenthelper.app.feature.tools.printstudio.presentation

import android.graphics.Bitmap
import android.graphics.Paint as AndroidPaint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import com.studenthelper.app.core.ui.R as CoreUiR
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import com.studenthelper.app.feature.tools.photoeditor.dpi.DpiDimensionCalculator
import com.studenthelper.app.feature.tools.printstudio.domain.PrintPhotoObject
import com.studenthelper.app.feature.tools.printstudio.domain.PrintProject
import com.studenthelper.app.feature.tools.printstudio.engine.ActiveSnapGuide
import com.studenthelper.app.feature.tools.printstudio.engine.LayoutValidationReport
import com.studenthelper.app.feature.tools.printstudio.engine.PrintResolutionCalculator
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Interactive physical-millimetre paper canvas for Passport Photo Print Studio.
 * Maintains exact physical paper aspect ratio, renders top & left measurement rulers,
 * non-printable margins, cutting guides, alignment snap guides, zoom/pan, and object drag/selection.
 */
@Composable
fun PrintStudioCanvas(
    project: PrintProject,
    thumbnails: Map<String, Bitmap>,
    selectedPhotoIds: Set<String>,
    activeSnapGuides: List<ActiveSnapGuide>,
    validationReport: LayoutValidationReport,
    isPrintPreviewMode: Boolean,
    onSelectPhoto: (String?) -> Unit,
    onDragPhoto: (photoId: String, deltaXMm: Double, deltaYMm: Double) -> Unit,
    onDragFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }

    val latestProject by rememberUpdatedState(project)
    val latestSelectedIds by rememberUpdatedState(selectedPhotoIds)
    val latestPreviewMode by rememberUpdatedState(isPrintPreviewMode)

    val rulerThicknessPx = 34f
    val paddingPx = 20f

    fun computeSheetGeometry(viewW: Float, viewH: Float): SheetCanvasGeometry {
        val availW = max(40f, viewW - rulerThicknessPx - paddingPx * 2f)
        val availH = max(40f, viewH - rulerThicknessPx - paddingPx * 2f)
        val paperW = latestProject.paper.effectiveWidthMm.toFloat().coerceAtLeast(10f)
        val paperH = latestProject.paper.effectiveHeightMm.toFloat().coerceAtLeast(10f)
        val basePxPerMm = min(availW / paperW, availH / paperH)
        val pxPerMm = basePxPerMm * zoom
        val sheetW = paperW * pxPerMm
        val sheetH = paperH * pxPerMm
        val originX = rulerThicknessPx + paddingPx + (availW - sheetW) / 2f + panX
        val originY = rulerThicknessPx + paddingPx + (availH - sheetH) / 2f + panY
        return SheetCanvasGeometry(
            originX = originX,
            originY = originY,
            sheetWidthPx = sheetW,
            sheetHeightPx = sheetH,
            pxPerMm = pxPerMm
        )
    }

    fun hitTestPhoto(tapOffset: Offset): PrintPhotoObject? {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) return null
        val geom = computeSheetGeometry(canvasSize.width.toFloat(), canvasSize.height.toFloat())
        val mmX = ((tapOffset.x - geom.originX) / geom.pxPerMm).toDouble()
        val mmY = ((tapOffset.y - geom.originY) / geom.pxPerMm).toDouble()
        return latestProject.photos
            .sortedByDescending { it.zIndex }
            .firstOrNull { obj ->
                val b = obj.boundingRectMm()
                mmX in b.leftMm..b.rightMm && mmY in b.topMm..b.bottomMm
            }
    }

    fun zoomToPage() {
        zoom = 1f
        panX = 0f
        panY = 0f
    }

    fun zoomToSelectedObject() {
        val selected = latestProject.photos.firstOrNull { it.id in latestSelectedIds }
            ?: latestProject.photos.firstOrNull()
            ?: return
        if (canvasSize.width <= 0 || canvasSize.height <= 0) return
        val availW = max(40f, canvasSize.width.toFloat() - rulerThicknessPx - paddingPx * 2f)
        val availH = max(40f, canvasSize.height.toFloat() - rulerThicknessPx - paddingPx * 2f)
        val paperW = latestProject.paper.effectiveWidthMm.toFloat().coerceAtLeast(10f)
        val paperH = latestProject.paper.effectiveHeightMm.toFloat().coerceAtLeast(10f)
        val basePxPerMm = min(availW / paperW, availH / paperH)
        val b = selected.boundingRectMm()
        val targetZoom = min(
            availW / (b.widthMm.toFloat() * basePxPerMm * 1.8f),
            availH / (b.heightMm.toFloat() * basePxPerMm * 1.8f)
        ).coerceIn(1.2f, 4.5f)
        val pxPerMm = basePxPerMm * targetZoom
        val centerOffsetX = (paperW / 2f - b.centerXMm.toFloat()) * pxPerMm
        val centerOffsetY = (paperH / 2f - b.centerYMm.toFloat()) * pxPerMm
        zoom = targetZoom
        panX = centerOffsetX
        panY = centerOffsetY
    }

    val rulerTextPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#CBD5E1")
            textSize = 22f
        }
    }

    val badgeTextPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 24f
            isFakeBoldText = true
        }
    }

    val overlappingIds = remember(validationReport) {
        validationReport.overlappingPairs.flatMap { listOf(it.first, it.second) }.toSet()
    }
    val outOfBoundsIds = remember(validationReport) {
        validationReport.outOfPrintableAreaIds.toSet()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A))
            .onSizeChanged { canvasSize = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { zoomToPage() },
                    onTap = { offset ->
                        if (!latestPreviewMode) {
                            val hit = hitTestPhoto(offset)
                            onSelectPhoto(hit?.id)
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                var activeDragPhotoId: String? = null
                detectDragGestures(
                    onDragStart = { startOffset ->
                        activeDragPhotoId = if (latestPreviewMode) {
                            null
                        } else {
                            val hit = hitTestPhoto(startOffset)
                            if (hit != null && !hit.locked) {
                                if (hit.id !in latestSelectedIds) {
                                    onSelectPhoto(hit.id)
                                }
                                hit.id
                            } else {
                                null
                            }
                        }
                    },
                    onDragEnd = {
                        if (activeDragPhotoId != null) {
                            onDragFinished()
                            activeDragPhotoId = null
                        }
                    },
                    onDragCancel = {
                        if (activeDragPhotoId != null) {
                            onDragFinished()
                            activeDragPhotoId = null
                        }
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val dragId = activeDragPhotoId
                        if (dragId != null && canvasSize.width > 0 && canvasSize.height > 0) {
                            val geom = computeSheetGeometry(canvasSize.width.toFloat(), canvasSize.height.toFloat())
                            val dMmX = (dragAmount.x / geom.pxPerMm).toDouble()
                            val dMmY = (dragAmount.y / geom.pxPerMm).toDouble()
                            onDragPhoto(dragId, dMmX, dMmY)
                        } else {
                            // Pan viewport when dragging empty sheet area or in Print Preview mode
                            panX += dragAmount.x
                            panY += dragAmount.y
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    if (gestureZoom != 1f) {
                        zoom = (zoom * gestureZoom).coerceIn(0.6f, 5.0f)
                    }
                    if (zoom > 1.01f) {
                        panX += pan.x
                        panY += pan.y
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val geom = computeSheetGeometry(size.width, size.height)
            val paperWmm = project.paper.effectiveWidthMm.toFloat()
            val paperHmm = project.paper.effectiveHeightMm.toFloat()
            val pxPerMm = geom.pxPerMm

            // 1. Drop shadow behind sheet
            drawRect(
                color = Color(0x66000000),
                topLeft = Offset(geom.originX + 6f, geom.originY + 8f),
                size = Size(geom.sheetWidthPx, geom.sheetHeightPx)
            )

            // 2. Physical paper sheet background
            drawRect(
                color = Color(project.paper.backgroundArgb.toInt()),
                topLeft = Offset(geom.originX, geom.originY),
                size = Size(geom.sheetWidthPx, geom.sheetHeightPx)
            )

            // 3. Printable & non-printable margin visualization
            val printable = project.paper.printableRectMm
            val pLeft = geom.originX + printable.leftMm.toFloat() * pxPerMm
            val pTop = geom.originY + printable.topMm.toFloat() * pxPerMm
            val pRight = geom.originX + printable.rightMm.toFloat() * pxPerMm
            val pBottom = geom.originY + printable.bottomMm.toFloat() * pxPerMm

            if (!project.paper.borderlessEnabled) {
                val marginShade = Color(0x18DC2626)
                // Top non-printable band
                drawRect(
                    color = marginShade,
                    topLeft = Offset(geom.originX, geom.originY),
                    size = Size(geom.sheetWidthPx, max(0f, pTop - geom.originY))
                )
                // Bottom non-printable band
                drawRect(
                    color = marginShade,
                    topLeft = Offset(geom.originX, pBottom),
                    size = Size(geom.sheetWidthPx, max(0f, geom.originY + geom.sheetHeightPx - pBottom))
                )
                // Left non-printable band
                drawRect(
                    color = marginShade,
                    topLeft = Offset(geom.originX, pTop),
                    size = Size(max(0f, pLeft - geom.originX), max(0f, pBottom - pTop))
                )
                // Right non-printable band
                drawRect(
                    color = marginShade,
                    topLeft = Offset(pRight, pTop),
                    size = Size(max(0f, geom.originX + geom.sheetWidthPx - pRight), max(0f, pBottom - pTop))
                )
            }

            // Printable area boundary dashed outline
            drawRect(
                color = if (isPrintPreviewMode) Color(0x552563EB) else Color(0xAA2563EB),
                topLeft = Offset(pLeft, pTop),
                size = Size(max(0f, pRight - pLeft), max(0f, pBottom - pTop)),
                style = Stroke(
                    width = 1.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                )
            )

            // 4. Optional snap grid inside printable area (edit mode only)
            if (!isPrintPreviewMode && project.snapSettings.snapToGrid && project.snapSettings.gridStepMm >= 1.0) {
                val stepMm = project.snapSettings.gridStepMm.toFloat()
                var gx = stepMm
                while (gx < paperWmm) {
                    val x = geom.originX + gx * pxPerMm
                    drawLine(
                        color = Color(0x1F64748B),
                        start = Offset(x, geom.originY),
                        end = Offset(x, geom.originY + geom.sheetHeightPx),
                        strokeWidth = 1f
                    )
                    gx += stepMm
                }
                var gy = stepMm
                while (gy < paperHmm) {
                    val y = geom.originY + gy * pxPerMm
                    drawLine(
                        color = Color(0x1F64748B),
                        start = Offset(geom.originX, y),
                        end = Offset(geom.originX + geom.sheetWidthPx, y),
                        strokeWidth = 1f
                    )
                    gy += stepMm
                }
            }

            // 5. Render each photo object at exact physical coordinates
            val sortedPhotos = project.photos.sortedBy { it.zIndex }
            sortedPhotos.forEach { photo ->
                val cxPx = geom.originX + photo.centerXMm.toFloat() * pxPerMm
                val cyPx = geom.originY + photo.centerYMm.toFloat() * pxPerMm
                val wPx = (photo.widthMm.toFloat() * pxPerMm).coerceAtLeast(2f)
                val hPx = (photo.heightMm.toFloat() * pxPerMm).coerceAtLeast(2f)

                val bmp = thumbnails[photo.sourceUriString]
                withTransform({
                    translate(cxPx, cyPx)
                    if (photo.rotationDegrees != 0f) {
                        rotate(photo.rotationDegrees, pivot = Offset.Zero)
                    }
                }) {
                    if (bmp != null && !bmp.isRecycled) {
                        // Compute center-crop src rect to match PrintSheetExporter 1:1
                        val srcRatio = bmp.width.toFloat() / bmp.height.toFloat()
                        val dstRatio = wPx / hPx
                        val (srcOffset, srcSize) = if (srcRatio > dstRatio) {
                            val cropW = (bmp.height * dstRatio).roundToInt().coerceIn(1, bmp.width)
                            IntOffset((bmp.width - cropW) / 2, 0) to IntSize(cropW, bmp.height)
                        } else {
                            val cropH = (bmp.width / dstRatio).roundToInt().coerceIn(1, bmp.height)
                            IntOffset(0, (bmp.height - cropH) / 2) to IntSize(bmp.width, cropH)
                        }
                        drawImage(
                            image = bmp.asImageBitmap(),
                            srcOffset = srcOffset,
                            srcSize = srcSize,
                            dstOffset = IntOffset((-wPx / 2f).roundToInt(), (-hPx / 2f).roundToInt()),
                            dstSize = IntSize(wPx.roundToInt(), hPx.roundToInt())
                        )
                    } else {
                        drawRect(
                            color = Color(0xFFE2E8F0),
                            topLeft = Offset(-wPx / 2f, -hPx / 2f),
                            size = Size(wPx, hPx)
                        )
                    }
                }

                // Selection / Lock / Warning outline (edit mode only)
                if (!isPrintPreviewMode) {
                    val b = photo.boundingRectMm()
                    val bl = geom.originX + b.leftMm.toFloat() * pxPerMm
                    val bt = geom.originY + b.topMm.toFloat() * pxPerMm
                    val bw = (b.widthMm.toFloat() * pxPerMm).coerceAtLeast(2f)
                    val bh = (b.heightMm.toFloat() * pxPerMm).coerceAtLeast(2f)

                    val hasWarning = photo.id in overlappingIds || photo.id in outOfBoundsIds
                    val isSelected = photo.id in selectedPhotoIds
                    if (hasWarning) {
                        drawRect(
                            color = Color(0xFFEF4444),
                            topLeft = Offset(bl, bt),
                            size = Size(bw, bh),
                            style = Stroke(width = 3f)
                        )
                    } else if (isSelected) {
                        drawRect(
                            color = if (photo.locked) Color(0xFFF59E0B) else Color(0xFF38BDF8),
                            topLeft = Offset(bl, bt),
                            size = Size(bw, bh),
                            style = Stroke(width = 3f)
                        )
                        // Corner selection handles
                        val handleRadius = 5.5f
                        listOf(
                            Offset(bl, bt),
                            Offset(bl + bw, bt),
                            Offset(bl, bt + bh),
                            Offset(bl + bw, bt + bh)
                        ).forEach { pt ->
                            drawCircle(color = Color.White, radius = handleRadius, center = pt)
                            drawCircle(
                                color = if (photo.locked) Color(0xFFF59E0B) else Color(0xFF0284C7),
                                radius = handleRadius - 1.5f,
                                center = pt
                            )
                        }
                    }
                    if (photo.locked) {
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawText("LOCK", bl + 6f, bt + 24f, badgeTextPaint)
                        }
                    }
                }
            }

            // 6. Cutting guides (strictly outside photo boundaries — matches PrintSheetExporter)
            val guides = project.cuttingGuides
            val shouldDrawGuides = guides.enabled && (!guides.showOnlyInPrintPreview || isPrintPreviewMode)
            if (shouldDrawGuides) {
                val guideColor = Color(guides.guideColorArgb.toInt())
                val cutMargin = guides.cuttingMarginMm.toFloat().coerceAtLeast(0f)

                if (guides.showCenterAlignmentGuides) {
                    val midX = geom.originX + geom.sheetWidthPx / 2f
                    val midY = geom.originY + geom.sheetHeightPx / 2f
                    val tick = 4f * pxPerMm
                    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
                    drawLine(guideColor, Offset(midX, geom.originY), Offset(midX, geom.originY + tick), 1.5f, pathEffect = dash)
                    drawLine(guideColor, Offset(midX, geom.originY + geom.sheetHeightPx - tick), Offset(midX, geom.originY + geom.sheetHeightPx), 1.5f, pathEffect = dash)
                    drawLine(guideColor, Offset(geom.originX, midY), Offset(geom.originX + tick, midY), 1.5f, pathEffect = dash)
                    drawLine(guideColor, Offset(geom.originX + geom.sheetWidthPx - tick, midY), Offset(geom.originX + geom.sheetWidthPx, midY), 1.5f, pathEffect = dash)
                }

                sortedPhotos.forEach { photo ->
                    val b = photo.boundingRectMm()
                    val l = geom.originX + (b.leftMm.toFloat() - cutMargin) * pxPerMm
                    val t = geom.originY + (b.topMm.toFloat() - cutMargin) * pxPerMm
                    val r = geom.originX + (b.rightMm.toFloat() + cutMargin) * pxPerMm
                    val bt = geom.originY + (b.bottomMm.toFloat() + cutMargin) * pxPerMm

                    if (guides.showThinBorder && !guides.borderlessPhotoLayout) {
                        drawRect(
                            color = guideColor,
                            topLeft = Offset(l - 0.75f, t - 0.75f),
                            size = Size((r - l) + 1.5f, (bt - t) + 1.5f),
                            style = Stroke(width = 1.2f)
                        )
                    }

                    if (guides.showDashedCuttingLines) {
                        val off = (if (guides.borderlessPhotoLayout) 0.35f else 0.15f) * pxPerMm
                        drawRect(
                            color = guideColor,
                            topLeft = Offset(l - off, t - off),
                            size = Size((r - l) + off * 2f, (bt - t) + off * 2f),
                            style = Stroke(
                                width = 1.2f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 5f))
                            )
                        )
                    }

                    if (guides.showCropMarks) {
                        val gapPx = 0.7f * pxPerMm
                        val markLenMm = min(2.5, max(1.2, min(project.horizontalSpacingMm, project.verticalSpacingMm) * 0.75)).toFloat()
                        val lenPx = markLenMm * pxPerMm
                        val sLeft = geom.originX
                        val sTop = geom.originY
                        val sRight = geom.originX + geom.sheetWidthPx
                        val sBottom = geom.originY + geom.sheetHeightPx

                        // Top-left
                        drawLine(guideColor, Offset(l - gapPx, t), Offset((l - gapPx - lenPx).coerceAtLeast(sLeft), t), 1.4f)
                        drawLine(guideColor, Offset(l, t - gapPx), Offset(l, (t - gapPx - lenPx).coerceAtLeast(sTop)), 1.4f)
                        // Top-right
                        drawLine(guideColor, Offset(r + gapPx, t), Offset((r + gapPx + lenPx).coerceAtMost(sRight), t), 1.4f)
                        drawLine(guideColor, Offset(r, t - gapPx), Offset(r, (t - gapPx - lenPx).coerceAtLeast(sTop)), 1.4f)
                        // Bottom-left
                        drawLine(guideColor, Offset(l - gapPx, bt), Offset((l - gapPx - lenPx).coerceAtLeast(sLeft), bt), 1.4f)
                        drawLine(guideColor, Offset(l, bt + gapPx), Offset(l, (bt + gapPx + lenPx).coerceAtMost(sBottom)), 1.4f)
                        // Bottom-right
                        drawLine(guideColor, Offset(r + gapPx, bt), Offset((r + gapPx + lenPx).coerceAtMost(sRight), bt), 1.4f)
                        drawLine(guideColor, Offset(r, bt + gapPx), Offset(r, (bt + gapPx + lenPx).coerceAtMost(sBottom)), 1.4f)
                    }
                }
            }

            // 7. Active magnetic snap alignment guides (live while dragging)
            activeSnapGuides.forEach { snap ->
                if (snap.isVertical) {
                    val x = geom.originX + snap.positionMm.toFloat() * pxPerMm
                    drawLine(
                        color = Color(0xFFEC4899),
                        start = Offset(x, geom.originY),
                        end = Offset(x, geom.originY + geom.sheetHeightPx),
                        strokeWidth = 2f
                    )
                } else {
                    val y = geom.originY + snap.positionMm.toFloat() * pxPerMm
                    drawLine(
                        color = Color(0xFFEC4899),
                        start = Offset(geom.originX, y),
                        end = Offset(geom.originX + geom.sheetWidthPx, y),
                        strokeWidth = 2f
                    )
                }
            }

            // 8. Crisp paper edge outline
            drawRect(
                color = Color(0xFF94A3B8),
                topLeft = Offset(geom.originX, geom.originY),
                size = Size(geom.sheetWidthPx, geom.sheetHeightPx),
                style = Stroke(width = 1.5f)
            )

            // 9. Top & Left physical measurement rulers
            drawRect(
                color = Color(0xEE1E293B),
                topLeft = Offset(0f, 0f),
                size = Size(size.width, rulerThicknessPx)
            )
            drawRect(
                color = Color(0xEE1E293B),
                topLeft = Offset(0f, rulerThicknessPx),
                size = Size(rulerThicknessPx, max(0f, size.height - rulerThicknessPx))
            )

            val rulerUnit = project.paper.unit
            val majorStepMm: Double = when (rulerUnit) {
                PhysicalUnit.INCHES -> 25.4
                PhysicalUnit.CENTIMETRES -> 20.0
                PhysicalUnit.MILLIMETRES -> 20.0
            }
            val minorDivisions = when (rulerUnit) {
                PhysicalUnit.INCHES -> 4
                else -> 2
            }
            val minorStepMm = majorStepMm / minorDivisions

            // Horizontal ruler ticks
            var tickMm = 0.0
            while (tickMm <= project.paper.effectiveWidthMm + 0.01) {
                val x = geom.originX + tickMm.toFloat() * pxPerMm
                if (x >= rulerThicknessPx && x <= size.width) {
                    val isMajor = ((tickMm / majorStepMm) - (tickMm / majorStepMm).roundToInt()).let { kotlin.math.abs(it) < 0.05 }
                    val tickHeight = if (isMajor) 14f else 7f
                    drawLine(
                        color = Color(0xFF94A3B8),
                        start = Offset(x, rulerThicknessPx - tickHeight),
                        end = Offset(x, rulerThicknessPx),
                        strokeWidth = 1.2f
                    )
                    if (isMajor) {
                        val displayVal = DpiDimensionCalculator.convertUnit(tickMm, PhysicalUnit.MILLIMETRES, rulerUnit)
                        val label = if (rulerUnit == PhysicalUnit.INCHES) "${displayVal.roundToInt()}\"" else "${displayVal.roundToInt()}"
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawText(label, x + 3f, 20f, rulerTextPaint)
                        }
                    }
                }
                tickMm += minorStepMm
            }

            // Vertical ruler ticks
            var vTickMm = 0.0
            while (vTickMm <= project.paper.effectiveHeightMm + 0.01) {
                val y = geom.originY + vTickMm.toFloat() * pxPerMm
                if (y >= rulerThicknessPx && y <= size.height) {
                    val isMajor = ((vTickMm / majorStepMm) - (vTickMm / majorStepMm).roundToInt()).let { kotlin.math.abs(it) < 0.05 }
                    val tickW = if (isMajor) 14f else 7f
                    drawLine(
                        color = Color(0xFF94A3B8),
                        start = Offset(rulerThicknessPx - tickW, y),
                        end = Offset(rulerThicknessPx, y),
                        strokeWidth = 1.2f
                    )
                    if (isMajor) {
                        val displayVal = DpiDimensionCalculator.convertUnit(vTickMm, PhysicalUnit.MILLIMETRES, rulerUnit)
                        val label = "${displayVal.roundToInt()}"
                        drawIntoCanvas { canvas ->
                            canvas.nativeCanvas.drawText(label, 3f, y + 16f, rulerTextPaint)
                        }
                    }
                }
                vTickMm += minorStepMm
            }

            // Corner unit badge
            drawRect(
                color = Color(0xFF0F172A),
                topLeft = Offset.Zero,
                size = Size(rulerThicknessPx, rulerThicknessPx)
            )
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawText(rulerUnit.symbol, 5f, 23f, rulerTextPaint)
            }
        }

        // Floating Sheet Info Pill (top-right inside canvas)
        Surface(
            color = Color(0xCC0F172A),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 40.dp, end = 10.dp)
        ) {
            val wLabel = PrintResolutionCalculator.formatPhysicalDimension(project.paper.effectiveWidthMm, project.paper.unit)
            val hLabel = PrintResolutionCalculator.formatPhysicalDimension(project.paper.effectiveHeightMm, project.paper.unit)
            Text(
                text = "${project.paper.preset.label} • $wLabel × $hLabel • ${project.dpi} DPI • ${project.photos.size} photos",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFE2E8F0),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        // Floating Zoom-to-Page / Zoom-to-Object controls (bottom-end inside canvas)
        Surface(
            color = Color(0xCC0F172A),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(horizontal = 4.dp)
            ) {
                IconButton(
                    onClick = { zoom = (zoom / 1.25f).coerceIn(0.6f, 5.0f) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Outlined.ZoomOut,
                        contentDescription = stringResource(CoreUiR.string.print_cd_zoom_out),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { zoomToPage() },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Outlined.FitScreen,
                        contentDescription = stringResource(CoreUiR.string.print_cd_zoom_page),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { zoomToSelectedObject() },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Outlined.CenterFocusStrong,
                        contentDescription = stringResource(CoreUiR.string.print_cd_zoom_object),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { zoom = (zoom * 1.25f).coerceIn(0.6f, 5.0f) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Outlined.ZoomIn,
                        contentDescription = stringResource(CoreUiR.string.print_cd_zoom_in),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private data class SheetCanvasGeometry(
    val originX: Float,
    val originY: Float,
    val sheetWidthPx: Float,
    val sheetHeightPx: Float,
    val pxPerMm: Float
)
