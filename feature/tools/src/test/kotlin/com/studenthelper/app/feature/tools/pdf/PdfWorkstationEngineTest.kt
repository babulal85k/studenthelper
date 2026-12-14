package com.studenthelper.app.feature.tools.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.io.FileOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PdfWorkstationEngineTest {

    private lateinit var context: Context
    private lateinit var engine: PdfWorkstationEngine

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        engine = PdfWorkstationEngine(context, UnconfinedTestDispatcher())
        PDFBoxResourceLoader.init(context)
    }

    @Test
    fun `imagesToPdf creates multi-page PDF without altering source images`() = runTest {
        val img1 = createSampleImage("img1.png", Bitmap.CompressFormat.PNG)
        val img2 = createSampleImage("img2.jpg", Bitmap.CompressFormat.JPEG)
        val img1Bytes = img1.readBytes()

        val result = engine.imagesToPdf(
            imageUris = listOf(Uri.fromFile(img1), Uri.fromFile(img2)),
            pageSize = PdfPageSizePreset.A4
        )

        assertThat(img1.readBytes()).isEqualTo(img1Bytes)
        val pdfFile = result.outputFiles.single()
        PDDocument.load(pdfFile).use { doc ->
            assertThat(doc.numberOfPages).isEqualTo(2)
        }
    }

    @Test
    fun `merge, split, extract, delete, reorder, rotate, resize, and page numbering work end-to-end`() = runTest {
        val pdfA = createSamplePdf("a.pdf", pages = 2)
        val pdfB = createSamplePdf("b.pdf", pages = 2)

        val merged = engine.mergePdfs(listOf(Uri.fromFile(pdfA), Uri.fromFile(pdfB)))
        val mergedFile = merged.outputFiles.single()
        PDDocument.load(mergedFile).use { doc ->
            assertThat(doc.numberOfPages).isEqualTo(4)
        }

        val splitAll = engine.splitPdf(mergedFile, oneBasedRangeExpression = null)
        assertThat(splitAll.outputFiles).hasSize(4)

        val extracted = engine.extractPages(mergedFile, listOf(1, 3))
        PDDocument.load(extracted.outputFiles.single()).use { doc ->
            assertThat(doc.numberOfPages).isEqualTo(2)
        }

        val deleted = engine.deletePages(mergedFile, setOf(2, 4))
        PDDocument.load(deleted.outputFiles.single()).use { doc ->
            assertThat(doc.numberOfPages).isEqualTo(2)
        }

        val reordered = engine.reorderPages(mergedFile, listOf(4, 3, 2, 1))
        PDDocument.load(reordered.outputFiles.single()).use { doc ->
            assertThat(doc.numberOfPages).isEqualTo(4)
        }

        val rotated = engine.rotatePages(mergedFile, deltaDegrees = 90, oneBasedPages = setOf(1))
        PDDocument.load(rotated.outputFiles.single()).use { doc ->
            assertThat(doc.getPage(0).rotation).isEqualTo(90)
            assertThat(doc.getPage(1).rotation).isEqualTo(0)
        }

        val resized = engine.adjustPageSize(mergedFile, PdfPageSizePreset.LETTER)
        PDDocument.load(resized.outputFiles.single()).use { doc ->
            assertThat(doc.getPage(0).mediaBox.width).isWithin(1f).of(PDRectangle.LETTER.width)
        }

        val numbered = engine.addPageNumbers(mergedFile)
        PDDocument.load(numbered.outputFiles.single()).use { doc ->
            assertThat(doc.numberOfPages).isEqualTo(4)
        }
    }

    @Test
    fun `validatePdfSafety rejects malformed and empty files cleanly without crashing`() {
        val corrupt = File(context.cacheDir, "corrupt.pdf").apply {
            writeText("NOT A REAL PDF FILE")
        }
        assertThrows(IllegalArgumentException::class.java) {
            engine.validatePdfSafety(corrupt)
        }

        val empty = File(context.cacheDir, "empty.pdf").apply {
            writeBytes(ByteArray(0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            engine.validatePdfSafety(empty)
        }
    }

    private fun createSampleImage(name: String, format: Bitmap.CompressFormat): File {
        val bmp = Bitmap.createBitmap(180, 220, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.BLUE)
        val file = File(context.cacheDir, name)
        FileOutputStream(file).use { bmp.compress(format, 90, it) }
        bmp.recycle()
        return file
    }

    private fun createSamplePdf(name: String, pages: Int): File {
        val file = File(context.cacheDir, name)
        PDDocument().use { doc ->
            repeat(pages) {
                doc.addPage(PDPage(PDRectangle.A4))
            }
            doc.save(file)
        }
        return file
    }
}
