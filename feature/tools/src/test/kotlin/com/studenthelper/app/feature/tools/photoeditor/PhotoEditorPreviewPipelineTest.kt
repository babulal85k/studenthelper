package com.studenthelper.app.feature.tools.photoeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.feature.tools.photoeditor.background.BackgroundAndOverlayEngine
import com.studenthelper.app.feature.tools.photoeditor.data.SafeImageImportManager
import com.studenthelper.app.feature.tools.photoeditor.domain.BackgroundSettings
import com.studenthelper.app.feature.tools.photoeditor.domain.CropTransformSpec
import com.studenthelper.app.feature.tools.photoeditor.domain.DpiDimensionSettings
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorBackgroundMode
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorExportFormat
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorFilterPreset
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorPoint
import com.studenthelper.app.feature.tools.photoeditor.domain.PerspectiveQuad
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoAdjustments
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoEditProject
import com.studenthelper.app.feature.tools.photoeditor.domain.TextAnnotationLayer
import com.studenthelper.app.feature.tools.photoeditor.export.PhotoEditorExportEngine
import com.studenthelper.app.feature.tools.photoeditor.export.PhotoEditorPreviewPipeline
import com.studenthelper.app.feature.tools.photoeditor.filters.PhotoAdjustmentEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoEditorPreviewPipelineTest {

    private lateinit var context: Context
    private lateinit var backgroundEngine: BackgroundAndOverlayEngine
    private lateinit var importManager: SafeImageImportManager
    private lateinit var previewPipeline: PhotoEditorPreviewPipeline
    private lateinit var exportEngine: PhotoEditorExportEngine

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        val dispatcher = UnconfinedTestDispatcher()
        backgroundEngine = BackgroundAndOverlayEngine()
        importManager = SafeImageImportManager(context, dispatcher)
        previewPipeline = PhotoEditorPreviewPipeline(
            imageImportManager = importManager,
            backgroundAndOverlayEngine = backgroundEngine,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher
        )
        exportEngine = PhotoEditorExportEngine(
            context = context,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
            backgroundAndOverlayEngine = backgroundEngine,
            imageImportManager = importManager
        )
    }

    private fun createHighResTestImage(width: Int = 2400, height: Int = 1800): File {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(220, 230, 245))
        val paint = Paint().apply { color = Color.rgb(30, 70, 140) }
        canvas.drawRect(200f, 200f, (width - 200).toFloat(), (height - 200).toFloat(), paint)
        val file = File(context.cacheDir, "perf_test_${width}x${height}_${System.nanoTime()}.jpg")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        bmp.recycle()
        return file
    }

    @Test
    fun gpuColorMatrix_nullForIdentity_andNonNullForGpuSliders() {
        assertThat(PhotoAdjustmentEngine.buildGpuColorMatrixArray(PhotoAdjustments())).isNull()
        assertThat(PhotoAdjustmentEngine.requiresCpuPixelPass(PhotoAdjustments())).isFalse()

        val gpuOnlyCases = listOf(
            PhotoAdjustments(brightness = 0.25f),
            PhotoAdjustments(contrast = 1.4f),
            PhotoAdjustments(saturation = 1.5f),
            PhotoAdjustments(exposure = 0.8f),
            PhotoAdjustments(temperature = 0.4f),
            PhotoAdjustments(tint = -0.3f),
            PhotoAdjustments(grayscale = true),
            PhotoAdjustments(filterPreset = EditorFilterPreset.WARM_NATURAL),
            PhotoAdjustments(filterPreset = EditorFilterPreset.COOL_CLEAR),
            PhotoAdjustments(filterPreset = EditorFilterPreset.GRAYSCALE)
        )

        gpuOnlyCases.forEach { adj ->
            val matrix = PhotoAdjustmentEngine.buildGpuColorMatrixArray(adj)
            assertThat(matrix).isNotNull()
            assertThat(matrix!!.size).isEqualTo(20)
            assertThat(PhotoAdjustmentEngine.requiresCpuPixelPass(adj)).isFalse()
        }
    }

    @Test
    fun requiresCpuPixelPass_trueOnlyForPixelAlgorithms() {
        val cpuCases = listOf(
            PhotoAdjustments(highlights = 0.4f),
            PhotoAdjustments(shadows = -0.5f),
            PhotoAdjustments(blackAndWhite = true),
            PhotoAdjustments(documentEnhancement = true),
            PhotoAdjustments(sharpness = 0.5f),
            PhotoAdjustments(noiseReduction = 0.4f),
            PhotoAdjustments(filterPreset = EditorFilterPreset.MAGIC_SCAN),
            PhotoAdjustments(filterPreset = EditorFilterPreset.BLACK_AND_WHITE)
        )
        cpuCases.forEach { adj ->
            assertThat(PhotoAdjustmentEngine.requiresCpuPixelPass(adj)).isTrue()
        }
    }

    @Test
    fun needsPreviewBitmapUpdate_skipsGpuSliders_textEdits_andCropHandleDragInCropMode() {
        val base = PhotoEditProject(sourceUriString = "file:///sample.jpg")

        // GPU-only sliders must NEVER trigger preview bitmap re-rendering
        assertThat(
            previewPipeline.needsPreviewBitmapUpdate(
                base,
                base.copy(adjustments = base.adjustments.copy(brightness = 0.4f, contrast = 1.3f, saturation = 1.2f)),
                inCropMode = false
            )
        ).isFalse()

        // GPU-only filter preset change must NOT trigger bitmap re-rendering
        assertThat(
            previewPipeline.needsPreviewBitmapUpdate(
                base,
                base.copy(adjustments = base.adjustments.copy(filterPreset = EditorFilterPreset.WARM_NATURAL)),
                inCropMode = false
            )
        ).isFalse()

        // Adding, moving, resizing, or rotating text layers must NEVER trigger bitmap re-rendering
        val withText = base.copy(
            textLayers = listOf(TextAnnotationLayer(id = "t1", text = "Candidate Name", normalizedX = 0.5f, normalizedY = 0.8f))
        )
        val movedText = withText.copy(
            textLayers = listOf(withText.textLayers.first().copy(normalizedX = 0.3f, normalizedY = 0.4f, fontSizeSp = 28f, rotationDegrees = 15f))
        )
        assertThat(previewPipeline.needsPreviewBitmapUpdate(base, withText, inCropMode = false)).isFalse()
        assertThat(previewPipeline.needsPreviewBitmapUpdate(withText, movedText, inCropMode = false)).isFalse()

        // Dragging crop corners while in CROP mode must NOT re-render the bitmap
        val draggedQuad = base.copy(
            crop = base.crop.copy(
                quad = PerspectiveQuad(
                    topLeft = EditorPoint(0.1f, 0.1f),
                    topRight = EditorPoint(0.9f, 0.12f),
                    bottomRight = EditorPoint(0.88f, 0.9f),
                    bottomLeft = EditorPoint(0.12f, 0.88f)
                )
            )
        )
        assertThat(previewPipeline.needsPreviewBitmapUpdate(base, draggedQuad, inCropMode = true)).isFalse()
        // Leaving CROP mode (inCropMode = false) DOES need the cropped bitmap
        assertThat(previewPipeline.needsPreviewBitmapUpdate(base, draggedQuad, inCropMode = false)).isTrue()

        // DPI settings never affect preview bitmap
        assertThat(
            previewPipeline.needsPreviewBitmapUpdate(
                base,
                base.copy(dpiSettings = DpiDimensionSettings(dpi = 600, outputWidthPx = 1200, outputHeightPx = 1600)),
                inCropMode = false
            )
        ).isFalse()

        // CPU effects DO trigger bitmap update
        assertThat(
            previewPipeline.needsPreviewBitmapUpdate(
                base,
                base.copy(adjustments = base.adjustments.copy(sharpness = 0.5f)),
                inCropMode = false
            )
        ).isTrue()
        assertThat(
            previewPipeline.needsPreviewBitmapUpdate(
                base,
                base.copy(crop = CropTransformSpec(rotationDegrees = 90)),
                inCropMode = false
            )
        ).isTrue()
    }

    @Test
    fun previewPipeline_decodesSourceOnce_andReusesStagesAcrossEdits() = runTest {
        val file = createHighResTestImage(width = 2400, height = 1800)
        val base = PhotoEditProject(
            sourceUriString = Uri.fromFile(file).toString(),
            sourceWidthPx = 2400,
            sourceHeightPx = 1800
        )

        // First render decodes once
        val frame1 = previewPipeline.renderInteractivePreview(base, applyCropQuad = false)
        assertThat(previewPipeline.sourceDecodeCount).isEqualTo(1)
        assertThat(previewPipeline.geometryComputeCount).isEqualTo(1)
        assertThat(previewPipeline.cpuEffectComputeCount).isEqualTo(0)
        // Preview must be downsampled to interactive budget (not full 2400px)
        assertThat(maxOf(frame1.width, frame1.height)).isAtMost(previewPipeline.adaptiveMaxPreviewDim)

        // GPU-only brightness + text layer change hits Stage 4 cache directly (0 new decodes, 0 geometry, 0 CPU passes)
        val gpuEdited = base.copy(
            adjustments = base.adjustments.copy(brightness = 0.35f, contrast = 1.25f),
            textLayers = listOf(TextAnnotationLayer(id = "t1", text = "Test", normalizedX = 0.5f, normalizedY = 0.5f))
        )
        val frame2 = previewPipeline.renderInteractivePreview(gpuEdited, applyCropQuad = false)
        assertThat(frame2.version).isEqualTo(frame1.version)
        assertThat(previewPipeline.sourceDecodeCount).isEqualTo(1)
        assertThat(previewPipeline.geometryComputeCount).isEqualTo(1)
        assertThat(previewPipeline.cpuEffectComputeCount).isEqualTo(0)

        // CPU sharpness adjustment reuses decoded source & geometry (still 1 decode, 1 geometry, 1 CPU pass)
        val sharpEdited = gpuEdited.copy(adjustments = gpuEdited.adjustments.copy(sharpness = 0.6f))
        val frame3 = previewPipeline.renderInteractivePreview(sharpEdited, applyCropQuad = false)
        assertThat(frame3.version).isGreaterThan(frame1.version)
        assertThat(previewPipeline.sourceDecodeCount).isEqualTo(1)
        assertThat(previewPipeline.geometryComputeCount).isEqualTo(1)
        assertThat(previewPipeline.cpuEffectComputeCount).isEqualTo(1)

        // 90-degree rotation reuses decoded source (still ONLY 1 disk decode!)
        val rotated = sharpEdited.copy(crop = sharpEdited.crop.copy(rotationDegrees = 90))
        val frame4 = previewPipeline.renderInteractivePreview(rotated, applyCropQuad = false)
        assertThat(previewPipeline.sourceDecodeCount).isEqualTo(1)
        assertThat(previewPipeline.geometryComputeCount).isEqualTo(2)
        assertThat(frame4.height).isGreaterThan(frame4.width)
    }

    @Test
    fun separatePipelines_previewIsDownsampled_whileFinalExportPreservesHighResolutionAndText() = runTest {
        val file = createHighResTestImage(width = 2000, height = 1500)
        val project = PhotoEditProject(
            sourceUriString = Uri.fromFile(file).toString(),
            sourceWidthPx = 2000,
            sourceHeightPx = 1500,
            adjustments = PhotoAdjustments(brightness = 0.1f, contrast = 1.15f),
            textLayers = listOf(
                TextAnnotationLayer(
                    id = "name",
                    text = "APPLICANT 2026",
                    normalizedX = 0.5f,
                    normalizedY = 0.85f,
                    fontSizeSp = 24f,
                    colorArgb = 0xFF000000L
                )
            ),
            dpiSettings = DpiDimensionSettings(
                dpi = 300,
                outputWidthPx = 2000,
                outputHeightPx = 1500
            )
        )

        val preview = previewPipeline.renderInteractivePreview(project, applyCropQuad = true)
        assertThat(maxOf(preview.width, preview.height)).isAtMost(previewPipeline.adaptiveMaxPreviewDim)

        val exportResult = exportEngine.exportProject(project) { _, _ -> }
        assertThat(exportResult.outputFile.exists()).isTrue()
        assertThat(exportResult.historyRecord.widthPx).isEqualTo(2000)
        assertThat(exportResult.historyRecord.heightPx).isEqualTo(1500)

        val exportedOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(exportResult.outputFile.absolutePath, exportedOpts)
        assertThat(exportedOpts.outWidth).isEqualTo(2000)
        assertThat(exportedOpts.outHeight).isEqualTo(1500)
    }

    @Test
    fun backgroundMaskCompositing_reusesPrecomputedMaskWithoutResegmenting() {
        val w = 40
        val h = 40
        val src = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.rgb(20, 40, 80))

        // Center 20x20 is foreground (1.0f), border is background (0.0f)
        val mask = FloatArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (x in 10 until 30 && y in 10 until 30) 1f else 0f
        }

        val warnings = mutableListOf<String>()
        val whiteBg = backgroundEngine.applyBackgroundWithMask(
            source = src,
            mask = mask,
            settings = BackgroundSettings(mode = EditorBackgroundMode.WHITE, edgeFeather = 0.2f),
            exportFormat = EditorExportFormat.JPEG,
            warnings = warnings
        )
        assertThat(whiteBg.getPixel(2, 2)).isEqualTo(Color.WHITE)
        assertThat(whiteBg.getPixel(20, 20)).isEqualTo(Color.rgb(20, 40, 80))

        val lightBlueBg = backgroundEngine.applyBackgroundWithMask(
            source = src,
            mask = mask,
            settings = BackgroundSettings(mode = EditorBackgroundMode.LIGHT_BLUE, edgeFeather = 0.2f),
            exportFormat = EditorExportFormat.JPEG,
            warnings = warnings
        )
        assertThat(lightBlueBg.getPixel(2, 2)).isEqualTo(0xFFD6EAF8.toInt())
        assertThat(lightBlueBg.getPixel(20, 20)).isEqualTo(Color.rgb(20, 40, 80))

        src.recycle()
        whiteBg.recycle()
        lightBlueBg.recycle()
    }
}
