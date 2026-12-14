package com.studenthelper.app.feature.tools.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.common.truth.Truth.assertThat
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
class ImageProcessingEngineTest {

    private lateinit var context: Context
    private lateinit var engine: ImageProcessingEngine

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        engine = ImageProcessingEngine(context, UnconfinedTestDispatcher())
    }

    @Test
    fun `calculateInSampleSize computes power of 2 downsampling for huge images`() {
        val sample = engine.calculateInSampleSize(
            rawWidth = 6000,
            rawHeight = 4000,
            reqWidth = 1024,
            reqHeight = 1024
        )
        assertThat(sample).isEqualTo(2)

        val largerSample = engine.calculateInSampleSize(
            rawWidth = 8000,
            rawHeight = 8000,
            reqWidth = 512,
            reqHeight = 512
        )
        assertThat(largerSample).isEqualTo(8)
    }

    @Test
    fun `processImage preserves source file, respects EXIF orientation, resizes and encodes JPEG under limit`() = runTest {
        val sourceFile = createGradientImageFile("src_portrait.jpg", width = 400, height = 300)
        val exif = ExifInterface(sourceFile.absolutePath)
        exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
        exif.saveAttributes()

        val originalBytes = sourceFile.readBytes()

        val result = engine.processImage(
            sourceUri = Uri.fromFile(sourceFile),
            spec = ImageEditSpec(
                targetWidthPx = 200,
                targetHeightPx = 260,
                lockExactDimensions = true,
                format = ImageOutputFormat.JPEG,
                maxSizeKb = 40
            )
        )

        assertThat(sourceFile.readBytes()).isEqualTo(originalBytes)
        assertThat(result.outputFile.absolutePath).isNotEqualTo(sourceFile.absolutePath)
        assertThat(result.widthPx).isEqualTo(200)
        assertThat(result.heightPx).isEqualTo(260)
        assertThat(result.sizeBytes).isAtMost(40L * 1024L)
        assertThat(result.isRequirementSatisfied).isTrue()
    }

    @Test
    fun `processImage converts to PNG and WebP and reports error when locked size limit is impossible`() = runTest {
        val sourceFile = createNoisyImageFile("noisy.png", width = 500, height = 500)

        val webpResult = engine.processImage(
            sourceUri = Uri.fromFile(sourceFile),
            spec = ImageEditSpec(
                targetWidthPx = 250,
                targetHeightPx = 250,
                lockExactDimensions = true,
                format = ImageOutputFormat.WEBP,
                maxSizeKb = 50
            )
        )
        assertThat(webpResult.format).isEqualTo(ImageOutputFormat.WEBP)
        assertThat(webpResult.outputFile.exists()).isTrue()

        val impossiblePng = engine.processImage(
            sourceUri = Uri.fromFile(sourceFile),
            spec = ImageEditSpec(
                targetWidthPx = 500,
                targetHeightPx = 500,
                lockExactDimensions = true,
                format = ImageOutputFormat.PNG,
                maxSizeKb = 1
            )
        )
        assertThat(impossiblePng.isRequirementSatisfied).isFalse()
        assertThat(impossiblePng.validationErrors.first()).contains("exceeds maximum limit")
    }

    @Test
    fun `signature cleanup brightens off-white paper to pure white and darkens ink`() {
        val bmp = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888)
        bmp.setPixel(0, 0, Color.rgb(220, 218, 210)) // off-white paper
        bmp.setPixel(1, 0, Color.rgb(40, 40, 50))    // dark ink stroke

        val cleaned = engine.applySignatureCleanup(bmp, threshold = 180)
        assertThat(cleaned.getPixel(0, 0)).isEqualTo(Color.WHITE)
        val inkPixel = cleaned.getPixel(1, 0)
        assertThat(Color.red(inkPixel)).isLessThan(40)
        cleaned.recycle()
    }

    @Test
    fun `processImage applies user rotation before interactive crop bounds`() = runTest {
        val sourceFile = createGradientImageFile("rot_crop.jpg", width = 400, height = 200)
        val originalBytes = sourceFile.readBytes()

        val result = engine.processImage(
            sourceUri = Uri.fromFile(sourceFile),
            spec = ImageEditSpec(
                rotationDegrees = 90, // 400x200 becomes 200x400
                cropRect = NormalizedCropRect(
                    left = 0.25f,
                    top = 0.25f,
                    right = 0.75f, // 50% of 200 = 100
                    bottom = 0.75f // 50% of 400 = 200
                ),
                format = ImageOutputFormat.JPEG
            )
        )

        assertThat(sourceFile.readBytes()).isEqualTo(originalBytes)
        assertThat(result.widthPx).isEqualTo(100)
        assertThat(result.heightPx).isEqualTo(200)
        assertThat(result.isRequirementSatisfied).isTrue()
    }

    private fun createGradientImageFile(name: String, width: Int, height: Int): File {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (y in 0 until height) {
            for (x in 0 until width) {
                bmp.setPixel(x, y, Color.rgb(x % 255, y % 255, 180))
            }
        }
        val file = File(context.cacheDir, name)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }
        bmp.recycle()
        return file
    }

    private fun createNoisyImageFile(name: String, width: Int, height: Int): File {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        var seed = 1234567
        for (y in 0 until height) {
            for (x in 0 until width) {
                seed = (seed * 1103515245 + 12345)
                bmp.setPixel(x, y, Color.rgb(seed and 0xFF, (seed shr 8) and 0xFF, (seed shr 16) and 0xFF))
            }
        }
        val file = File(context.cacheDir, name)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }
}
