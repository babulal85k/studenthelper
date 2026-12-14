package com.studenthelper.app.feature.tools.photoeditor.presentation

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studenthelper.app.feature.tools.photoeditor.crop.CropAndBoundaryEngine
import com.studenthelper.app.feature.tools.photoeditor.crop.QuadCorner
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorPoint
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorToolTab
import com.studenthelper.app.feature.tools.photoeditor.domain.PerspectiveQuad
import com.studenthelper.app.feature.tools.photoeditor.domain.TextAnnotationLayer
import kotlin.math.hypot

/**
 * Full-screen dark editing canvas supporting:
 * - Pinch-to-zoom, pan, and double-tap fit-to-screen
 * - Draggable 4-corner crop & perspective handles with accurate touch-to-image mapping
 * - Draggable text layers in Text mode
 * - Interactive live Eraser / Restore / Annotation brush drawing in Eraser mode
 */
@Composable
fun PhotoEditorCanvas(
    bitmap: Bitmap?,
    activeTool: EditorToolTab,
    quad: PerspectiveQuad,
    textLayers: List<TextAnnotationLayer>,
    selectedTextLayerId: String?,
    isRendering: Boolean,
    isDetectingBoundary: Boolean,
    activeBrushColor: Color,
    onCornerDragged: (QuadCorner, EditorPoint) -> Unit,
    onCornerDragFinished: () -> Unit,
    onBrushStrokeFinished: (List<EditorPoint>) -> Unit,
    onTextLayerMoved: (String, Float, Float) -> Unit,
    onTextLayerSelected: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }

    var activeCorner by remember { mutableStateOf<QuadCorner?>(null) }
    var draggingTextId by remember { mutableStateOf<String?>(null) }
    val liveStrokePoints = remember { mutableStateListOf<EditorPoint>() }

    fun resetZoomPan() {
        zoomScale = 1f
        panX = 0f
        panY = 0f
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E1117))
            .onSizeChanged { canvasSize = it }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { resetZoomPan() })
            }
            .then(
                if (activeTool != EditorToolTab.CROP &&
                    activeTool != EditorToolTab.ERASER &&
                    activeTool != EditorToolTab.TEXT
                ) {
                    Modifier.pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextZoom = (zoomScale * zoom).coerceIn(1f, 5f)
                            zoomScale = nextZoom
                            if (nextZoom <= 1.02f) {
                                panX = 0f
                                panY = 0f
                            } else {
                                val maxPanX = canvasSize.width * (nextZoom - 1f) / 2f
                                val maxPanY = canvasSize.height * (nextZoom - 1f) / 2f
                                panX = (panX + pan.x).coerceIn(-maxPanX, maxPanX)
                                panY = (panY + pan.y).coerceIn(-maxPanY, maxPanY)
                            }
                        }
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null && !bitmap.isRecycled) {
            val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = "Editing canvas",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panX
                        translationY = panY
                    }
            )

            // 1. CROP & 4-CORNER PERSPECTIVE OVERLAY
            if (activeTool == EditorToolTab.CROP && canvasSize.width > 0 && canvasSize.height > 0) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(quad, bitmap.width, bitmap.height, canvasSize, zoomScale, panX, panY) {
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    val w = canvasSize.width.toFloat()
                                    val h = canvasSize.height.toFloat()
                                    val corners = listOf(
                                        QuadCorner.TOP_LEFT to quad.topLeft,
                                        QuadCorner.TOP_RIGHT to quad.topRight,
                                        QuadCorner.BOTTOM_RIGHT to quad.bottomRight,
                                        QuadCorner.BOTTOM_LEFT to quad.bottomLeft
                                    )
                                    val closest = corners.minByOrNull { (_, pt) ->
                                        val (cx, cy) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                                            pt, w, h, bitmap.width, bitmap.height, zoomScale, panX, panY
                                        )
                                        hypot((cx - startOffset.x).toDouble(), (cy - startOffset.y).toDouble())
                                    }
                                    if (closest != null) {
                                        val (cx, cy) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                                            closest.second, w, h, bitmap.width, bitmap.height, zoomScale, panX, panY
                                        )
                                        val dist = hypot((cx - startOffset.x).toDouble(), (cy - startOffset.y).toDouble())
                                        activeCorner = if (dist < 110.0) closest.first else null
                                    }
                                },
                                onDrag = { change, _ ->
                                    val corner = activeCorner ?: return@detectDragGestures
                                    change.consume()
                                    val normPt = CropAndBoundaryEngine.canvasToNormalizedImagePoint(
                                        touchX = change.position.x,
                                        touchY = change.position.y,
                                        canvasWidth = canvasSize.width.toFloat(),
                                        canvasHeight = canvasSize.height.toFloat(),
                                        imageWidth = bitmap.width,
                                        imageHeight = bitmap.height,
                                        zoomScale = zoomScale,
                                        panOffsetX = panX,
                                        panOffsetY = panY
                                    )
                                    onCornerDragged(corner, normPt)
                                },
                                onDragEnd = {
                                    if (activeCorner != null) {
                                        activeCorner = null
                                        onCornerDragFinished()
                                    }
                                },
                                onDragCancel = { activeCorner = null }
                            )
                        }
                ) {
                    val w = size.width
                    val h = size.height
                    fun toOffset(pt: EditorPoint): Offset {
                        val (cx, cy) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                            pt, w, h, bitmap.width, bitmap.height, zoomScale, panX, panY
                        )
                        return Offset(cx, cy)
                    }

                    val tl = toOffset(quad.topLeft)
                    val tr = toOffset(quad.topRight)
                    val br = toOffset(quad.bottomRight)
                    val bl = toOffset(quad.bottomLeft)

                    val polyPath = Path().apply {
                        moveTo(tl.x, tl.y)
                        lineTo(tr.x, tr.y)
                        lineTo(br.x, br.y)
                        lineTo(bl.x, bl.y)
                        close()
                    }

                    // Semi-transparent highlight fill + crisp cyan/blue quad border
                    drawPath(path = polyPath, color = Color(0x2238BDF8))
                    drawPath(
                        path = polyPath,
                        color = Color(0xFF38BDF8),
                        style = Stroke(width = 3.dp.toPx())
                    )

                    // Rule-of-thirds perspective guide grid
                    for (t in listOf(1f / 3f, 2f / 3f)) {
                        val leftPt = Offset(tl.x + (bl.x - tl.x) * t, tl.y + (bl.y - tl.y) * t)
                        val rightPt = Offset(tr.x + (br.x - tr.x) * t, tr.y + (br.y - tr.y) * t)
                        val topPt = Offset(tl.x + (tr.x - tl.x) * t, tl.y + (tr.y - tl.y) * t)
                        val bottomPt = Offset(bl.x + (br.x - bl.x) * t, bl.y + (br.y - bl.y) * t)
                        drawLine(Color(0x66FFFFFF), leftPt, rightPt, strokeWidth = 1.dp.toPx())
                        drawLine(Color(0x66FFFFFF), topPt, bottomPt, strokeWidth = 1.dp.toPx())
                    }

                    // 4 Draggable Corner Handles
                    val handles = listOf(
                        QuadCorner.TOP_LEFT to tl,
                        QuadCorner.TOP_RIGHT to tr,
                        QuadCorner.BOTTOM_RIGHT to br,
                        QuadCorner.BOTTOM_LEFT to bl
                    )
                    handles.forEach { (corner, pos) ->
                        val isActive = activeCorner == corner
                        drawCircle(
                            color = if (isActive) Color(0xFF38BDF8) else Color.White,
                            radius = if (isActive) 15.dp.toPx() else 12.dp.toPx(),
                            center = pos
                        )
                        drawCircle(
                            color = Color(0xFF0284C7),
                            radius = if (isActive) 15.dp.toPx() else 12.dp.toPx(),
                            center = pos,
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                    }
                }
            }

            // 2. INTERACTIVE ERASER / BRUSH DRAWING OVERLAY
            if (activeTool == EditorToolTab.ERASER && canvasSize.width > 0 && canvasSize.height > 0) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(bitmap.width, bitmap.height, canvasSize, zoomScale, panX, panY) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    liveStrokePoints.clear()
                                    liveStrokePoints.add(
                                        CropAndBoundaryEngine.canvasToNormalizedImagePoint(
                                            start.x, start.y, canvasSize.width.toFloat(), canvasSize.height.toFloat(),
                                            bitmap.width, bitmap.height, zoomScale, panX, panY
                                        )
                                    )
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    liveStrokePoints.add(
                                        CropAndBoundaryEngine.canvasToNormalizedImagePoint(
                                            change.position.x, change.position.y,
                                            canvasSize.width.toFloat(), canvasSize.height.toFloat(),
                                            bitmap.width, bitmap.height, zoomScale, panX, panY
                                        )
                                    )
                                },
                                onDragEnd = {
                                    if (liveStrokePoints.isNotEmpty()) {
                                        onBrushStrokeFinished(liveStrokePoints.toList())
                                        liveStrokePoints.clear()
                                    }
                                },
                                onDragCancel = { liveStrokePoints.clear() }
                            )
                        }
                ) {
                    if (liveStrokePoints.size >= 2) {
                        val path = Path()
                        liveStrokePoints.forEachIndexed { idx, pt ->
                            val (cx, cy) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                                pt, size.width, size.height, bitmap.width, bitmap.height, zoomScale, panX, panY
                            )
                            if (idx == 0) path.moveTo(cx, cy) else path.lineTo(cx, cy)
                        }
                        drawPath(
                            path = path,
                            color = activeBrushColor.copy(alpha = 0.7f),
                            style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
            }

            // 3. INTERACTIVE TEXT LAYER DRAG OVERLAY
            if (activeTool == EditorToolTab.TEXT && textLayers.isNotEmpty() && canvasSize.width > 0) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(textLayers, selectedTextLayerId, bitmap.width, bitmap.height, canvasSize) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    val w = canvasSize.width.toFloat()
                                    val h = canvasSize.height.toFloat()
                                    val hit = textLayers.minByOrNull { layer ->
                                        val (cx, cy) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                                            EditorPoint(layer.normalizedX, layer.normalizedY),
                                            w, h, bitmap.width, bitmap.height, zoomScale, panX, panY
                                        )
                                        hypot((cx - start.x).toDouble(), (cy - start.y).toDouble())
                                    }
                                    if (hit != null) {
                                        draggingTextId = hit.id
                                        onTextLayerSelected(hit.id)
                                    }
                                },
                                onDrag = { change, _ ->
                                    val id = draggingTextId ?: return@detectDragGestures
                                    change.consume()
                                    val pt = CropAndBoundaryEngine.canvasToNormalizedImagePoint(
                                        change.position.x, change.position.y,
                                        canvasSize.width.toFloat(), canvasSize.height.toFloat(),
                                        bitmap.width, bitmap.height, zoomScale, panX, panY
                                    )
                                    onTextLayerMoved(id, pt.x, pt.y)
                                },
                                onDragEnd = { draggingTextId = null },
                                onDragCancel = { draggingTextId = null }
                            )
                        }
                ) {
                    textLayers.forEach { layer ->
                        val (cx, cy) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                            EditorPoint(layer.normalizedX, layer.normalizedY),
                            size.width, size.height, bitmap.width, bitmap.height, zoomScale, panX, panY
                        )
                        val isSelected = layer.id == selectedTextLayerId
                        drawCircle(
                            color = if (isSelected) Color(0xFF38BDF8) else Color(0xAAFFFFFF),
                            radius = 7.dp.toPx(),
                            center = Offset(cx, cy),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }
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
                    text = "${(zoomScale * 100).toInt()}% • Tap to Fit",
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
