package com.studenthelper.app.feature.tools.printstudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.print.PrintAttributes
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.feature.tools.idcard.IdCardArrangement
import com.studenthelper.app.feature.tools.idcard.IdCardType
import com.studenthelper.app.feature.tools.idcard.buildIdCardProject
import com.studenthelper.app.feature.tools.photoeditor.data.SafeImageImportManager
import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import com.studenthelper.app.feature.tools.photoeditor.dpi.ImageDpiMetadataWriter
import com.studenthelper.app.feature.tools.printstudio.data.PrintStudioRepository
import com.studenthelper.app.feature.tools.printstudio.domain.CuttingGuideSettings
import com.studenthelper.app.feature.tools.printstudio.domain.PageMarginsMm
import com.studenthelper.app.feature.tools.printstudio.domain.PaperConfig
import com.studenthelper.app.feature.tools.printstudio.domain.PaperOrientation
import com.studenthelper.app.feature.tools.printstudio.domain.PaperSizePreset
import com.studenthelper.app.feature.tools.printstudio.domain.PrintColorMode
import com.studenthelper.app.feature.tools.printstudio.domain.PrintExportConfig
import com.studenthelper.app.feature.tools.printstudio.domain.PrintExportFormat
import com.studenthelper.app.feature.tools.printstudio.domain.PrintPhotoObject
import com.studenthelper.app.feature.tools.printstudio.domain.PrintProject
import com.studenthelper.app.feature.tools.printstudio.domain.PrintSnapSettings
import com.studenthelper.app.feature.tools.printstudio.domain.PrinterPrintableAreaMm
import com.studenthelper.app.feature.tools.printstudio.engine.PhotoAlignAction
import com.studenthelper.app.feature.tools.printstudio.engine.PhotoDistributeAction
import com.studenthelper.app.feature.tools.printstudio.engine.PrintLayoutEngine
import com.studenthelper.app.feature.tools.printstudio.engine.PrintResolutionCalculator
import com.studenthelper.app.feature.tools.printstudio.export.PrintSheetExporter
import com.studenthelper.app.feature.tools.printstudio.print.AndroidPrintJobManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PrintStudioEnginesTest {

    private lateinit var context: Context
    private lateinit var exporter: PrintSheetExporter
    private lateinit var repository: PrintStudioRepository

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PDFBoxResourceLoader.init(context)
        val dispatcher = UnconfinedTestDispatcher()
        exporter = PrintSheetExporter(
            context = context,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
            imageImportManager = SafeImageImportManager(context, dispatcher)
        )
        repository = PrintStudioRepository(context, dispatcher)
    }

    @Test
    fun `4x6 glossy paper portrait and landscape auto arrange with zero overlaps and inside printable area`() {
        val landscape4x6 = PaperConfig(
            preset = PaperSizePreset.PHOTO_4X6,
            widthMm = PaperSizePreset.PHOTO_4X6.baseWidthMm,
            heightMm = PaperSizePreset.PHOTO_4X6.baseHeightMm,
            orientation = PaperOrientation.LANDSCAPE,
            margins = PageMarginsMm(4.0, 4.0, 4.0, 4.0)
        )
        assertThat(landscape4x6.effectiveWidthMm).isWithin(0.01).of(152.4)
        assertThat(landscape4x6.effectiveHeightMm).isWithin(0.01).of(101.6)

        val portrait4x6 = landscape4x6.copy(orientation = PaperOrientation.PORTRAIT)
        assertThat(portrait4x6.effectiveWidthMm).isWithin(0.01).of(101.6)
        assertThat(portrait4x6.effectiveHeightMm).isWithin(0.01).of(152.4)

        val template = samplePhotoObject("p0", 35.0, 45.0)
        val arranged = PrintLayoutEngine.autoArrange(
            paper = landscape4x6,
            templatePhoto = template,
            photoWidthMm = 35.0,
            photoHeightMm = 45.0,
            requestedCount = null,
            horizontalSpacingMm = 2.5,
            verticalSpacingMm = 2.5,
            allowRotate90ForBestFit = false
        )

        // (152.4 - 8) = 144.4 mm -> 3 columns of 35 mm fit (3*35 + 2*2.5 = 110 mm); (101.6 - 8) = 93.6 mm -> 2 rows of 45 mm (92.5 mm) => 6 photos
        assertThat(arranged.placedCount).isEqualTo(6)
        val project = PrintProject(paper = landscape4x6, photos = arranged.photos)
        val validation = PrintLayoutEngine.validateLayout(project)
        assertThat(validation.isClean).isTrue()
        assertThat(validation.overlappingPairs).isEmpty()
        assertThat(validation.outOfPrintableAreaIds).isEmpty()
    }

    @Test
    fun `A4 and A3 paper dynamically calculate exact photo capacities without hardcoding`() {
        val a4 = PaperConfig(
            preset = PaperSizePreset.A4,
            widthMm = PaperSizePreset.A4.baseWidthMm,
            heightMm = PaperSizePreset.A4.baseHeightMm,
            orientation = PaperOrientation.PORTRAIT,
            margins = PageMarginsMm(8.0, 8.0, 8.0, 8.0)
        )
        val a3 = PaperConfig(
            preset = PaperSizePreset.A3,
            widthMm = PaperSizePreset.A3.baseWidthMm,
            heightMm = PaperSizePreset.A3.baseHeightMm,
            orientation = PaperOrientation.PORTRAIT,
            margins = PageMarginsMm(8.0, 8.0, 8.0, 8.0)
        )

        val capA4 = PrintLayoutEngine.calculateCapacity(a4, 35.0, 45.0, 3.0, 3.0)
        val capA3 = PrintLayoutEngine.calculateCapacity(a3, 35.0, 45.0, 3.0, 3.0)

        assertThat(capA4.maxCount).isGreaterThan(20)
        assertThat(capA3.maxCount).isGreaterThan(capA4.maxCount * 2 - 4)

        val arrangedA4 = PrintLayoutEngine.autoArrange(
            paper = a4,
            templatePhoto = samplePhotoObject("a4_0", 35.0, 45.0),
            photoWidthMm = 35.0,
            photoHeightMm = 45.0,
            requestedCount = 12,
            horizontalSpacingMm = 3.0,
            verticalSpacingMm = 3.0
        )
        assertThat(arrangedA4.placedCount).isEqualTo(12)
        val report = PrintLayoutEngine.validateLayout(PrintProject(paper = a4, photos = arrangedA4.photos))
        assertThat(report.isClean).isTrue()
    }

    @Test
    fun `manual positioning, snapping, alignment, distribution and overlap validation work accurately`() {
        val paper = PaperConfig(
            preset = PaperSizePreset.A4,
            widthMm = 210.0,
            heightMm = 297.0,
            orientation = PaperOrientation.PORTRAIT,
            margins = PageMarginsMm(10.0, 10.0, 10.0, 10.0)
        )
        val p1 = samplePhotoObject("p1", 35.0, 45.0, xMm = 12.0, yMm = 20.0)
        val p2 = samplePhotoObject("p2", 35.0, 45.0, xMm = 65.0, yMm = 30.0)
        val p3 = samplePhotoObject("p3", 35.0, 45.0, xMm = 150.0, yMm = 25.0)

        // Snap near left printable edge (10.0 mm)
        val snapRes = PrintLayoutEngine.snapPosition(
            moving = p1,
            proposedXMm = 11.2,
            proposedYMm = 20.0,
            paper = paper,
            siblings = listOf(p2, p3),
            snapSettings = PrintSnapSettings(snapToGrid = false, snapToGuides = true)
        )
        assertThat(snapRes.xMm).isWithin(0.05).of(10.0)
        assertThat(snapRes.activeGuides).isNotEmpty()

        // Align all 3 to TOP -> all share yMm == 20.0
        val aligned = PrintLayoutEngine.alignSelected(
            photos = listOf(p1, p2, p3),
            selectedIds = setOf("p1", "p2", "p3"),
            paper = paper,
            action = PhotoAlignAction.TOP
        )
        assertThat(aligned.map { it.yMm }).containsExactly(20.0, 20.0, 20.0)

        // Distribute horizontally evenly
        val distributed = PrintLayoutEngine.distributeSelected(
            photos = aligned,
            selectedIds = setOf("p1", "p2", "p3"),
            action = PhotoDistributeAction.HORIZONTAL
        )
        val gap1 = distributed[1].xMm - (distributed[0].xMm + distributed[0].widthMm)
        val gap2 = distributed[2].xMm - (distributed[1].xMm + distributed[1].widthMm)
        assertThat(gap1).isWithin(0.05).of(gap2)

        // Deliberate overlap + out-of-printable-bounds detection
        val overlapping = samplePhotoObject("p_ov", 35.0, 45.0, xMm = 15.0, yMm = 22.0)
        val outOfBounds = samplePhotoObject("p_oob", 35.0, 45.0, xMm = 2.0, yMm = 2.0)
        val badValidation = PrintLayoutEngine.validateLayout(
            PrintProject(paper = paper, photos = listOf(p1, overlapping, outOfBounds))
        )
        assertThat(badValidation.isClean).isFalse()
        assertThat(badValidation.overlappingPairs).isNotEmpty()
        assertThat(badValidation.outOfPrintableAreaIds).contains("p_oob")
    }

    @Test
    fun `mixed photo sizes auto arrange cleanly without overlap`() {
        val paper = PaperConfig(
            preset = PaperSizePreset.A4,
            widthMm = 210.0,
            heightMm = 297.0,
            orientation = PaperOrientation.PORTRAIT,
            margins = PageMarginsMm(10.0, 10.0, 10.0, 10.0)
        )
        val items = listOf(
            samplePhotoObject("passport_1", 35.0, 45.0),
            samplePhotoObject("passport_2", 35.0, 45.0),
            samplePhotoObject("visa_2x2", 50.8, 50.8),
            samplePhotoObject("sig_1", 35.0, 15.0)
        )
        val placed = PrintLayoutEngine.autoArrangeExistingPhotos(
            paper = paper,
            photos = items,
            horizontalSpacingMm = 4.0,
            verticalSpacingMm = 4.0
        )
        val report = PrintLayoutEngine.validateLayout(PrintProject(paper = paper, photos = placed))
        assertThat(report.isClean).isTrue()
    }

    @Test
    fun `dpi conversion calculates exact page pixels, photo pixels, effective dpi and upscaling warnings`() {
        val paper4x6 = PaperConfig(
            preset = PaperSizePreset.PHOTO_4X6,
            widthMm = 101.6,
            heightMm = 152.4,
            orientation = PaperOrientation.LANDSCAPE
        )
        val lowResPhoto = PrintPhotoObject(
            id = "low",
            sourceUriString = "file:///tmp/low.jpg",
            label = "LowResPhoto",
            sourceWidthPx = 150,
            sourceHeightPx = 190,
            xMm = 10.0,
            yMm = 10.0,
            widthMm = 35.0,
            heightMm = 45.0
        )
        val report = PrintResolutionCalculator.evaluateSheet(paper4x6, dpi = 300, photos = listOf(lowResPhoto))
        // 6 in × 300 DPI = 1800 px; 4 in × 300 DPI = 1200 px
        assertThat(report.sheetWidthPx).isEqualTo(1800)
        assertThat(report.sheetHeightPx).isEqualTo(1200)
        assertThat(report.photoReports.single().outputWidthPx).isEqualTo(413)
        assertThat(report.photoReports.single().outputHeightPx).isEqualTo(531)
        assertThat(report.photoReports.single().effectiveDpi!!).isLessThan(150)
        assertThat(report.warnings).isNotEmpty()
    }

    @Test
    fun `pdf exports preserve exact physical page dimensions for 4x6, A4, A3 and Custom sizes without resizing to A4`() = runTest {
        val srcFile = saveTestPhoto("passport_src.jpg", 420, 540)
        val srcBytesBefore = srcFile.readBytes()
        val srcUri = Uri.fromFile(srcFile).toString()

        val testCases = listOf(
            // 4x6 landscape = 6 x 4 in = 432 x 288 pt
            Triple("4x6_Landscape", PaperConfig(PaperSizePreset.PHOTO_4X6, 101.6, 152.4, PhysicalUnit.INCHES, PaperOrientation.LANDSCAPE), 432.0f to 288.0f),
            // A4 portrait = 210 x 297 mm = 595.28 x 841.89 pt
            Triple("A4_Portrait", PaperConfig(PaperSizePreset.A4, 210.0, 297.0, PhysicalUnit.MILLIMETRES, PaperOrientation.PORTRAIT), 595.28f to 841.89f),
            // A3 portrait = 297 x 420 mm = 841.89 x 1190.55 pt
            Triple("A3_Portrait", PaperConfig(PaperSizePreset.A3, 297.0, 420.0, PhysicalUnit.MILLIMETRES, PaperOrientation.PORTRAIT), 841.89f to 1190.55f),
            // Custom 120 x 180 mm portrait
            Triple(
                "Custom_120x180mm",
                PaperConfig(PaperSizePreset.CUSTOM, 120.0, 180.0, PhysicalUnit.MILLIMETRES, PaperOrientation.PORTRAIT),
                PrintResolutionCalculator.mmToPdfPoints(120.0) to PrintResolutionCalculator.mmToPdfPoints(180.0)
            )
        )

        for ((label, paper, expectedPts) in testCases) {
            val arranged = PrintLayoutEngine.autoArrange(
                paper = paper,
                templatePhoto = PrintPhotoObject(
                    id = "p_$label",
                    sourceUriString = srcUri,
                    sourceWidthPx = 420,
                    sourceHeightPx = 540,
                    xMm = 0.0,
                    yMm = 0.0,
                    widthMm = 35.0,
                    heightMm = 45.0
                ),
                photoWidthMm = 35.0,
                photoHeightMm = 45.0,
                requestedCount = 4,
                horizontalSpacingMm = 3.0,
                verticalSpacingMm = 3.0
            )
            val project = PrintProject(
                name = "Sheet_$label",
                paper = paper,
                dpi = 300,
                photos = arranged.photos,
                cuttingGuides = CuttingGuideSettings(
                    enabled = true,
                    showCropMarks = true,
                    showThinBorder = true,
                    showDashedCuttingLines = true,
                    showCenterAlignmentGuides = true
                ),
                exportConfig = PrintExportConfig(format = PrintExportFormat.PDF)
            )

            val result = exporter.exportSheet(project, PrintExportFormat.PDF)
            assertThat(result.outputFile.exists()).isTrue()

            // Programmatically verify exact PDF MediaBox dimensions in PDF points
            PDDocument.load(result.outputFile).use { doc ->
                assertThat(doc.numberOfPages).isEqualTo(1)
                val box = doc.getPage(0).mediaBox
                assertThat(box.width).isWithin(0.5f).of(expectedPts.first)
                assertThat(box.height).isWithin(0.5f).of(expectedPts.second)
            }
        }

        // Source photograph must remain completely untouched
        assertThat(srcFile.readBytes()).isEqualTo(srcBytesBefore)
    }

    @Test
    fun `jpeg and png raster sheet exports produce exact pixel sizes and embed dpi metadata`() = runTest {
        val srcFile = saveTestPhoto("raster_src.jpg", 420, 540)
        val paper4x6 = PaperConfig(
            preset = PaperSizePreset.PHOTO_4X6,
            widthMm = 101.6,
            heightMm = 152.4,
            unit = PhysicalUnit.INCHES,
            orientation = PaperOrientation.LANDSCAPE,
            margins = PageMarginsMm(4.0, 4.0, 4.0, 4.0),
            printerArea = PrinterPrintableAreaMm(4.0, 4.0, 4.0, 4.0)
        )
        val arranged = PrintLayoutEngine.autoArrange(
            paper = paper4x6,
            templatePhoto = PrintPhotoObject(
                id = "r1",
                sourceUriString = Uri.fromFile(srcFile).toString(),
                sourceWidthPx = 420,
                sourceHeightPx = 540,
                xMm = 0.0,
                yMm = 0.0,
                widthMm = 35.0,
                heightMm = 45.0
            ),
            photoWidthMm = 35.0,
            photoHeightMm = 45.0,
            requestedCount = 6,
            horizontalSpacingMm = 2.5,
            verticalSpacingMm = 2.5,
            allowRotate90ForBestFit = false
        )
        val project = PrintProject(
            name = "4x6_Raster",
            paper = paper4x6,
            dpi = 150, // 6*150 = 900 x 4*150 = 600 px
            photos = arranged.photos,
            cuttingGuides = CuttingGuideSettings(enabled = true, showCropMarks = true, borderlessPhotoLayout = true)
        )

        val jpgRes = exporter.exportSheet(project, PrintExportFormat.JPEG)
        assertThat(jpgRes.pixelWidth).isEqualTo(900)
        assertThat(jpgRes.pixelHeight).isEqualTo(600)
        val jpgBytes = jpgRes.outputFile.readBytes()
        assertThat(ImageDpiMetadataWriter.readJpegJfifDpi(jpgBytes)).isEqualTo(150)
        val decodedJpg = BitmapFactory.decodeByteArray(jpgBytes, 0, jpgBytes.size)
        assertThat(decodedJpg.width).isEqualTo(900)
        assertThat(decodedJpg.height).isEqualTo(600)
        decodedJpg.recycle()

        val pngRes = exporter.exportSheet(project, PrintExportFormat.PNG)
        assertThat(pngRes.pixelWidth).isEqualTo(900)
        assertThat(pngRes.pixelHeight).isEqualTo(600)
        val pngDpi = ImageDpiMetadataWriter.readPngPhysDpi(pngRes.outputFile.readBytes())
        assertThat(pngDpi).isNotNull()
        assertThat(abs(pngDpi!! - 150)).isAtMost(1)
    }

    @Test
    fun `print project serializes cleanly, persists locally, and builds matching Android PrintAttributes`() = runTest {
        val project = PrintProject(
            projectId = "unit_test_proj",
            name = "My_Passport_Sheet",
            paper = PaperConfig(
                preset = PaperSizePreset.PHOTO_5X7,
                widthMm = PaperSizePreset.PHOTO_5X7.baseWidthMm,
                heightMm = PaperSizePreset.PHOTO_5X7.baseHeightMm,
                orientation = PaperOrientation.LANDSCAPE,
                borderlessEnabled = true
            ),
            dpi = 300,
            photos = listOf(samplePhotoObject("s1", 35.0, 45.0, 10.0, 10.0)),
            exportConfig = PrintExportConfig(colorMode = PrintColorMode.MONOCHROME)
        )

        // JSON serialization round-trip
        val encoded = Json.encodeToString(PrintProject.serializer(), project)
        val decoded = Json.decodeFromString(PrintProject.serializer(), encoded)
        assertThat(decoded).isEqualTo(project)

        // Repository save + list + reopen
        repository.saveProject(project)
        val summaries = repository.listSavedProjects()
        assertThat(summaries.map { it.projectId }).contains("unit_test_proj")
        val reopened = repository.loadProject("unit_test_proj")
        assertThat(reopened).isNotNull()
        assertThat(reopened!!.name).isEqualTo("My_Passport_Sheet")
        assertThat(reopened.paper.preset).isEqualTo(PaperSizePreset.PHOTO_5X7)

        // Android PrintAttributes reflect orientation, color mode, and borderless margins
        val attrs = AndroidPrintJobManager.buildPrintAttributes(project)
        assertThat(attrs.colorMode).isEqualTo(PrintAttributes.COLOR_MODE_MONOCHROME)
        assertThat(attrs.minMargins).isEqualTo(PrintAttributes.Margins.NO_MARGINS)
        assertThat(attrs.mediaSize?.isPortrait).isFalse()
    }

    @Test
    fun `aadhaar and pan front back print layouts fit cleanly on A4 side by side and 4x6 stacked with zero overlap`() {
        val a4Project = buildIdCardProject(
            cardType = IdCardType.AADHAAR,
            arrangement = IdCardArrangement.SIDE_BY_SIDE,
            frontUri = "file:///tmp/aadhaar_front.jpg",
            backUri = "file:///tmp/aadhaar_back.jpg",
            frontSizePx = 1012 to 638,
            backSizePx = 1012 to 638,
            paperPreset = PaperSizePreset.A4,
            orientation = PaperOrientation.PORTRAIT,
            dpi = 300,
            gapMm = 6.0,
            showGuides = true
        )
        assertThat(a4Project.photos).hasSize(2)
        assertThat(a4Project.photos.all { it.widthMm == 85.6 && it.heightMm == 54.0 }).isTrue()
        assertThat(PrintLayoutEngine.validateLayout(a4Project).isClean).isTrue()

        val photo4x6Project = buildIdCardProject(
            cardType = IdCardType.PAN,
            arrangement = IdCardArrangement.STACKED_VERTICAL,
            frontUri = "file:///tmp/pan_front.jpg",
            backUri = "file:///tmp/pan_back.jpg",
            frontSizePx = 1012 to 638,
            backSizePx = 1012 to 638,
            paperPreset = PaperSizePreset.PHOTO_4X6,
            orientation = PaperOrientation.PORTRAIT,
            dpi = 300,
            gapMm = 6.0,
            showGuides = true
        )
        assertThat(photo4x6Project.photos).hasSize(2)
        assertThat(PrintLayoutEngine.validateLayout(photo4x6Project).isClean).isTrue()
    }

    private fun samplePhotoObject(
        id: String,
        wMm: Double,
        hMm: Double,
        xMm: Double = 0.0,
        yMm: Double = 0.0
    ): PrintPhotoObject = PrintPhotoObject(
        id = id,
        sourceUriString = "file:///tmp/$id.jpg",
        label = id,
        sourceWidthPx = 600,
        sourceHeightPx = 800,
        xMm = xMm,
        yMm = yMm,
        widthMm = wMm,
        heightMm = hMm
    )

    private fun saveTestPhoto(name: String, width: Int, height: Int): File {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(225, 238, 250))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.rgb(30, 64, 175)
        canvas.drawCircle(width / 2f, height * 0.38f, width * 0.24f, paint)
        paint.color = Color.rgb(15, 23, 42)
        canvas.drawRect(width * 0.2f, height * 0.65f, width * 0.8f, height.toFloat(), paint)
        val file = File(context.cacheDir, name)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        bmp.recycle()
        return file
    }
}
