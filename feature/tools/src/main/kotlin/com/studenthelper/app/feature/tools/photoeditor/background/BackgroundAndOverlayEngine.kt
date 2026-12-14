package com.studenthelper.app.feature.tools.photoeditor.background

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.studenthelper.app.feature.tools.photoeditor.domain.BackgroundSettings
import com.studenthelper.app.feature.tools.photoeditor.domain.BrushStrokeMode
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorBackgroundMode
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorBrushStroke
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorExportFormat
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorTextFont
import com.studenthelper.app.feature.tools.photoeditor.domain.TextAnnotationLayer
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Handles:
 * 1. On-device ML Kit Subject Segmentation background editing (White, Light Blue, Custom Solid, Transparent)
 *    with soft edge refinement and honest fallback messaging (never claims perfect hair extraction).
 * 2. Manual Eraser / Restore / Annotation brush strokes.
 * 3. Non-destructive vector Text & Annotation layer compositing.
 */
@Singleton
class BackgroundAndOverlayEngine @Inject constructor() {

    private val segmenter by lazy {
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundConfidenceMask()
            .build()
        SubjectSegmentation.getClient(options)
    }

    /**
     * Runs on-device ML Kit Subject Segmentation once and extracts a reusable [FloatArray] mask
     * so interactive background color & edge-refinement changes do not re-run ML Kit inference.
     */
    suspend fun computeForegroundMask(
        source: Bitmap,
        warnings: MutableList<String>
    ): FloatArray? {
        val confidenceMask = runCatching {
            val result = segmenter.process(InputImage.fromBitmap(source, 0)).awaitMlKit()
            result.foregroundConfidenceMask
        }.getOrElse { err ->
            warnings.add(
                "On-device subject segmentation unavailable (${err.localizedMessage ?: "model downloading"}); use the manual Eraser tool for edge refinement."
            )
            null
        } ?: return null

        confidenceMask.rewind()
        val count = min(source.width * source.height, confidenceMask.remaining())
        val copy = FloatArray(count)
        confidenceMask.get(copy, 0, count)
        return copy
    }

    /**
     * Composites a cached foreground confidence [mask] onto [source] using [settings]
     * without re-running ML Kit segmentation.
     */
    fun applyBackgroundWithMask(
        source: Bitmap,
        mask: FloatArray,
        settings: BackgroundSettings,
        exportFormat: EditorExportFormat,
        warnings: MutableList<String>
    ): Bitmap {
        if (settings.mode == EditorBackgroundMode.ORIGINAL) return source

        val bgColor: Int? = resolveBackgroundColor(settings, exportFormat, warnings)
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val threshold = settings.foregroundThreshold.coerceIn(0.2f, 0.85f)
        val featherBand = (0.04f + settings.edgeFeather.coerceIn(0f, 1f) * 0.24f)
        val lowCut = (threshold - featherBand).coerceAtLeast(0.05f)
        val highCut = (threshold + featherBand).coerceAtMost(0.95f)
        val bandSpan = max(0.01f, highCut - lowCut)

        val bgR = if (bgColor != null) Color.red(bgColor) else 0
        val bgG = if (bgColor != null) Color.green(bgColor) else 0
        val bgB = if (bgColor != null) Color.blue(bgColor) else 0

        val limit = min(pixels.size, mask.size)
        for (i in 0 until limit) {
            val conf = mask[i]
            val alphaFactor = when {
                conf >= highCut -> 1f
                conf <= lowCut -> 0f
                else -> ((conf - lowCut) / bandSpan).coerceIn(0f, 1f)
            }

            val px = pixels[i]
            val r = Color.red(px)
            val g = Color.green(px)
            val b = Color.blue(px)

            pixels[i] = if (bgColor == null) {
                val outAlpha = (alphaFactor * Color.alpha(px)).roundToInt().coerceIn(0, 255)
                Color.argb(outAlpha, r, g, b)
            } else {
                val outR = (r * alphaFactor + bgR * (1f - alphaFactor)).roundToInt().coerceIn(0, 255)
                val outG = (g * alphaFactor + bgG * (1f - alphaFactor)).roundToInt().coerceIn(0, 255)
                val outB = (b * alphaFactor + bgB * (1f - alphaFactor)).roundToInt().coerceIn(0, 255)
                Color.argb(255, outR, outG, outB)
            }
        }

        val output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        output.setPixels(pixels, 0, w, 0, 0, w, h)
        return output
    }

    suspend fun applyBackground(
        source: Bitmap,
        settings: BackgroundSettings,
        exportFormat: EditorExportFormat,
        warnings: MutableList<String>
    ): Bitmap {
        if (settings.mode == EditorBackgroundMode.ORIGINAL) return source
        val mask = computeForegroundMask(source, warnings) ?: return source
        return applyBackgroundWithMask(source, mask, settings, exportFormat, warnings)
    }

    /**
     * Applies manual Eraser / Restore / Annotation brush strokes non-destructively onto a copy.
     */
    fun applyBrushStrokes(
        current: Bitmap,
        originalSubject: Bitmap?,
        strokes: List<EditorBrushStroke>,
        backgroundSettings: BackgroundSettings,
        exportFormat: EditorExportFormat
    ): Bitmap {
        if (strokes.isEmpty()) return current

        val output = current.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(output)
        val minDim = min(output.width, output.height).toFloat()

        val eraseBgColor: Int? = when (backgroundSettings.mode) {
            EditorBackgroundMode.WHITE -> Color.WHITE
            EditorBackgroundMode.LIGHT_BLUE -> Color.rgb(214, 234, 248)
            EditorBackgroundMode.CUSTOM_SOLID -> backgroundSettings.customColorArgb.toInt()
            EditorBackgroundMode.TRANSPARENT -> if (exportFormat.supportsTransparency) null else Color.WHITE
            EditorBackgroundMode.ORIGINAL -> Color.WHITE
        }

        val scaledOriginal = if (
            originalSubject != null &&
            strokes.any { it.mode == BrushStrokeMode.RESTORE_ORIGINAL }
        ) {
            if (originalSubject.width == output.width && originalSubject.height == output.height) {
                originalSubject
            } else {
                Bitmap.createScaledBitmap(originalSubject, output.width, output.height, true)
            }
        } else {
            null
        }

        try {
            for (stroke in strokes) {
                if (stroke.points.isEmpty()) continue
                val strokeWidthPx = max(4f, stroke.radiusNormalized * minDim * 2f)
                val path = buildPath(stroke, output.width.toFloat(), output.height.toFloat())

                when (stroke.mode) {
                    BrushStrokeMode.ERASE_TO_BACKGROUND -> {
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                            strokeWidth = strokeWidthPx
                            if (eraseBgColor == null) {
                                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                            } else {
                                color = eraseBgColor
                            }
                        }
                        canvas.drawPath(path, paint)
                    }
                    BrushStrokeMode.DRAW_ANNOTATION -> {
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                            strokeWidth = strokeWidthPx
                            color = stroke.colorArgb.toInt()
                        }
                        canvas.drawPath(path, paint)
                    }
                    BrushStrokeMode.RESTORE_ORIGINAL -> {
                        if (scaledOriginal != null) {
                            val maskBitmap = Bitmap.createBitmap(output.width, output.height, Bitmap.Config.ARGB_8888)
                            val maskCanvas = Canvas(maskBitmap)
                            val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                style = Paint.Style.STROKE
                                strokeCap = Paint.Cap.ROUND
                                strokeJoin = Paint.Join.ROUND
                                strokeWidth = strokeWidthPx
                                color = Color.BLACK
                            }
                            maskCanvas.drawPath(path, maskPaint)
                            val restorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                            }
                            maskCanvas.drawBitmap(scaledOriginal, 0f, 0f, restorePaint)
                            canvas.drawBitmap(maskBitmap, 0f, 0f, null)
                            maskBitmap.recycle()
                        }
                    }
                }
            }
        } finally {
            if (scaledOriginal != null && scaledOriginal !== originalSubject && !scaledOriginal.isRecycled) {
                scaledOriginal.recycle()
            }
        }

        return output
    }

    /**
     * Composites non-destructive vector Text & Annotation layers onto a copy of [source].
     */
    fun renderTextLayers(source: Bitmap, layers: List<TextAnnotationLayer>): Bitmap {
        if (layers.isEmpty()) return source

        val output = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(output)
        val scaleRef = max(output.width, output.height) / 500f

        for (layer in layers) {
            if (layer.text.isBlank()) continue
            val cx = layer.normalizedX.coerceIn(0f, 1f) * output.width
            val cy = layer.normalizedY.coerceIn(0f, 1f) * output.height

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = layer.colorArgb.toInt()
                textSize = (layer.fontSizeSp * scaleRef).coerceIn(14f, output.height * 0.28f)
                textAlign = Paint.Align.CENTER
                typeface = when (layer.font) {
                    EditorTextFont.SANS_SERIF -> Typeface.SANS_SERIF
                    EditorTextFont.SERIF -> Typeface.SERIF
                    EditorTextFont.MONOSPACE -> Typeface.MONOSPACE
                    EditorTextFont.BOLD_SANS -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
            }

            val textWidth = textPaint.measureText(layer.text)
            val fm = textPaint.fontMetrics
            val textHeight = fm.descent - fm.ascent
            val padX = textPaint.textSize * 0.45f
            val padY = textPaint.textSize * 0.25f

            canvas.save()
            canvas.translate(cx, cy)
            if (layer.rotationDegrees != 0f) {
                canvas.rotate(layer.rotationDegrees)
            }

            layer.backgroundArgb?.let { bgArgb ->
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = bgArgb.toInt()
                    style = Paint.Style.FILL
                }
                val rect = RectF(
                    -textWidth / 2f - padX,
                    -textHeight / 2f - padY,
                    textWidth / 2f + padX,
                    textHeight / 2f + padY
                )
                canvas.drawRoundRect(rect, padY * 1.4f, padY * 1.4f, bgPaint)
            }

            val baselineY = -(fm.ascent + fm.descent) / 2f
            canvas.drawText(layer.text, 0f, baselineY, textPaint)
            canvas.restore()
        }

        return output
    }

    private fun buildPath(stroke: EditorBrushStroke, w: Float, h: Float): Path {
        val path = Path()
        val first = stroke.points.first()
        path.moveTo(first.x * w, first.y * h)
        if (stroke.points.size == 1) {
            path.lineTo(first.x * w + 0.5f, first.y * h + 0.5f)
        } else {
            for (i in 1 until stroke.points.size) {
                val p = stroke.points[i]
                path.lineTo(p.x * w, p.y * h)
            }
        }
        return path
    }

    private fun resolveBackgroundColor(
        settings: BackgroundSettings,
        format: EditorExportFormat,
        warnings: MutableList<String>
    ): Int? {
        return when (settings.mode) {
            EditorBackgroundMode.ORIGINAL -> null
            EditorBackgroundMode.WHITE -> Color.WHITE
            EditorBackgroundMode.LIGHT_BLUE -> Color.rgb(214, 234, 248)
            EditorBackgroundMode.CUSTOM_SOLID -> settings.customColorArgb.toInt()
            EditorBackgroundMode.TRANSPARENT -> {
                if (!format.supportsTransparency) {
                    warnings.add("${format.label} does not support transparency; flattened onto white background.")
                    Color.WHITE
                } else {
                    null
                }
            }
        }
    }
}

private suspend fun <T> Task<T>.awaitMlKit(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result -> cont.resume(result) }
    addOnFailureListener { err -> cont.resumeWithException(err) }
}
