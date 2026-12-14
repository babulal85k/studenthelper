package com.studenthelper.app.feature.tools.photoeditor

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.feature.tools.photoeditor.background.BackgroundAndOverlayEngine
import com.studenthelper.app.feature.tools.photoeditor.data.ImageImportErrorReason
import com.studenthelper.app.feature.tools.photoeditor.data.ImageImportException
import com.studenthelper.app.feature.tools.photoeditor.data.SafeImageImportManager
import com.studenthelper.app.feature.tools.photoeditor.domain.CompressionExportSettings
import com.studenthelper.app.feature.tools.photoeditor.domain.DpiDimensionSettings
import com.studenthelper.app.feature.tools.photoeditor.domain.DpiOperationMode
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorExportFormat
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoEditProject
import com.studenthelper.app.feature.tools.photoeditor.export.PhotoEditorExportEngine
import com.studenthelper.app.feature.tools.photoeditor.presentation.OpenImageDocumentContract
import com.studenthelper.app.feature.tools.photoeditor.presentation.PickedDocumentResult
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SafeImageImportManagerTest {

    private lateinit var appContext: Context
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        appContext = RuntimeEnvironment.getApplication()
    }

    @Test
    fun `imports exact reported MediaDocumentsProvider URI preserving encoding, EXIF orientation and editing pipeline`() = runTest {
        val reportedUri = Uri.parse("content://com.android.providers.media.documents/document/image%3A73185")
        val jpegBytes = createJpegBytesWithExifRotate90(width = 480, height = 320)

        val mockResolver = mockk<ContentResolver>(relaxed = true)
        every { mockResolver.getType(reportedUri) } returns "image/jpeg"
        every { mockResolver.query(reportedUri, any(), any(), any(), any()) } returns null
        every { mockResolver.openInputStream(reportedUri) } answers { ByteArrayInputStream(jpegBytes) }

        val mockContext = mockk<Context>(relaxed = true)
        every { mockContext.contentResolver } returns mockResolver
        every { mockContext.cacheDir } returns appContext.cacheDir
        every { mockContext.filesDir } returns appContext.filesDir

        val importer = SafeImageImportManager(mockContext, dispatcher)
        val imported = importer.importImage(reportedUri)

        // Original URI preserved intact, copied to app-private cache file
        assertThat(imported.originalUriString).isEqualTo("content://com.android.providers.media.documents/document/image%3A73185")
        assertThat(imported.internalFile.exists()).isTrue()
        assertThat(imported.internalFile.length()).isEqualTo(jpegBytes.size.toLong())
        assertThat(imported.internalUri.scheme).isEqualTo("file")
        // EXIF ROTATE_90 swaps 480x320 -> 320x480
        assertThat(imported.widthPx).isEqualTo(320)
        assertThat(imported.heightPx).isEqualTo(480)
        assertThat(imported.mimeType).isEqualTo("image/jpeg")

        // Downstream preview rendering & full export work cleanly from the internal copy
        val exportEngine = PhotoEditorExportEngine(
            context = appContext,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
            backgroundAndOverlayEngine = BackgroundAndOverlayEngine(),
            imageImportManager = SafeImageImportManager(appContext, dispatcher)
        )
        val project = PhotoEditProject(
            displayName = imported.displayName,
            sourceUriString = imported.internalUri.toString(),
            sourceWidthPx = imported.widthPx,
            sourceHeightPx = imported.heightPx,
            dpiSettings = DpiDimensionSettings(dpi = 300, operationMode = DpiOperationMode.METADATA_ONLY),
            exportSettings = CompressionExportSettings(format = EditorExportFormat.JPEG, jpegQuality = 90)
        )
        val (previewBmp, _) = exportEngine.renderPreviewBitmap(project, includeCropQuad = true)
        assertThat(previewBmp.width).isEqualTo(320)
        assertThat(previewBmp.height).isEqualTo(480)
        previewBmp.recycle()

        val exportResult = exportEngine.exportProject(project)
        assertThat(exportResult.outputFile.exists()).isTrue()

        // Temporary import file cleans up cleanly
        importer.deleteImportFileIfTemporary(imported.internalUri.toString())
        assertThat(imported.internalFile.exists()).isFalse()
    }

    @Test
    fun `imports Photo Picker, Downloads, Google Photos and third-party SAF provider URIs (JPEG, PNG, WebP)`() = runTest {
        val providerUris = listOf(
            "content://media/picker/0/com.android.providers.media.photopicker/media/1000012345" to ("image/jpeg" to createImageBytes(Bitmap.CompressFormat.JPEG)),
            "content://com.android.providers.downloads.documents/document/msf%3A1042" to ("image/png" to createImageBytes(Bitmap.CompressFormat.PNG)),
            "content://com.google.android.apps.photos.contentprovider/-1/1/content%3A%2F%2Fmedia%2Fexternal%2Fimages%2Fmedia%2F88/ORIGINAL/NONE/image%2Fjpeg/12345" to ("image/jpeg" to createImageBytes(Bitmap.CompressFormat.JPEG)),
            "content://com.thirdparty.cloud.provider/documents/scan_01.webp" to ("image/webp" to createImageBytes(Bitmap.CompressFormat.WEBP))
        )

        for ((uriStr, payload) in providerUris) {
            val uri = Uri.parse(uriStr)
            val (mime, bytes) = payload
            val mockResolver = mockk<ContentResolver>(relaxed = true)
            every { mockResolver.getType(uri) } returns mime
            every { mockResolver.query(uri, any(), any(), any(), any()) } returns null
            every { mockResolver.openInputStream(uri) } answers { ByteArrayInputStream(bytes) }

            val mockContext = mockk<Context>(relaxed = true)
            every { mockContext.contentResolver } returns mockResolver
            every { mockContext.cacheDir } returns appContext.cacheDir

            val importer = SafeImageImportManager(mockContext, dispatcher)
            val result = importer.importImage(uri)
            assertThat(result.internalFile.exists()).isTrue()
            assertThat(result.widthPx).isEqualTo(240)
            assertThat(result.heightPx).isEqualTo(180)
            importer.deleteImportFileIfTemporary(result.internalUri.toString())
        }
    }

    @Test
    fun `maps null stream, SecurityException, FileNotFoundException, IOException and corrupted files to clear messages`() = runTest {
        val testUri = Uri.parse("content://com.android.providers.media.documents/document/image%3A99999")

        fun importerWithResolver(setup: (ContentResolver) -> Unit): SafeImageImportManager {
            val resolver = mockk<ContentResolver>(relaxed = true)
            every { resolver.query(any(), any(), any(), any(), any()) } returns null
            every { resolver.openTypedAssetFileDescriptor(any(), any(), any()) } returns null
            every { resolver.openFileDescriptor(any(), any()) } returns null
            setup(resolver)
            val ctx = mockk<Context>(relaxed = true)
            every { ctx.contentResolver } returns resolver
            every { ctx.cacheDir } returns appContext.cacheDir
            return SafeImageImportManager(ctx, dispatcher)
        }

        suspend fun expectImportFailure(importer: SafeImageImportManager): ImageImportException {
            val result = runCatching { importer.importImage(testUri) }
            val ex = result.exceptionOrNull()
            assertThat(ex).isInstanceOf(ImageImportException::class.java)
            return ex as ImageImportException
        }

        // 1. Null InputStream
        val nullImporter = importerWithResolver { r ->
            every { r.openInputStream(testUri) } returns null
        }
        val nullEx = expectImportFailure(nullImporter)
        assertThat(nullEx.reason).isEqualTo(ImageImportErrorReason.ACCESS_DENIED)
        assertThat(nullEx.userMessage).contains("Cannot access selected image")

        // 2. SecurityException (expired URI permission)
        val secImporter = importerWithResolver { r ->
            every { r.openInputStream(testUri) } throws SecurityException("Permission Denial")
        }
        val secEx = expectImportFailure(secImporter)
        assertThat(secEx.reason).isEqualTo(ImageImportErrorReason.PERMISSION_EXPIRED)
        assertThat(secEx.userMessage).contains("permission expired")

        // 3. FileNotFoundException
        val fnfImporter = importerWithResolver { r ->
            every { r.openInputStream(testUri) } throws FileNotFoundException("gone")
            every { r.openFileDescriptor(testUri, "r") } throws FileNotFoundException("gone")
        }
        val fnfEx = expectImportFailure(fnfImporter)
        assertThat(fnfEx.reason).isEqualTo(ImageImportErrorReason.FILE_NOT_FOUND)

        // 4. IOException from document provider
        val ioImporter = importerWithResolver { r ->
            every { r.openInputStream(testUri) } throws IOException("provider disconnected")
        }
        val ioEx = expectImportFailure(ioImporter)
        assertThat(ioEx.reason).isEqualTo(ImageImportErrorReason.PROVIDER_IO_ERROR)
        assertThat(ioEx.userMessage).contains("document provider")

        // 5. Empty 0-byte file
        val emptyImporter = importerWithResolver { r ->
            every { r.getType(testUri) } returns "image/jpeg"
            every { r.openInputStream(testUri) } returns ByteArrayInputStream(ByteArray(0))
        }
        val emptyEx = expectImportFailure(emptyImporter)
        assertThat(emptyEx.reason).isEqualTo(ImageImportErrorReason.CORRUPTED_FILE)
    }

    @Test
    fun `retainPersistableReadPermissionIfGranted only requests persistable permission when intent flag is present`() {
        val uri = Uri.parse("content://com.android.providers.media.documents/document/image%3A73185")
        val resolver = mockk<ContentResolver>(relaxed = true)
        val ctx = mockk<Context>(relaxed = true)
        every { ctx.contentResolver } returns resolver

        // Temporary-only grant (no FLAG_GRANT_PERSISTABLE_URI_PERMISSION) -> must NOT call takePersistableUriPermission
        OpenImageDocumentContract.retainPersistableReadPermissionIfGranted(
            ctx,
            PickedDocumentResult(uri = uri, intentFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
        verify(exactly = 0) { resolver.takePersistableUriPermission(any(), any()) }

        // Persistable grant -> calls takePersistableUriPermission with READ flag
        OpenImageDocumentContract.retainPersistableReadPermissionIfGranted(
            ctx,
            PickedDocumentResult(
                uri = uri,
                intentFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        )
        verify(exactly = 1) {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun createImageBytes(format: Bitmap.CompressFormat): ByteArray {
        val bmp = Bitmap.createBitmap(240, 180, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(Color.rgb(60, 130, 210))
        val out = ByteArrayOutputStream()
        bmp.compress(format, 90, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun createJpegBytesWithExifRotate90(width: Int, height: Int): ByteArray {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(Color.rgb(200, 220, 240))
        val tmp = File(appContext.cacheDir, "exif_test_${System.nanoTime()}.jpg")
        try {
            FileOutputStream(tmp).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            bmp.recycle()
            val exif = ExifInterface(tmp.absolutePath)
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            exif.saveAttributes()
            return tmp.readBytes()
        } finally {
            tmp.delete()
        }
    }
}
