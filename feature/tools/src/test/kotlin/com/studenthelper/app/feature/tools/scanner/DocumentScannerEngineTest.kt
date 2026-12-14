package com.studenthelper.app.feature.tools.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.FileOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DocumentScannerEngineTest {

    private lateinit var context: Context
    private lateinit var engine: DocumentScannerEngine

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        engine = DocumentScannerEngine(context, UnconfinedTestDispatcher())
        PDFBoxResourceLoader.init(context)
    }

    @Test
    fun `QuadStabilityTracker triggers auto-capture only after required steady frames`() {
        val tracker = QuadStabilityTracker(requiredStableFrames = 3, maxCornerDelta = 0.05f)
        val quad = DocumentQuad()

        assertThat(tracker.record(quad)).isFalse()
        assertThat(tracker.record(quad)).isFalse()
        assertThat(tracker.record(quad)).isTrue()

        assertThat(tracker.record(null)).isFalse()
        assertThat(tracker.record(quad)).isFalse()
    }

    @Test
    fun `DocumentEdgeAnalyzer detects bright rectangle boundary against dark desk`() {
        val analyzer = DocumentEdgeAnalyzer { _, _ -> }
        val w = 160
        val h = 160
        val detected = analyzer.detectQuadFromLuma(
            width = w,
            height = h,
            rowStride = w,
            pixelStride = 1,
            sampleAt = { x, y ->
                if (x in 30..130 && y in 24..136) 235 else 25
            }
        )
        assertThat(detected).isNotNull()
        assertThat(detected!!.topLeft.x).isAtMost(0.35f)
        assertThat(detected.bottomRight.x).isAtLeast(0.65f)
    }

    @Test
    fun `processPage warps perspective, applies filters, and exports multi-page PDF`() = runTest {
        val raw = File(context.cacheDir, "scan_raw.jpg")
        val bmp = Bitmap.createBitmap(240, 320, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(220, 220, 220))
        FileOutputStream(raw).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bmp.recycle()

        val processed1 = engine.processPage(
            rawFile = raw,
            quad = DocumentQuad(
                topLeft = NormalizedPoint(0.1f, 0.1f),
                topRight = NormalizedPoint(0.9f, 0.12f),
                bottomRight = NormalizedPoint(0.88f, 0.9f),
                bottomLeft = NormalizedPoint(0.12f, 0.88f)
            ),
            rotationDegrees = 90,
            filterMode = ScanFilterMode.BLACK_AND_WHITE
        )
        assertThat(processed1.exists()).isTrue()

        val pdf = engine.exportPagesToPdf(
            pages = listOf(
                ScannedPage(rawImageFile = raw, processedImageFile = processed1),
                ScannedPage(rawImageFile = raw, processedImageFile = processed1)
            ),
            outputName = "scan_test.pdf"
        )
        assertThat(pdf.exists()).isTrue()
        PDDocument.load(pdf).use { doc ->
            assertThat(doc.numberOfPages).isEqualTo(2)
        }
    }
}
