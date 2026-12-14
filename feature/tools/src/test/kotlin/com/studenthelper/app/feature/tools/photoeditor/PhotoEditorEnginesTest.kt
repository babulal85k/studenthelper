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
import com.studenthelper.app.feature.tools.photoeditor.crop.CropAndBoundaryEngine
import com.studenthelper.app.feature.tools.photoeditor.crop.QuadCorner
import com.studenthelper.app.feature.tools.photoeditor.data.SafeImageImportManager
import com.studenthelper.app.feature.tools.photoeditor.domain.BackgroundSettings
import com.studenthelper.app.feature.tools.photoeditor.domain.BrushStrokeMode
import com.studenthelper.app.feature.tools.photoeditor.domain.CompressionExportSettings
import com.studenthelper.app.feature.tools.photoeditor.domain.CropAspectPreset
import com.studenthelper.app.feature.tools.photoeditor.domain.CropTransformSpec
import com.studenthelper.app.feature.tools.photoeditor.domain.DpiDimensionSettings
import com.studenthelper.app.feature.tools.photoeditor.domain.DpiOperationMode
import com.studenthelper.app.feature.tools.photoeditor.domain.EditHistoryStack
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorBackgroundMode
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorBrushStroke
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorExportFormat
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorFilterPreset
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorPoint
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorTextFont
import com.studenthelper.app.feature.tools.photoeditor.domain.PdfPageSizeOption
import com.studenthelper.app.feature.tools.photoeditor.domain.PerspectiveQuad
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoAdjustments
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoEditProject
import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import com.studenthelper.app.feature.tools.photoeditor.domain.TargetSizeUnit
import com.studenthelper.app.feature.tools.photoeditor.domain.TextAnnotationLayer
import com.studenthelper.app.feature.tools.photoeditor.dpi.DpiDimensionCalculator
import com.studenthelper.app.feature.tools.photoeditor.dpi.ImageDpiMetadataWriter
import com.studenthelper.app.feature.tools.photoeditor.export.FileSizeOptimizer
import com.studenthelper.app.feature.tools.photoeditor.export.PhotoEditorExportEngine
import com.studenthelper.app.feature.tools.photoeditor.filters.PhotoAdjustmentEngine
import com.studenthelper.app.feature.tools.photoeditor.perspective.PerspectiveTransformEngine
import com.studenthelper.app.feature.tools.photoeditor.presets.ExamPhotoPresetDefaults
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PhotoEditorEnginesTest {

    private lateinit var context: Context
    private lateinit var backgroundEngine: BackgroundAndOverlayEngine
    private lateinit var exportEngine: PhotoEditorExportEngine

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PDFBoxResourceLoader.init(context)
        backgroundEngine = BackgroundAndOverlayEngine()
        val dispatcher = UnconfinedTestDispatcher()
        exportEngine = PhotoEditorExportEngine(
            context = context,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
            backgroundAndOverlayEngine = backgroundEngine,
            imageImportManager = SafeImageImportManager(context, dispatcher)
        )
    }

    // 1. DPI calculation
    @Test
    fun `dpi presets and inch to pixel calculation are exact`() {
        assertThat(DpiDimensionCalculator.DPI_PRESETS).containsExactly(72, 96, 150, 200, 300, 600).inOrder()

        // 2x2 inches at 300 DPI = 600x600 px
        assertThat(DpiDimensionCalculator.physicalToPixels(2.0, PhysicalUnit.INCHES, 300)).isEqualTo(600)
        // 8.5x11 inches at 150 DPI = 1275x1650 px
        assertThat(DpiDimensionCalculator.physicalToPixels(8.5, PhysicalUnit.INCHES, 150)).isEqualTo(1275)
        assertThat(DpiDimensionCalculator.physicalToPixels(11.0, PhysicalUnit.INCHES, 150)).isEqualTo(1650)
        // Custom DPI 240: 1.5 in -> 360 px
        assertThat(DpiDimensionCalculator.physicalToPixels(1.5, PhysicalUnit.INCHES, 240)).isEqualTo(360)

        // Inverse: pixels to inches
        assertThat(DpiDimensionCalculator.pixelsToPhysical(600, 300, PhysicalUnit.INCHES)).isWithin(0.001).of(2.0)
    }

    // 2. Millimetre-to-pixel and centimetre-to-pixel conversion
    @Test
    fun `millimetre and centimetre to pixel conversion uses 25_4 mm per inch`() {
        // Passport photo 35x45 mm @ 300 DPI -> round(35/25.4*300)=413, round(45/25.4*300)=531
        assertThat(DpiDimensionCalculator.physicalToPixels(35.0, PhysicalUnit.MILLIMETRES, 300)).isEqualTo(413)
        assertThat(DpiDimensionCalculator.physicalToPixels(45.0, PhysicalUnit.MILLIMETRES, 300)).isEqualTo(531)

        // Signature 35x15 mm @ 200 DPI -> round(35/25.4*200)=276, round(15/25.4*200)=118
        assertThat(DpiDimensionCalculator.physicalToPixels(35.0, PhysicalUnit.MILLIMETRES, 200)).isEqualTo(276)
        assertThat(DpiDimensionCalculator.physicalToPixels(15.0, PhysicalUnit.MILLIMETRES, 200)).isEqualTo(118)

        // Centimetres: 3.5 cm == 35 mm
        assertThat(DpiDimensionCalculator.physicalToPixels(3.5, PhysicalUnit.CENTIMETRES, 300)).isEqualTo(413)
        assertThat(DpiDimensionCalculator.convertUnit(35.0, PhysicalUnit.MILLIMETRES, PhysicalUnit.CENTIMETRES))
            .isWithin(0.001).of(3.5)
    }

    // 3. Aspect-ratio preservation (locked vs unlocked)
    @Test
    fun `aspect ratio lock preserves ratio on width and pixel changes, unlock permits independent edits`() {
        val base = DpiDimensionSettings(
            dpi = 300,
            unit = PhysicalUnit.MILLIMETRES,
            physicalWidth = 35.0,
            physicalHeight = 45.0,
            outputWidthPx = 413,
            outputHeightPx = 531,
            lockAspectRatio = true,
            operationMode = DpiOperationMode.RESAMPLE_PIXELS,
            useCustomOutputSize = true
        )

        val doubledPhysical = DpiDimensionCalculator.updateSettingsFromPhysicalWidth(base, 70.0)
        assertThat(doubledPhysical.physicalWidth).isWithin(0.01).of(70.0)
        assertThat(doubledPhysical.physicalHeight).isWithin(0.01).of(90.0)
        assertThat(doubledPhysical.outputWidthPx).isEqualTo(827)
        assertThat(doubledPhysical.outputHeightPx).isEqualTo(1063)

        val unlocked = base.copy(lockAspectRatio = false)
        val independentPx = DpiDimensionCalculator.updateSettingsFromPixels(unlocked, newWidthPx = 500, newHeightPx = null)
        assertThat(independentPx.outputWidthPx).isEqualTo(500)
        assertThat(independentPx.outputHeightPx).isEqualTo(531)

        // Crop aspect preset quad respects 35:45 aspect ratio on a 1000x1000 image
        val quad = CropAndBoundaryEngine.buildQuadForAspectPreset(
            preset = CropAspectPreset.PASSPORT_35X45,
            imageWidth = 1000,
            imageHeight = 1000
        )
        val quadWidth = quad.topRight.x - quad.topLeft.x
        val quadHeight = quad.bottomLeft.y - quad.topLeft.y
        assertThat(quadWidth / quadHeight).isWithin(0.01f).of(35f / 45f)

        // Dragging a corner with locked ratio preserves convex aspect-locked rectangle
        val dragged = CropAndBoundaryEngine.updateQuadCorner(
            quad = quad,
            corner = QuadCorner.BOTTOM_RIGHT,
            newPoint = EditorPoint(0.75f, 0.80f),
            lockedAspectRatio = 35f / 45f,
            imageWidth = 1000,
            imageHeight = 1000
        )
        val newW = dragged.topRight.x - dragged.topLeft.x
        val newH = dragged.bottomLeft.y - dragged.topLeft.y
        assertThat(newW / newH).isWithin(0.02f).of(35f / 45f)
    }

    // 4. Crop coordinate mapping (canvas <-> normalized image coordinates)
    @Test
    fun `canvas to normalized image point round trips accurately under letterboxing, zoom, and pan`() {
        val canvasW = 1080f
        val canvasH = 1440f
        val imageW = 1600
        val imageH = 900
        val zoom = 1.75f
        val panX = 48f
        val panY = -36f

        val samples = listOf(
            EditorPoint(0.0f, 0.0f),
            EditorPoint(0.25f, 0.33f),
            EditorPoint(0.5f, 0.5f),
            EditorPoint(0.85f, 0.72f),
            EditorPoint(1.0f, 1.0f)
        )

        samples.forEach { expected ->
            val (cx, cy) = CropAndBoundaryEngine.normalizedImagePointToCanvas(
                point = expected,
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                imageWidth = imageW,
                imageHeight = imageH,
                zoomScale = zoom,
                panOffsetX = panX,
                panOffsetY = panY
            )
            val roundTrip = CropAndBoundaryEngine.canvasToNormalizedImagePoint(
                touchX = cx,
                touchY = cy,
                canvasWidth = canvasW,
                canvasHeight = canvasH,
                imageWidth = imageW,
                imageHeight = imageH,
                zoomScale = zoom,
                panOffsetX = panX,
                panOffsetY = panY
            )
            assertThat(roundTrip.x).isWithin(0.002f).of(expected.x)
            assertThat(roundTrip.y).isWithin(0.002f).of(expected.y)
        }
    }

    // 5. Smart boundary detection & Perspective transformation
    @Test
    fun `boundary detector finds high contrast document rectangle and perspective warp extracts clean output`() {
        val gridW = 120
        val gridH = 160
        val luma = IntArray(gridW * gridH) { 25 } // dark desk background
        for (y in 24 until 136) {
            for (x in 18 until 102) {
                luma[y * gridW + x] = 240 // bright white document page
            }
        }
        val detected = CropAndBoundaryEngine.detectQuadFromLuminanceGrid(luma, gridW, gridH)
        assertThat(detected.detectedAutomatic).isTrue()
        assertThat(detected.confidence).isGreaterThan(0.2f)
        assertThat(detected.quad.topLeft.x).isWithin(0.08f).of(18f / gridW)
        assertThat(detected.quad.topLeft.y).isWithin(0.08f).of(24f / gridH)
        assertThat(detected.quad.bottomRight.x).isWithin(0.08f).of(102f / gridW)
        assertThat(detected.quad.bottomRight.y).isWithin(0.08f).of(136f / gridH)

        val src = createTestPhotoBitmap(400, 300)
        val skewedQuad = PerspectiveQuad(
            topLeft = EditorPoint(0.15f, 0.10f),
            topRight = EditorPoint(0.88f, 0.14f),
            bottomRight = EditorPoint(0.92f, 0.90f),
            bottomLeft = EditorPoint(0.10f, 0.86f)
        )
        val warped = PerspectiveTransformEngine.warpPerspective(src, skewedQuad)
        assertThat(warped.width).isAtLeast(280)
        assertThat(warped.height).isAtLeast(220)
        src.recycle()
        warped.recycle()
    }

    // 6. Rotation, Flip, and Straighten
    @Test
    fun `rotation 90 degrees swaps dimensions and straighten computes positive inscribed rectangle`() {
        val src = createTestPhotoBitmap(300, 200)
        val rot90 = PerspectiveTransformEngine.applyOrientationAndFlip(
            source = src,
            rotationDegrees = 90,
            flipHorizontal = true,
            flipVertical = false
        )
        assertThat(rot90.width).isEqualTo(200)
        assertThat(rot90.height).isEqualTo(300)

        val (inscribedW, inscribedH) = PerspectiveTransformEngine.computeInscribedRectDimensions(
            width = 300,
            height = 200,
            angleDegrees = 10f
        )
        assertThat(inscribedW).isLessThan(300)
        assertThat(inscribedH).isLessThan(200)
        assertThat(inscribedW).isGreaterThan(200)
        assertThat(inscribedH).isGreaterThan(120)

        val straightened = PerspectiveTransformEngine.applyStraighten(src, 8f)
        assertThat(straightened.width).isGreaterThan(150)
        assertThat(straightened.height).isGreaterThan(100)

        src.recycle()
        rot90.recycle()
        straightened.recycle()
    }

    // 7. Image resampling vs Metadata-only DPI change
    @Test
    fun `metadata only preserves pixels while resample computes target dimensions and flags upscaling`() {
        val metaOnly = DpiDimensionSettings(
            dpi = 600,
            unit = PhysicalUnit.MILLIMETRES,
            operationMode = DpiOperationMode.METADATA_ONLY
        )
        val metaSummary = DpiDimensionCalculator.evaluateOutputMetrics(
            sourceWidthPx = 400,
            sourceHeightPx = 500,
            settings = metaOnly
        )
        assertThat(metaSummary.finalWidthPx).isEqualTo(400)
        assertThat(metaSummary.finalHeightPx).isEqualTo(500)
        assertThat(metaSummary.isUpscaling).isFalse()
        assertThat(metaSummary.metadataNote).contains("without changing actual pixel count")

        val upscaled = DpiDimensionSettings(
            dpi = 600,
            unit = PhysicalUnit.MILLIMETRES,
            physicalWidth = 35.0,
            physicalHeight = 45.0,
            outputWidthPx = 827,
            outputHeightPx = 1063,
            operationMode = DpiOperationMode.RESAMPLE_PIXELS,
            useCustomOutputSize = true
        )
        val resampleSummary = DpiDimensionCalculator.evaluateOutputMetrics(
            sourceWidthPx = 300,
            sourceHeightPx = 400,
            settings = upscaled
        )
        assertThat(resampleSummary.finalWidthPx).isEqualTo(827)
        assertThat(resampleSummary.finalHeightPx).isEqualTo(1063)
        assertThat(resampleSummary.isUpscaling).isTrue()
        assertThat(resampleSummary.upscaleWarning).isNotNull()
    }

    // 8. Metadata preservation (JPEG JFIF APP0 & PNG pHYs DPI)
    @Test
    fun `jpeg jfif and png phys dpi metadata are embedded and read back accurately`() {
        val bmp = createTestPhotoBitmap(160, 200)

        val jpegOut = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, jpegOut)
        val rawJpeg = jpegOut.toByteArray()

        val jpeg300 = ImageDpiMetadataWriter.embedDpiMetadata(rawJpeg, EditorExportFormat.JPEG, 300)
        assertThat(ImageDpiMetadataWriter.readJpegJfifDpi(jpeg300)).isEqualTo(300)
        // Decodes cleanly as a valid JPEG image
        val decodedJpeg = BitmapFactory.decodeByteArray(jpeg300, 0, jpeg300.size)
        assertThat(decodedJpeg).isNotNull()
        assertThat(decodedJpeg.width).isEqualTo(160)
        decodedJpeg.recycle()

        val pngOut = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, pngOut)
        val rawPng = pngOut.toByteArray()

        val png600 = ImageDpiMetadataWriter.embedDpiMetadata(rawPng, EditorExportFormat.PNG, 600)
        val readPngDpi = ImageDpiMetadataWriter.readPngPhysDpi(png600)
        assertThat(readPngDpi).isNotNull()
        assertThat(abs(readPngDpi!! - 600)).isAtMost(1)
        val decodedPng = BitmapFactory.decodeByteArray(png600, 0, png600.size)
        assertThat(decodedPng).isNotNull()
        assertThat(decodedPng.width).isEqualTo(160)
        decodedPng.recycle()

        bmp.recycle()
    }

    // 9. Compression and target file-size validation
    @Test
    fun `file size optimizer hits realistic jpeg target, warns on impossible targets and lossless png`() {
        val bmp = createTestPhotoBitmap(480, 600)

        // Realistic target: 40 KB JPEG
        val metResult = FileSizeOptimizer.compressAndOptimize(
            bitmap = bmp,
            settings = CompressionExportSettings(
                format = EditorExportFormat.JPEG,
                jpegQuality = 95,
                targetFileSizeEnabled = true,
                targetSizeValue = 40.0,
                targetSizeUnit = TargetSizeUnit.KB
            ),
            dpi = 300
        )
        assertThat(metResult.metTargetSize).isTrue()
        assertThat(metResult.bytes.size).isAtMost(40 * 1024)
        assertThat(ImageDpiMetadataWriter.readJpegJfifDpi(metResult.bytes)).isEqualTo(300)

        // Impossible ultra-tiny target (1 KB) on 480x600 without aggressive downscale
        val impossibleResult = FileSizeOptimizer.compressAndOptimize(
            bitmap = bmp,
            settings = CompressionExportSettings(
                format = EditorExportFormat.JPEG,
                jpegQuality = 90,
                targetFileSizeEnabled = true,
                targetSizeValue = 1.0,
                targetSizeUnit = TargetSizeUnit.KB
            ),
            dpi = 300
        )
        assertThat(impossibleResult.metTargetSize).isFalse()
        assertThat(impossibleResult.warnings).isNotEmpty()

        // PNG lossless warning when target file size is enabled and exceeded
        val pngTooSmall = FileSizeOptimizer.compressAndOptimize(
            bitmap = bmp,
            settings = CompressionExportSettings(
                format = EditorExportFormat.PNG,
                targetFileSizeEnabled = true,
                targetSizeValue = 1.0,
                targetSizeUnit = TargetSizeUnit.KB
            ),
            dpi = 300
        )
        assertThat(pngTooSmall.metTargetSize).isFalse()
        assertThat(pngTooSmall.warnings.joinToString()).contains("lossless")

        bmp.recycle()
    }

    // 10. Non-destructive adjustments, text/brush overlays, presets, serialization & undo/redo
    @Test
    fun `adjustments, overlays, presets, undo redo and project json serialization work cleanly`() {
        val bmp = createTestPhotoBitmap(200, 200)
        val adjusted = PhotoAdjustmentEngine.applyAdjustments(
            source = bmp,
            adjustments = PhotoAdjustments(
                brightness = 0.1f,
                contrast = 1.2f,
                saturation = 0.8f,
                sharpness = 0.3f,
                filterPreset = EditorFilterPreset.DOCUMENT_CLEAN
            )
        )
        assertThat(adjusted.width).isEqualTo(200)
        assertThat(adjusted.height).isEqualTo(200)

        val brushed = backgroundEngine.applyBrushStrokes(
            current = adjusted,
            originalSubject = bmp,
            strokes = listOf(
                EditorBrushStroke(
                    id = "s1",
                    mode = BrushStrokeMode.ERASE_TO_BACKGROUND,
                    radiusNormalized = 0.04f,
                    points = listOf(EditorPoint(0.2f, 0.2f), EditorPoint(0.5f, 0.5f))
                )
            ),
            backgroundSettings = BackgroundSettings(mode = EditorBackgroundMode.WHITE),
            exportFormat = EditorExportFormat.JPEG
        )
        val withText = backgroundEngine.renderTextLayers(
            source = brushed,
            layers = listOf(
                TextAnnotationLayer(
                    id = "t1",
                    text = "01-01-2026",
                    font = EditorTextFont.BOLD_SANS
                )
            )
        )
        assertThat(withText.width).isEqualTo(200)
        assertThat(withText.height).isEqualTo(200)

        // Configurable example presets exist & carry official disclaimer
        assertThat(ExamPhotoPresetDefaults.configurableExamples.size).isAtLeast(7)
        assertThat(ExamPhotoPresetDefaults.OFFICIAL_NOTICE_DISCLAIMER).contains("application form")

        // Project JSON round-trip
        val project = PhotoEditProject(
            displayName = "Passport_Check",
            sourceUriString = "file:///tmp/sample.jpg",
            sourceWidthPx = 400,
            sourceHeightPx = 500,
            crop = CropTransformSpec(rotationDegrees = 90),
            dpiSettings = DpiDimensionSettings(dpi = 300, operationMode = DpiOperationMode.RESAMPLE_PIXELS)
        )
        val json = Json.encodeToString(project)
        val decoded = Json.decodeFromString<PhotoEditProject>(json)
        assertThat(decoded).isEqualTo(project)

        // Undo / Redo stack
        val stack = EditHistoryStack(project)
        val edited = project.copy(displayName = "Edited_v2")
        stack.commit(edited)
        assertThat(stack.canUndo).isTrue()
        assertThat(stack.current.displayName).isEqualTo("Edited_v2")
        val undone = stack.undo()
        assertThat(undone?.displayName).isEqualTo("Passport_Check")
        assertThat(stack.canRedo).isTrue()
        assertThat(stack.redo()?.displayName).isEqualTo("Edited_v2")

        bmp.recycle()
        adjusted.recycle()
        brushed.recycle()
        withText.recycle()
    }

    // 11. Export correctness (JPEG, PNG, Multi-page PDF) without modifying original
    @Test
    fun `exportProject creates resampled jpeg with embedded dpi and multipage pdf while keeping source intact`() = runTest {
        val source1 = saveBitmapToFile("orig_photo_1.jpg", createTestPhotoBitmap(600, 800))
        val source2 = saveBitmapToFile("orig_photo_2.jpg", createTestPhotoBitmap(500, 700))
        val originalBytes1 = source1.readBytes()

        // Resampled Passport JPEG export @ 300 DPI (35x45 mm -> 413x531 px)
        val jpegProject = PhotoEditProject(
            displayName = "Passport_Final",
            sourceUriString = Uri.fromFile(source1).toString(),
            sourceWidthPx = 600,
            sourceHeightPx = 800,
            dpiSettings = DpiDimensionSettings(
                dpi = 300,
                unit = PhysicalUnit.MILLIMETRES,
                physicalWidth = 35.0,
                physicalHeight = 45.0,
                outputWidthPx = 413,
                outputHeightPx = 531,
                operationMode = DpiOperationMode.RESAMPLE_PIXELS,
                useCustomOutputSize = true
            ),
            exportSettings = CompressionExportSettings(
                format = EditorExportFormat.JPEG,
                jpegQuality = 90,
                targetFileSizeEnabled = true,
                targetSizeValue = 50.0,
                targetSizeUnit = TargetSizeUnit.KB
            )
        )

        val jpegResult = exportEngine.exportProject(jpegProject)
        assertThat(source1.readBytes()).isEqualTo(originalBytes1)
        assertThat(jpegResult.outputFile.exists()).isTrue()
        assertThat(jpegResult.outputFile.absolutePath).isNotEqualTo(source1.absolutePath)
        assertThat(jpegResult.historyRecord.widthPx).isEqualTo(413)
        assertThat(jpegResult.historyRecord.heightPx).isEqualTo(531)
        assertThat(jpegResult.historyRecord.dpi).isEqualTo(300)
        assertThat(ImageDpiMetadataWriter.readJpegJfifDpi(jpegResult.outputFile.readBytes())).isEqualTo(300)

        // Multi-page PDF export (primary edited image + additional image)
        val pdfProject = jpegProject.copy(
            displayName = "Combined_Application_Doc",
            exportSettings = CompressionExportSettings(
                format = EditorExportFormat.PDF,
                pdfPageSize = PdfPageSizeOption.A4,
                pdfMarginMm = 12f,
                additionalPdfImageUris = listOf(Uri.fromFile(source2).toString())
            )
        )
        val pdfResult = exportEngine.exportProject(pdfProject)
        assertThat(pdfResult.outputFile.exists()).isTrue()
        assertThat(pdfResult.outputFile.extension).isEqualTo("pdf")
        PDDocument.load(pdfResult.outputFile).use { doc ->
            assertThat(doc.numberOfPages).isEqualTo(2)
        }
    }

    // 12. Large image memory handling
    @Test
    fun `computePowerOfTwoSampleSize prevents OOM on ultra high resolution camera photos`() {
        // 12000x9000 (108 MP camera photo) targeting max 3072 px
        val sample108Mp = PhotoEditorExportEngine.computePowerOfTwoSampleSize(
            srcW = 12000,
            srcH = 9000,
            maxDim = 3072
        )
        assertThat(sample108Mp).isEqualTo(2)
        assertThat(12000 / sample108Mp).isAtMost(3072 * 2)

        // 16000x12000 targeting max 2000 px
        val sampleHuge = PhotoEditorExportEngine.computePowerOfTwoSampleSize(
            srcW = 16000,
            srcH = 12000,
            maxDim = 2000
        )
        assertThat(sampleHuge).isEqualTo(4)

        // 4000x3000 targeting 1280 px preview
        val previewSample = PhotoEditorExportEngine.computePowerOfTwoSampleSize(
            srcW = 4000,
            srcH = 3000,
            maxDim = 1280
        )
        assertThat(previewSample).isEqualTo(2)

        // Small image 600x800 targeting 3072 px needs no downsampling
        val smallSample = PhotoEditorExportEngine.computePowerOfTwoSampleSize(
            srcW = 600,
            srcH = 800,
            maxDim = 3072
        )
        assertThat(smallSample).isEqualTo(1)
    }

    private fun createTestPhotoBitmap(width: Int, height: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(235, 240, 248))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 8) {
            paint.color = Color.rgb((i * 31) % 255, (90 + i * 23) % 255, (180 - i * 17).coerceAtLeast(20))
            canvas.drawRect(
                width * 0.1f + i * 12f,
                height * 0.1f + i * 15f,
                width * 0.9f - i * 8f,
                height * 0.9f - i * 10f,
                paint
            )
        }
        return bmp
    }

    private fun saveBitmapToFile(name: String, bitmap: Bitmap): File {
        val file = File(context.cacheDir, name)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        bitmap.recycle()
        return file
    }
}
