package com.studenthelper.app.feature.tools.photo

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.studenthelper.app.core.common.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BatchImageProcessor @Inject constructor(
    private val engine: ImageProcessingEngine,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    fun processBatch(
        sourceUris: List<Uri>,
        spec: ImageEditSpec
    ): Flow<BatchProcessingProgress> = flow {
        val total = sourceUris.size
        val outputs = mutableListOf<ProcessedImageOutput>()
        val failures = mutableListOf<Pair<String, String>>()

        emit(BatchProcessingProgress(totalCount = total, completedCount = 0))

        sourceUris.forEachIndexed { index, uri ->
            try {
                val result = engine.processImage(
                    sourceUri = uri,
                    spec = spec,
                    outputNamePrefix = "examsaathi_batch_${index + 1}"
                )
                outputs += result
            } catch (t: Throwable) {
                failures += uri.toString() to (t.localizedMessage ?: "Processing failed")
            }
            emit(
                BatchProcessingProgress(
                    totalCount = total,
                    completedCount = index + 1,
                    outputs = outputs.toList(),
                    failures = failures.toList()
                )
            )
        }
    }.flowOn(ioDispatcher)
}

@Singleton
class StudioFileExporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    fun createTempCameraImageUri(): Uri {
        val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun getShareUri(file: File): Uri =
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

    suspend fun saveToGallery(output: ProcessedImageOutput): Uri = withContext(ioDispatcher) {
        val resolver = context.contentResolver
        val fileName = output.outputFile.name
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, output.format.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/ExamSaathi"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val targetUri = resolver.insert(collection, values)
            ?: throw IllegalStateException("Failed to create MediaStore entry")

        resolver.openOutputStream(targetUri)?.use { out ->
            output.outputFile.inputStream().use { input ->
                input.copyTo(out)
            }
        } ?: throw IllegalStateException("Unable to open MediaStore output stream")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            resolver.update(targetUri, done, null, null)
        }
        targetUri
    }
}
