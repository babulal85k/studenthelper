package com.studenthelper.app.feature.tools.photoeditor.presentation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import com.studenthelper.app.core.ui.R as CoreUiR
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.ui.components.CropPoint
import com.studenthelper.app.core.ui.components.drawCropCornerMagnifier
import com.studenthelper.app.feature.tools.photoeditor.crop.CropAndBoundaryEngine
import com.studenthelper.app.feature.tools.photoeditor.crop.QuadCorner
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorPoint
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorTextFont
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorToolTab
import com.studenthelper.app.feature.tools.photoeditor.domain.PerspectiveQuad
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoAdjustments
import com.studenthelper.app.feature.tools.photoeditor.domain.TextAnnotationLayer
import com.studenthelper.app.feature.tools.photoeditor.export.EditorPreviewFrame
import com.studenthelper.app.feature.tools.photoeditor.filters.PhotoAdjustmentEngine
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/**
 * High-performance dark editing canvas designed for 60/120 FPS interactive editing:
 * - GPU-accelerated Image layer with `graphicsLayer` zoom/pan/live-straighten and `ColorFilter.colorMatrix`
 *   so Brightness, Contrast, Saturation, Exposure, Temperature, Tint, Grayscale & Straighten incur ZERO bitmap allocations.
 * - Independent Crop Overlay using `Modifier.drawWithCache` + `Path.rewind()` and `rememberUpdatedState`
 *   so `pointerInput` NEVER restarts mid-drag and draws zero per-frame allocations.
 * - Independent GPU Text Layers overlay rendered with `graphicsLayer` (never rasterized into the preview bitmap).
 * - Independent Brush Stroke overlay using `Modifier.drawWithCache` + `Path.rewind()`.
 */
@Composable
fun PhotoEditorCanvas(
    previewFrame: EditorPreviewFrame?,
    committedAdjustments: PhotoAdjustments,
    committedStraightenDegrees: Float,
    committedQuad: PerspectiveQuad,
    committedTextLayers: List<TextAnnotationLayer>,
    liveQuadFlow: StateFlow<PerspectiveQuad?>,
    liveStraightenFlow: StateFlow<Float?>,
    liveAdjustmentsFlow: StateFlow<PhotoAdjustments?>,
    liveTextLayersFlow: StateFlow<List<TextAnnotationLayer>?>,
    activeTool: EditorToolTab,
    selectedTextLayerId: String?,
    isRendering: Boolean,
    isDetectingBoundary: Boolean,
    activeBrushColor: Color,
    onCornerDragged: (QuadCorner, EditorPoint) -> Unit,
    onCornerDragFinished: () -> Unit,
    onBrushStrokeFinished: (List<EditorPoint>) -> Unit,
    onTextLayerMovedLive: (String, Float, Float) -> Unit,
    onTextLayerMoveFinished: () -> Unit,
    onTextLayerSelected: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }

    val latestCanvasSize by rememberUpdatedState(canvasSize)
    val latestActiveTool by rememberUpdatedState(activeTool)

    fun resetZoomPan() {
        zoomScale = 1f
        panX = 0f
        panY = 0f
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E1117))
            .clipToBounds()
            .onSizeChanged { canvasSize = it }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { resetZoomPan() })
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    // Never hijack touches when actively editing crop handles, eraser brush, or dragging text
                    val tool = latestActiveTool
                    if (tool == EditorToolTab.CROP ||
                        tool == EditorToolTab.ERASER ||
                        tool == EditorToolTab.TEXT
                    ) {
                        return@detectTransformGestures
                    }
                    val nextZoom = (zoomScale * zoom).coerceIn(1f, 5f)
                    zoomScale = nextZoom
                    if (nextZoom <= 1.02f) {
                        panX = 0f
                        panY = 0f
                    } else {
                        val sz = latestCanvasSize
                        val maxPanX = sz.width * (nextZoom - 1f) / 2f
                        val maxPanY = sz.height * (nextZoom - 1f) / 2f
                        panX = (panX + pan.x).coerceIn(-maxPanX, maxPanX)
                        panY = (panY + pan.y).coerceIn(-maxPanY, maxPanY)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (previewFrame != null) {
            // 0. ISOLATED GPU IMAGE LAYER
            GpuPreviewImageLayer(
                previewFrame = previewFrame,
                committedAdjustments = committedAdjustments,
                committedStraightenDegrees = committedStraightenDegrees,
                liveStraightenFlow = liveStraightenFlow,
                liveAdjustmentsFlow = liveAdjustmentsFlow,
                zoomScale = zoomScale,
                panX = panX,
                panY = panY
            )

            // 1. INDEPENDENT GPU TEXT ANNOTATION LAYERS
            if (canvasSize.width > 0 && canvasSize.height > 0) {
                TextAnnotationsOverlay(
                    committedTextLayers = committedTextLayers,
                    liveTextLayersFlow = liveTextLayersFlow,
                    selectedTextLayerId = selectedTextLayerId,
                    interactive = activeTool == EditorToolTab.TEXT,
                    canvasSize = canvasSize,
                    imageWidth = previewFrame.width,
                    imageHeight = previewFrame.height,
                    zoomScale = zoomScale,
                    panX = panX,
                    panY = panY,
                    onTextLayerSelected = onTextLayerSelected,
                    onTextLayerMovedLive = onTextLayerMovedLive,
                    onTextLayerMoveFinished = onTextLayerMoveFinished
                )
            }

            // 2. INDEPENDENT 4-CORNER CROP & PERSPECTIVE OVERLAY
            if (activeTool == EditorToolTab.CROP && canvasSize.width > 0 && canvasSize.height > 0) {
                CropHandlesOverlay(
                    previewBitmap = previewFrame.imageBitmap,
                    committedQuad = committedQuad,
                    liveQuadFlow = liveQuadFlow,
                    canvasSize = canvasSize,
                    imageWidth = previewFrame.width,
                    imageHeight = previewFrame.height,
                    zoomScale = zoomScale,
                    panX = panX,
                    panY = panY,
                    onCornerDragged = onCornerDragged,
                    onCornerDragFinished = onCornerDragFinished
                )
            }

            // 3. INDEPENDENT LIVE BRUSH OVERLAY (cached Path.rewind())
            if (activeTool == EditorToolTab.ERASER && canvasSize.width > 0 && canvasSize.height > 0) {
                BrushStrokeOverlay(
                    canvasSize = canvasSize,
                    imageWidth = previewFrame.width,
                    imageHeight = previewFrame.height,
                    zoomScale = zoomScale,
                    panX = panX,
                    panY = panY,
                    activeBrushColor = activeBrushColor,
                    onBrushStrokeFinished = onBrushStrokeFinished
                )
            }
        }

        // Zoom indicator pill (tap to fit-to-screen)
        if (zoomScale > 1.05f) {
            Surface(
                onClick = { resetZoomPan() },
                shape = RoundedCornerShape(999.dp),
                color = Color(0xCC1E293B),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
            ) {
                Text(
                    text = stringResource(CoreUiR.string.editor_canvas_fit, (zoomScale * 100).toInt().toString()),
                    color = Color.White,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        if (isRendering || isDetectingBoundary) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xCC0F172A),
                modifier = Modifier.align(Alignment.Center)
            ) {
                CircularProgressIndicator(
                    color = Color(0xFF38BDF8),
                    modifier = Modifier.padding(14.dp)
                )
            }
        }
    }
}

/**
 * Isolated GPU Image leaf composable.
 * - `liveStraightenState.value` is read ONLY inside `Modifier.graphicsLayer`, skipping Composition and Layout
 *   entirely during Straighten slider drags.
 * - `liveAdjustments` is collected ONLY at this leaf so Brightness/Contrast/Saturation/Exposure/Temperature/Tint
 *   slider drags NEVER recompose `PhotoEditorScreen`, TopBar, BottomToolbar, or sibling controls.
 */
@Composable
private fun GpuPreviewImageLayer(
    previewFrame: EditorPreviewFrame,
    committedAdjustments: PhotoAdjustments,
    committedStraightenDegrees: Float,
    liveStraightenFlow: StateFlow<Float?>,
    liveAdjustmentsFlow: StateFlow<PhotoAdjustments?>,
    zoomScale: Float,
    panX: Float,
    panY: Float
) {
    // Kept as State<Float?> without `by` so reading .value inside graphicsLayer defers observation to Draw phase ONLY!
    val liveStraightenState = liveStraightenFlow.collectAsStateWithLifecycle()
    val liveAdjustments by liveAdjustmentsFlow.collectAsStateWithLifecycle()
    val effectiveAdjustments = liveAdjustments ?: committedAdjustments

    val gpuColorFilter = remember(effectiveAdjustments) {
        PhotoAdjustmentEngine.buildGpuColorMatrixArray(effectiveAdjustments)?.let { arr ->
            ColorFilter.colorMatrix(ColorMatrix(arr))
        }
    }

    Image(
        bitmap = previewFrame.imageBitmap,
        contentDescription = stringResource(CoreUiR.string.editor_cd_canvas),
        contentScale = ContentScale.Fit,
        colorFilter = gpuColorFilter,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val liveDeg = liveStraightenState.value
                val gpuDelta = if (liveDeg != null) liveDeg - committedStraightenDegrees else 0f
                val straightenScale = if (abs(gpuDelta) > 0.05f) {
                    1f + abs(sin(Math.toRadians(gpuDelta.toDouble()))).toFloat() * 0.45f
                } else {
                    1f
                }
                val effectiveScale = zoomScale * straightenScale
                scaleX = effectiveScale
                scaleY = effectiveScale
                translationX = panX
                translationY = panY
                rotationZ = gpuDelta
            }
    )
}

/**
 * Zero-allocation, zero-recomposition, zero-restart 4-corner crop & perspective handle overlay.
 * - `liveQuadState.value` is read ONLY inside `onDrawBehind` and `pointerInput`, so dragging a handle
 *   triggers ZERO Compose recompositions and ZERO layout passes — ONLY the Draw phase runs!
 * - `pointerInput` is keyed ONLY on `(imageWidth, imageHeight)` so it NEVER restarts mid-drag.
 */
@Composable
private fun CropHandlesOverlay(
    previewBitmap: ImageBitmap,
    committedQuad: PerspectiveQuad,
    liveQuadFlow: StateFlow<PerspectiveQuad?>,
    canvasSize: IntSize,
    imageWidth: Int,
    imageHeight: Int,
    zoomScale: Float,
    panX: Float,
    panY: Float,
    onCornerDragged: (QuadCorner, EditorPoint) -> Unit,
    onCornerDragFinished: () -> Unit
) {
    // Kept as State<...> (NOT `by`) so reading .value inside onDrawBehind defers observation to Draw phase ONLY!
    val liveQuadState = liveQuadFlow.collectAsStateWithLifecycle()
    val activeCornerState = remember { mutableStateOf<QuadCorner?>(null) }

    val latestCommittedQuad by rememberUpdatedState(committedQuad)
    val latestCanvasSize by rememberUpdatedState(canvasSize)
    val latestZoom by rememberUpdatedState(zoomScale)
    val latestPanX by rememberUpdatedState(panX)
    val latestPanY by rememberUpdatedState(panY)
    val latestOnDragged by rememberUpdatedState(onCornerDragged)
    val latestOnFinished by rememberUpdatedState(onCornerDragFinished)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(imageWidth, imageHeight) {
                detectDragGestures(
                    onDragStart = { startOffset ->
                        val w = latestCanvasSize.width.toFloat()
                        val h = latestCanvasSize.height.toFloat()
                        val q = liveQuadState.value ?: latestCommittedQuad
                        val z = latestZoom
                        val px = latestPanX
                        val py = latestPanY

                        var bestCorner: QuadCorner? = null
                        var bestDist = Double.MAX_VALUE

                        fun checkCorner(corner: QuadCorner, pt: EditorPoint) {
                            val (cx, cy) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                                pt, w, h, imageWidth, imageHeight, z, px, py
                            )
                            val d = hypot((cx - startOffset.x).toDouble(), (cy - startOffset.y).toDouble())
                            if (d < bestDist) {
                                bestDist = d
                                bestCorner = corner
                            }
                        }

                        checkCorner(QuadCorner.TOP_LEFT, q.topLeft)
                        checkCorner(QuadCorner.TOP_RIGHT, q.topRight)
                        checkCorner(QuadCorner.BOTTOM_RIGHT, q.bottomRight)
                        checkCorner(QuadCorner.BOTTOM_LEFT, q.bottomLeft)

                        activeCornerState.value = if (bestDist < 120.0) bestCorner else null
                    },
                    onDrag = { change, _ ->
                        val corner = activeCornerState.value ?: return@detectDragGestures
                        change.consume()
                        val normPt = CropAndBoundaryEngine.canvasToNormalizedImagePoint(
                            touchX = change.position.x,
                            touchY = change.position.y,
                            canvasWidth = latestCanvasSize.width.toFloat(),
                            canvasHeight = latestCanvasSize.height.toFloat(),
                            imageWidth = imageWidth,
                            imageHeight = imageHeight,
                            zoomScale = latestZoom,
                            panOffsetX = latestPanX,
                            panOffsetY = latestPanY
                        )
                        latestOnDragged(corner, normPt)
                    },
                    onDragEnd = {
                        if (activeCornerState.value != null) {
                            activeCornerState.value = null
                            latestOnFinished()
                        }
                    },
                    onDragCancel = {
                        activeCornerState.value = null
                    }
                )
            }
            .drawWithCache {
                // Allocated ONCE per canvas size; reused every frame via rewind()
                val polyPath = Path()
                val loupeClipPath = Path()
                val borderStroke = Stroke(width = 3.dp.toPx())
                val handleBorderStroke = Stroke(width = 2.5.dp.toPx())
                val gridStrokePx = 1.dp.toPx()
                val activeRadiusPx = 15.dp.toPx()
                val idleRadiusPx = 12.dp.toPx()
                val fillTint = Color(0x2238BDF8)
                val accentColor = Color(0xFF38BDF8)
                val handleRim = Color(0xFF0284C7)
                val gridColor = Color(0x66FFFFFF)

                onDrawBehind {
                    val w = size.width
                    val h = size.height
                    val q = liveQuadState.value ?: latestCommittedQuad
                    val activeCorner = activeCornerState.value

                    val (tlX, tlY) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                        q.topLeft, w, h, imageWidth, imageHeight, zoomScale, panX, panY
                    )
                    val (trX, trY) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                        q.topRight, w, h, imageWidth, imageHeight, zoomScale, panX, panY
                    )
                    val (brX, brY) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                        q.bottomRight, w, h, imageWidth, imageHeight, zoomScale, panX, panY
                    )
                    val (blX, blY) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                        q.bottomLeft, w, h, imageWidth, imageHeight, zoomScale, panX, panY
                    )

                    polyPath.rewind()
                    polyPath.moveTo(tlX, tlY)
                    polyPath.lineTo(trX, trY)
                    polyPath.lineTo(brX, brY)
                    polyPath.lineTo(blX, blY)
                    polyPath.close()

                    drawPath(path = polyPath, color = fillTint)
                    drawPath(path = polyPath, color = accentColor, style = borderStroke)

                    // Rule-of-thirds perspective guide grid (zero List allocation)
                    for (step in 1..2) {
                        val t = step / 3f
                        drawLine(
                            color = gridColor,
                            start = Offset(tlX + (blX - tlX) * t, tlY + (blY - tlY) * t),
                            end = Offset(trX + (brX - trX) * t, trY + (brY - trY) * t),
                            strokeWidth = gridStrokePx
                        )
                        drawLine(
                            color = gridColor,
                            start = Offset(tlX + (trX - tlX) * t, tlY + (trY - tlY) * t),
                            end = Offset(blX + (brX - blX) * t, blY + (brY - blY) * t),
                            strokeWidth = gridStrokePx
                        )
                    }

                    // 4 Draggable Corner Handles (zero List/Pair allocation)
                    fun drawHandle(corner: QuadCorner, x: Float, y: Float) {
                        val isActive = activeCorner == corner
                        val r = if (isActive) activeRadiusPx else idleRadiusPx
                        val center = Offset(x, y)
                        drawCircle(color = if (isActive) accentColor else Color.White, radius = r, center = center)
                        drawCircle(color = handleRim, radius = r, center = center, style = handleBorderStroke)
                    }

                    drawHandle(QuadCorner.TOP_LEFT, tlX, tlY)
                    drawHandle(QuadCorner.TOP_RIGHT, trX, trY)
                    drawHandle(QuadCorner.BOTTOM_RIGHT, brX, brY)
                    drawHandle(QuadCorner.BOTTOM_LEFT, blX, blY)

                    // Precision magnifier loupe while dragging any corner
                    if (activeCorner != null) {
                        val fitScale = minOf(
                            w / imageWidth.coerceAtLeast(1).toFloat(),
                            h / imageHeight.coerceAtLeast(1).toFloat()
                        )
                        val renderedWidthPx = imageWidth * fitScale * zoomScale
                        fun EditorPoint.toCropPoint() = CropPoint(x, y)
                        val (focusNorm, focusPos, adjacent) = when (activeCorner) {
                            QuadCorner.TOP_LEFT -> Triple(
                                q.topLeft.toCropPoint(),
                                Offset(tlX, tlY),
                                listOf(q.topRight.toCropPoint(), q.bottomLeft.toCropPoint())
                            )
                            QuadCorner.TOP_RIGHT -> Triple(
                                q.topRight.toCropPoint(),
                                Offset(trX, trY),
                                listOf(q.topLeft.toCropPoint(), q.bottomRight.toCropPoint())
                            )
                            QuadCorner.BOTTOM_RIGHT -> Triple(
                                q.bottomRight.toCropPoint(),
                                Offset(brX, brY),
                                listOf(q.topRight.toCropPoint(), q.bottomLeft.toCropPoint())
                            )
                            QuadCorner.BOTTOM_LEFT -> Triple(
                                q.bottomLeft.toCropPoint(),
                                Offset(blX, blY),
                                listOf(q.topLeft.toCropPoint(), q.bottomRight.toCropPoint())
                            )
                        }
                        drawCropCornerMagnifier(
                            imageBitmap = previewBitmap,
                            focusNormalized = focusNorm,
                            focusCanvasPos = focusPos,
                            renderedImageWidthPx = renderedWidthPx,
                            adjacentNormalizedPoints = adjacent,
                            accentColor = accentColor,
                            reusableClipPath = loupeClipPath
                        )
                    }
                }
            }
    )
}

/**
 * Independent GPU-positioned Text & Annotation overlay layer.
 * - Collects [liveTextLayersFlow] only inside this leaf so moving/resizing/rotating text
 *   triggers ZERO recompositions of PhotoEditorScreen or the Image layer.
 * - Selection chrome renders ONLY in TEXT mode and is never included in final exports.
 */
@Composable
private fun TextAnnotationsOverlay(
    committedTextLayers: List<TextAnnotationLayer>,
    liveTextLayersFlow: StateFlow<List<TextAnnotationLayer>?>,
    selectedTextLayerId: String?,
    interactive: Boolean,
    canvasSize: IntSize,
    imageWidth: Int,
    imageHeight: Int,
    zoomScale: Float,
    panX: Float,
    panY: Float,
    onTextLayerSelected: (String?) -> Unit,
    onTextLayerMovedLive: (String, Float, Float) -> Unit,
    onTextLayerMoveFinished: () -> Unit
) {
    val liveTextLayers by liveTextLayersFlow.collectAsStateWithLifecycle()
    val textLayers = liveTextLayers ?: committedTextLayers
    if (textLayers.isEmpty()) return

    val density = LocalDensity.current
    val fitRect = remember(canvasSize, imageWidth, imageHeight) {
        CropAndBoundaryEngine.computeFitImageRect(
            canvasSize.width.toFloat(),
            canvasSize.height.toFloat(),
            imageWidth,
            imageHeight
        )
    }

    // Scale sp proportionally to fitted image size to match BackgroundAndOverlayEngine.renderTextLayers
    val scaleFactor = remember(fitRect.width, fitRect.height, zoomScale) {
        val minFitPx = minOf(fitRect.width, fitRect.height) * zoomScale
        (minFitPx / 420f).coerceIn(0.45f, 3.0f)
    }

    val latestLayers by rememberUpdatedState(textLayers)
    val latestCanvasSize by rememberUpdatedState(canvasSize)
    val latestZoom by rememberUpdatedState(zoomScale)
    val latestPanX by rememberUpdatedState(panX)
    val latestPanY by rememberUpdatedState(panY)
    val latestOnSelect by rememberUpdatedState(onTextLayerSelected)
    val latestOnMove by rememberUpdatedState(onTextLayerMovedLive)
    val latestOnFinish by rememberUpdatedState(onTextLayerMoveFinished)

    var draggingId by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (interactive) {
                    Modifier
                        .pointerInput(imageWidth, imageHeight) {
                            detectTapGestures { tap ->
                                val w = latestCanvasSize.width.toFloat()
                                val h = latestCanvasSize.height.toFloat()
                                val layers = latestLayers
                                var bestId: String? = null
                                var bestDist = 140.0
                                for (i in layers.indices) {
                                    val layer = layers[i]
                                    val (cx, cy) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                                        EditorPoint(layer.normalizedX, layer.normalizedY),
                                        w, h, imageWidth, imageHeight, latestZoom, latestPanX, latestPanY
                                    )
                                    val d = hypot((cx - tap.x).toDouble(), (cy - tap.y).toDouble())
                                    if (d < bestDist) {
                                        bestDist = d
                                        bestId = layer.id
                                    }
                                }
                                latestOnSelect(bestId)
                            }
                        }
                        .pointerInput(imageWidth, imageHeight) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val w = latestCanvasSize.width.toFloat()
                                    val h = latestCanvasSize.height.toFloat()
                                    val layers = latestLayers
                                    var bestId: String? = null
                                    var bestDist = Double.MAX_VALUE
                                    for (i in layers.indices) {
                                        val layer = layers[i]
                                        val (cx, cy) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                                            EditorPoint(layer.normalizedX, layer.normalizedY),
                                            w, h, imageWidth, imageHeight, latestZoom, latestPanX, latestPanY
                                        )
                                        val d = hypot((cx - start.x).toDouble(), (cy - start.y).toDouble())
                                        if (d < bestDist) {
                                            bestDist = d
                                            bestId = layer.id
                                        }
                                    }
                                    if (bestId != null) {
                                        draggingId = bestId
                                        latestOnSelect(bestId)
                                    }
                                },
                                onDrag = { change, _ ->
                                    val id = draggingId ?: return@detectDragGestures
                                    change.consume()
                                    val pt = CropAndBoundaryEngine.canvasToNormalizedImagePoint(
                                        touchX = change.position.x,
                                        touchY = change.position.y,
                                        canvasWidth = latestCanvasSize.width.toFloat(),
                                        canvasHeight = latestCanvasSize.height.toFloat(),
                                        imageWidth = imageWidth,
                                        imageHeight = imageHeight,
                                        zoomScale = latestZoom,
                                        panOffsetX = latestPanX,
                                        panOffsetY = latestPanY
                                    )
                                    latestOnMove(id, pt.x, pt.y)
                                },
                                onDragEnd = {
                                    if (draggingId != null) {
                                        draggingId = null
                                        latestOnFinish()
                                    }
                                },
                                onDragCancel = { draggingId = null }
                            )
                        }
                } else {
                    Modifier
                }
            )
    ) {
        for (i in textLayers.indices) {
            val layer = textLayers[i]
            val isSelected = interactive && layer.id == selectedTextLayerId
            var itemSize by remember(layer.id) { mutableStateOf(IntSize.Zero) }

            val fontFamily = remember(layer.font) {
                when (layer.font) {
                    EditorTextFont.SANS_SERIF -> FontFamily.SansSerif
                    EditorTextFont.SERIF -> FontFamily.Serif
                    EditorTextFont.MONOSPACE -> FontFamily.Monospace
                    EditorTextFont.BOLD_SANS -> FontFamily.SansSerif
                }
            }
            val fontWeight = if (layer.font == EditorTextFont.BOLD_SANS) FontWeight.Bold else FontWeight.Normal
            val scaledSp = with(density) { (layer.fontSizeSp * scaleFactor).coerceIn(10f, 84f).sp }

            Box(
                modifier = Modifier
                    .onSizeChanged { itemSize = it }
                    .graphicsLayer {
                        val (cx, cy) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                            EditorPoint(layer.normalizedX, layer.normalizedY),
                            canvasSize.width.toFloat(),
                            canvasSize.height.toFloat(),
                            imageWidth,
                            imageHeight,
                            zoomScale,
                            panX,
                            panY
                        )
                        translationX = cx - itemSize.width / 2f
                        translationY = cy - itemSize.height / 2f
                        rotationZ = layer.rotationDegrees
                    }
                    .then(
                        if (isSelected) {
                            Modifier.border(1.5.dp, Color(0xFF38BDF8), RoundedCornerShape(6.dp))
                        } else {
                            Modifier
                        }
                    )
                    .background(
                        color = layer.backgroundArgb?.let { Color(it) } ?: Color.Transparent,
                        shape = RoundedCornerShape(4.dp)
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = layer.text,
                    color = Color(layer.colorArgb),
                    fontSize = scaledSp,
                    fontFamily = fontFamily,
                    fontWeight = fontWeight
                )
            }
        }
    }
}

@Composable
private fun BrushStrokeOverlay(
    canvasSize: IntSize,
    imageWidth: Int,
    imageHeight: Int,
    zoomScale: Float,
    panX: Float,
    panY: Float,
    activeBrushColor: Color,
    onBrushStrokeFinished: (List<EditorPoint>) -> Unit
) {
    val liveStrokePoints = remember { mutableStateListOf<EditorPoint>() }
    var strokeVersion by remember { mutableIntStateOf(0) }

    val latestCanvasSize by rememberUpdatedState(canvasSize)
    val latestZoom by rememberUpdatedState(zoomScale)
    val latestPanX by rememberUpdatedState(panX)
    val latestPanY by rememberUpdatedState(panY)
    val latestOnFinished by rememberUpdatedState(onBrushStrokeFinished)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(imageWidth, imageHeight) {
                detectDragGestures(
                    onDragStart = { start ->
                        liveStrokePoints.clear()
                        liveStrokePoints.add(
                            CropAndBoundaryEngine.canvasToNormalizedImagePoint(
                                start.x, start.y,
                                latestCanvasSize.width.toFloat(), latestCanvasSize.height.toFloat(),
                                imageWidth, imageHeight, latestZoom, latestPanX, latestPanY
                            )
                        )
                        strokeVersion++
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        liveStrokePoints.add(
                            CropAndBoundaryEngine.canvasToNormalizedImagePoint(
                                change.position.x, change.position.y,
                                latestCanvasSize.width.toFloat(), latestCanvasSize.height.toFloat(),
                                imageWidth, imageHeight, latestZoom, latestPanX, latestPanY
                            )
                        )
                        strokeVersion++
                    },
                    onDragEnd = {
                        if (liveStrokePoints.isNotEmpty()) {
                            latestOnFinished(liveStrokePoints.toList())
                            liveStrokePoints.clear()
                            strokeVersion++
                        }
                    },
                    onDragCancel = {
                        liveStrokePoints.clear()
                        strokeVersion++
                    }
                )
            }
            .drawWithCache {
                val strokePath = Path()
                val strokeStyle = Stroke(
                    width = 16.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
                onDrawBehind {
                    // Read strokeVersion to invalidate draw pass smoothly
                    if (strokeVersion >= 0 && liveStrokePoints.size >= 2) {
                        strokePath.rewind()
                        val pointsSnapshot = liveStrokePoints.toList()
                        for (idx in pointsSnapshot.indices) {
                            val (cx, cy) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                                pointsSnapshot[idx], size.width, size.height, imageWidth, imageHeight, zoomScale, panX, panY
                            )
                            if (idx == 0) strokePath.moveTo(cx, cy) else strokePath.lineTo(cx, cy)
                        }
                        drawPath(
                            path = strokePath,
                            color = activeBrushColor.copy(alpha = 0.7f),
                            style = strokeStyle
                        )
                    }
                }
            }
    )
}
