package com.studenthelper.app.feature.tools.photoeditor.data

import android.content.Context
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.feature.tools.photoeditor.domain.ExportHistoryRecord
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoEditProject
import com.studenthelper.app.feature.tools.photoeditor.presets.ExamDocumentPreset
import com.studenthelper.app.feature.tools.photoeditor.presets.ExamPhotoPresetDefaults
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local-first, app-private persistence for custom exam presets, non-destructive project drafts,
 * and export history. Never uploads personal photos or presets automatically.
 */
@Singleton
class PhotoEditorRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val storeDir: File
        get() = File(context.filesDir, "photo_editor_store").apply { mkdirs() }

    private val customPresetsFile: File get() = File(storeDir, "custom_presets.json")
    private val exportHistoryFile: File get() = File(storeDir, "export_history.json")
    private val lastProjectFile: File get() = File(storeDir, "last_project.json")

    suspend fun loadAllPresets(): List<ExamDocumentPreset> = withContext(ioDispatcher) {
        val custom = readCustomPresetsInternal()
        ExamPhotoPresetDefaults.configurableExamples + custom
    }

    suspend fun saveCustomPreset(preset: ExamDocumentPreset): List<ExamDocumentPreset> =
        withContext(ioDispatcher) {
            val clean = preset.copy(isCustomUserPreset = true)
            val existing = readCustomPresetsInternal().filterNot { it.id == clean.id }
            val updated = existing + clean
            writeAtomicText(customPresetsFile, json.encodeToString(updated))
            ExamPhotoPresetDefaults.configurableExamples + updated
        }

    suspend fun deleteCustomPreset(presetId: String): List<ExamDocumentPreset> =
        withContext(ioDispatcher) {
            val updated = readCustomPresetsInternal().filterNot { it.id == presetId }
            writeAtomicText(customPresetsFile, json.encodeToString(updated))
            ExamPhotoPresetDefaults.configurableExamples + updated
        }

    suspend fun loadExportHistory(): List<ExportHistoryRecord> = withContext(ioDispatcher) {
        runCatching {
            if (!exportHistoryFile.exists()) return@withContext emptyList()
            json.decodeFromString<List<ExportHistoryRecord>>(exportHistoryFile.readText())
                .filter { File(it.filePath).exists() }
                .sortedByDescending { it.createdAtEpochMs }
        }.getOrDefault(emptyList())
    }

    suspend fun appendExportHistory(record: ExportHistoryRecord): List<ExportHistoryRecord> =
        withContext(ioDispatcher) {
            val current = loadExportHistory().filterNot { it.id == record.id }
            val updated = (listOf(record) + current).take(30)
            writeAtomicText(exportHistoryFile, json.encodeToString(updated))
            updated
        }

    suspend fun saveProjectSnapshot(project: PhotoEditProject) = withContext(ioDispatcher) {
        runCatching {
            writeAtomicText(lastProjectFile, json.encodeToString(project))
        }
    }

    private fun readCustomPresetsInternal(): List<ExamDocumentPreset> {
        return runCatching {
            if (!customPresetsFile.exists()) return emptyList()
            json.decodeFromString<List<ExamDocumentPreset>>(customPresetsFile.readText())
        }.getOrDefault(emptyList())
    }

    private fun writeAtomicText(target: File, text: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(text)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }
}
