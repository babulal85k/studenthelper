package com.studenthelper.app.feature.tools.photoeditor.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.exifinterface.media.ExifInterface
import com.studenthelper.app.core.common.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

enum class ImageImportErrorReason {
    ACCESS_DENIED,
    PERMISSION_EXPIRED,
    FILE_NOT_FOUND,
    UNSUPPORTED_FORMAT,
    CORRUPTED_FILE,
    OUT_OF_MEMORY,
    PROVIDER_IO_ERROR
}

class ImageImportException(
    val reason: ImageImportErrorReason,
    val userMessage: String,
    cause: Throwable? = null
) : Exception(userMessage, cause)

data class ImportedImageSource(
    val internalFile: File,
    val internalUri: Uri,
    val originalUriString: String,
    val displayName: String,
    val mimeType: String,
    val widthPx: Int,
    val heightPx: Int,
    val exifOrientation: Int
)

/**
 * Production-grade image importer that safely handles all Android URI types:
 * - content:// URIs (MediaDocumentsProvider, Photo Picker, Downloads, Google Photos, 3rd-party SAF)
 * - file:// URIs (CameraX captures and internal files)
 *
 * Copies selected source images into an app-private temporary file using ContentResolver,
 * verifies decodability & EXIF orientation on Dispatchers.IO, never alters the original image,
 * and never uses deprecated DATA-column filesystem path lookups.
 */
@Singleton
class SafeImageImportManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val importsDir: File
        get() = File(context.cacheDir, "photo_editor_imports").apply { mkdirs() }

    /**
     * Copies [sourceUri] via ContentResolver into an app-private file, validates image bounds & format,
     * preserves full original resolution for final export, and reads EXIF orientation.
     */
    suspend fun importImage(sourceUri: Uri): ImportedImageSource = withContext(ioDispatcher) {
        val providerInfo = "${sourceUri.scheme ?: "unknown"}://${sourceUri.authority ?: "local"}"

        // If already inside our own imports directory and readable, verify and reuse without duplicate copy
        if (sourceUri.scheme == "file" && sourceUri.path != null) {
            val existing = File(sourceUri.path!!)
            if (existing.exists() && existing.parentFile?.canonicalPath == importsDir.canonicalPath) {
                return@withContext verifyAndBuildResult(
                    internalFile = existing,
                    originalUriString = sourceUri.toString(),
                    displayName = sanitizeDisplayName(existing.nameWithoutExtension),
                    detectedMime = detectMimeFromExtension(existing.extension)
                )
            }
        }

        val mimeType = resolveMimeType(sourceUri)
        val displayName = resolveDisplayName(sourceUri)
        val extension = resolveExtension(mimeType, displayName)
        val targetFile = File(importsDir, "import_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$extension")

        try {
            val copiedBytes = copyUriToFile(sourceUri, targetFile)
            if (copiedBytes <= 0L || !targetFile.exists() || targetFile.length() <= 0L) {
                targetFile.delete()
                Log.w(TAG, "Imported file was empty from provider=$providerInfo")
                throw ImageImportException(
                    reason = ImageImportErrorReason.CORRUPTED_FILE,
                    userMessage = "Image file is corrupted or empty."
                )
            }

            verifyAndBuildResult(
                internalFile = targetFile,
                originalUriString = sourceUri.toString(),
                displayName = displayName,
                detectedMime = mimeType
            )
        } catch (e: ImageImportException) {
            if (targetFile.exists()) targetFile.delete()
            throw e
        } catch (e: SecurityException) {
            if (targetFile.exists()) targetFile.delete()
            Log.w(TAG, "SecurityException importing from provider=$providerInfo: ${e.javaClass.simpleName}")
            throw ImageImportException(
                reason = ImageImportErrorReason.PERMISSION_EXPIRED,
                userMessage = "Image permission expired or access was denied. Please choose the image again.",
                cause = e
            )
        } catch (e: FileNotFoundException) {
            if (targetFile.exists()) targetFile.delete()
            Log.w(TAG, "FileNotFoundException importing from provider=$providerInfo")
            throw ImageImportException(
                reason = ImageImportErrorReason.FILE_NOT_FOUND,
                userMessage = "Cannot access selected image. The file may have been moved or deleted.",
                cause = e
            )
        } catch (e: OutOfMemoryError) {
            if (targetFile.exists()) targetFile.delete()
            Log.e(TAG, "OutOfMemoryError importing from provider=$providerInfo")
            throw ImageImportException(
                reason = ImageImportErrorReason.OUT_OF_MEMORY,
                userMessage = "Not enough memory to process image.",
                cause = e
            )
        } catch (e: IOException) {
            if (targetFile.exists()) targetFile.delete()
            Log.w(TAG, "IOException importing from provider=$providerInfo: ${e.message}")
            throw ImageImportException(
                reason = ImageImportErrorReason.PROVIDER_IO_ERROR,
                userMessage = "Unable to read document provider. Please try again or pick another image.",
                cause = e
            )
        } catch (e: Throwable) {
            if (targetFile.exists()) targetFile.delete()
            Log.w(TAG, "Unexpected import failure from provider=$providerInfo: ${e.javaClass.simpleName}")
            throw ImageImportException(
                reason = ImageImportErrorReason.ACCESS_DENIED,
                userMessage = "Cannot access selected image.",
                cause = e
            )
        }
    }

    /**
     * Memory-safe EXIF-aware bitmap decoder supporting both internal [File]s and content:// [Uri]s.
     * IMPORTANT: Does NOT chain Elvis `?:` onto `BitmapFactory.decodeStream` when `inJustDecodeBounds = true`,
     * because Android intentionally returns `null` from `decodeStream` during bounds inspection.
     */
    fun decodeMemorySafeWithExif(uri: Uri, maxDimension: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = openResilientInputStream(uri)
            ?: throw ImageImportException(
                reason = ImageImportErrorReason.ACCESS_DENIED,
                userMessage = "Cannot access selected image."
            )
        boundsStream.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            // Fallback on API 28+ for formats like HEIC/HEIF when BitmapFactory bounds fail
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return decodeViaImageDecoderFallback(uri, maxDimension)
            }
            throw ImageImportException(
                reason = ImageImportErrorReason.UNSUPPORTED_FORMAT,
                userMessage = "Unsupported image format or corrupted file."
            )
        }

        val sampleSize = computePowerOfTwoSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val rawBitmap = try {
            val decodeStream = openResilientInputStream(uri)
                ?: throw ImageImportException(
                    reason = ImageImportErrorReason.ACCESS_DENIED,
                    userMessage = "Cannot access selected image."
                )
            decodeStream.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        } catch (oom: OutOfMemoryError) {
            throw ImageImportException(
                reason = ImageImportErrorReason.OUT_OF_MEMORY,
                userMessage = "Not enough memory to process image.",
                cause = oom
            )
        } ?: throw ImageImportException(
            reason = ImageImportErrorReason.CORRUPTED_FILE,
            userMessage = "Image file is corrupted."
        )

        val exifOrientation = readExifOrientation(uri)
        val matrix = exifToMatrix(exifOrientation) ?: return rawBitmap
        val oriented = try {
            Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
        } catch (oom: OutOfMemoryError) {
            rawBitmap.recycle()
            throw ImageImportException(
                reason = ImageImportErrorReason.OUT_OF_MEMORY,
                userMessage = "Not enough memory to process image.",
                cause = oom
            )
        }
        if (oriented !== rawBitmap && !rawBitmap.isRecycled) {
            rawBitmap.recycle()
        }
        return oriented
    }

    /**
     * Reads EXIF orientation safely from either a file:// or content:// URI.
     */
    fun readExifOrientation(uri: Uri): Int = runCatching {
        if (uri.scheme == "file" && uri.path != null) {
            ExifInterface(uri.path!!).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } else {
            openResilientInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    /**
     * Cleans up an individual imported temporary file if it resides in our private imports cache.
     */
    fun deleteImportFileIfTemporary(uriString: String?) {
        if (uriString.isNullOrBlank()) return
        runCatching {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file" && uri.path != null) {
                val file = File(uri.path!!)
                if (file.exists() && file.parentFile?.canonicalPath == importsDir.canonicalPath) {
                    file.delete()
                }
            }
        }
    }

    /**
     * Cleans up stale imported temporary files older than [maxAgeMs].
     */
    fun cleanupStaleImports(maxAgeMs: Long = 12L * 60L * 60L * 1000L) {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        importsDir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) {
                file.delete()
            }
        }
    }

    private fun verifyAndBuildResult(
        internalFile: File,
        originalUriString: String,
        displayName: String,
        detectedMime: String
    ): ImportedImageSource {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(internalFile.absolutePath, bounds)

        // If BitmapFactory cannot parse (e.g., HEIC/AVIF on API 28+ or exotic provider format), try ImageDecoder transcoding
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val transcoded = tryTranscodeUnsupportedFile(internalFile)
                if (transcoded != null) {
                    internalFile.delete()
                    val tBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(transcoded.absolutePath, tBounds)
                    if (tBounds.outWidth > 0 && tBounds.outHeight > 0) {
                        return ImportedImageSource(
                            internalFile = transcoded,
                            internalUri = Uri.fromFile(transcoded),
                            originalUriString = originalUriString,
                            displayName = displayName,
                            mimeType = "image/jpeg",
                            widthPx = tBounds.outWidth,
                            heightPx = tBounds.outHeight,
                            exifOrientation = ExifInterface.ORIENTATION_NORMAL
                        )
                    }
                    transcoded.delete()
                }
            }

            val isKnownNonImage = detectedMime.isNotBlank() && !detectedMime.startsWith("image/") && detectedMime != "application/octet-stream"
            throw ImageImportException(
                reason = if (isKnownNonImage) ImageImportErrorReason.UNSUPPORTED_FORMAT else ImageImportErrorReason.CORRUPTED_FILE,
                userMessage = if (isKnownNonImage) {
                    "Unsupported image format. Please select a JPEG, PNG, or WebP image."
                } else {
                    "Image file is corrupted or not a supported image format."
                }
            )
        }

        val resolvedMime = bounds.outMimeType?.takeIf { it.isNotBlank() } ?: detectedMime
        val exifOrientation = runCatching {
            ExifInterface(internalFile.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val swapped = exifOrientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            exifOrientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            exifOrientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            exifOrientation == ExifInterface.ORIENTATION_TRANSVERSE

        val orientedW = if (swapped) bounds.outHeight else bounds.outWidth
        val orientedH = if (swapped) bounds.outWidth else bounds.outHeight

        return ImportedImageSource(
            internalFile = internalFile,
            internalUri = Uri.fromFile(internalFile),
            originalUriString = originalUriString,
            displayName = displayName,
            mimeType = resolvedMime,
            widthPx = orientedW,
            heightPx = orientedH,
            exifOrientation = exifOrientation
        )
    }

    private fun copyUriToFile(uri: Uri, destination: File): Long {
        val input = openResilientInputStream(uri)
            ?: throw ImageImportException(
                reason = ImageImportErrorReason.ACCESS_DENIED,
                userMessage = "Cannot access selected image."
            )
        return input.use { src ->
            FileOutputStream(destination).use { out ->
                val buffer = ByteArray(16 * 1024)
                var total = 0L
                while (true) {
                    val read = src.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    total += read
                }
                out.flush()
                total
            }
        }
    }

    /**
     * Opens an InputStream resiliently across all Android storage providers:
     * 1. file:// -> FileInputStream
     * 2. contentResolver.openInputStream(uri)
     * 3. contentResolver.openTypedAssetFileDescriptor(uri, image mime, null) (virtual/transcoded docs)
     * 4. contentResolver.openFileDescriptor(uri, "r") (FD-only document providers)
     */
    internal fun openResilientInputStream(uri: Uri): InputStream? {
        if (uri.scheme == "file" && uri.path != null) {
            val f = File(uri.path!!)
            if (!f.exists()) throw FileNotFoundException("Local file does not exist")
            return FileInputStream(f)
        }

        val resolver = context.contentResolver

        // 1. Primary ContentResolver stream
        val direct = try {
            resolver.openInputStream(uri)
        } catch (se: SecurityException) {
            throw se
        } catch (fnf: FileNotFoundException) {
            null // Allow typed/FD fallback before failing
        }
        if (direct != null) return direct

        // 2. Typed asset descriptor fallback (handles virtual/transcoded cloud & MediaDocumentsProvider items)
        val typedStream = try {
            resolver.openTypedAssetFileDescriptor(uri, "image/*", null)?.createInputStream()
        } catch (se: SecurityException) {
            throw se
        } catch (_: Throwable) {
            null
        }
        if (typedStream != null) return typedStream

        // 3. Raw ParcelFileDescriptor fallback
        val pfd = try {
            resolver.openFileDescriptor(uri, "r")
        } catch (se: SecurityException) {
            throw se
        } catch (fnf: FileNotFoundException) {
            throw fnf
        } catch (_: Throwable) {
            null
        }
        return pfd?.let { ParcelFileDescriptor.AutoCloseInputStream(it) }
    }

    private fun tryTranscodeUnsupportedFile(sourceFile: File): File? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            val source = ImageDecoder.createSource(sourceFile)
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.isMutableRequired = false
                val maxSide = max(info.size.width, info.size.height)
                if (maxSide > MAX_TRANSCODE_DIM) {
                    val scale = MAX_TRANSCODE_DIM.toFloat() / maxSide.toFloat()
                    decoder.setTargetSize(
                        max(1, (info.size.width * scale).toInt()),
                        max(1, (info.size.height * scale).toInt())
                    )
                }
            }
            val outFile = File(importsDir, "transcoded_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
            try {
                FileOutputStream(outFile).use { out ->
                    decoded.compress(Bitmap.CompressFormat.JPEG, 96, out)
                }
                outFile
            } finally {
                if (!decoded.isRecycled) decoded.recycle()
            }
        }.getOrNull()
    }

    private fun decodeViaImageDecoderFallback(uri: Uri, maxDimension: Int): Bitmap {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            throw ImageImportException(
                reason = ImageImportErrorReason.UNSUPPORTED_FORMAT,
                userMessage = "Unsupported image format."
            )
        }
        return try {
            val source = if (uri.scheme == "file" && uri.path != null) {
                ImageDecoder.createSource(File(uri.path!!))
            } else {
                ImageDecoder.createSource(context.contentResolver, uri)
            }
            val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val maxSide = max(info.size.width, info.size.height)
                if (maxSide > maxDimension) {
                    val scale = maxDimension.toFloat() / maxSide.toFloat()
                    decoder.setTargetSize(
                        max(1, (info.size.width * scale).toInt()),
                        max(1, (info.size.height * scale).toInt())
                    )
                }
            }
            decoded.copy(Bitmap.Config.ARGB_8888, false).also {
                if (it !== decoded && !decoded.isRecycled) decoded.recycle()
            }
        } catch (oom: OutOfMemoryError) {
            throw ImageImportException(
                reason = ImageImportErrorReason.OUT_OF_MEMORY,
                userMessage = "Not enough memory to process image.",
                cause = oom
            )
        } catch (e: Throwable) {
            throw ImageImportException(
                reason = ImageImportErrorReason.UNSUPPORTED_FORMAT,
                userMessage = "Unsupported image format or corrupted file.",
                cause = e
            )
        }
    }

    private fun resolveMimeType(uri: Uri): String {
        if (uri.scheme == "file" && uri.path != null) {
            return detectMimeFromExtension(File(uri.path!!).extension)
        }
        val fromResolver = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (!fromResolver.isNullOrBlank()) return fromResolver
        return "image/jpeg"
    }

    private fun resolveDisplayName(uri: Uri): String {
        if (uri.scheme == "file" && uri.path != null) {
            return sanitizeDisplayName(File(uri.path!!).nameWithoutExtension)
        }
        val queried = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()

        val candidate = queried?.substringBeforeLast('.')
            ?: uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.substringAfterLast(':')
                ?.substringBeforeLast('.')

        return sanitizeDisplayName(candidate)
    }

    private fun resolveExtension(mimeType: String, displayName: String): String {
        val fromMime = when (mimeType.lowercase()) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic" -> "heic"
            "image/heif" -> "heif"
            else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
        }
        if (!fromMime.isNullOrBlank()) return fromMime.lowercase()
        val fromName = displayName.substringAfterLast('.', "").lowercase()
        return fromName.takeIf { it in setOf("jpg", "jpeg", "png", "webp") } ?: "img"
    }

    private fun detectMimeFromExtension(ext: String): String = when (ext.lowercase()) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "heic" -> "image/heic"
        "heif" -> "image/heif"
        else -> "image/jpeg"
    }

    private fun sanitizeDisplayName(raw: String?): String =
        raw?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            ?.trim('_', '.')
            ?.take(44)
            ?.takeIf { it.isNotBlank() }
            ?: "StudentHelper_Photo"

    private fun exifToMatrix(orientation: Int): Matrix? {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                m.postRotate(90f)
                m.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                m.postRotate(270f)
                m.postScale(-1f, 1f)
            }
            else -> return null
        }
        return m
    }

    companion object {
        private const val TAG = "SafeImageImportManager"
        private const val MAX_TRANSCODE_DIM = 4096

        fun computePowerOfTwoSampleSize(srcW: Int, srcH: Int, maxDim: Int): Int {
            var sample = 1
            val safeMax = max(64, maxDim)
            while ((srcW / sample) > safeMax * 2 || (srcH / sample) > safeMax * 2) {
                sample *= 2
            }
            return sample
        }
    }
}
