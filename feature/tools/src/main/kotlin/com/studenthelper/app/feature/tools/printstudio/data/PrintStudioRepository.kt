package com.studenthelper.app.feature.tools.printstudio.data

import android.content.Context
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.feature.tools.printstudio.domain.PrintProject
import com.studenthelper.app.feature.tools.printstudio.domain.SavedPrintProjectSummary
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local-first storage for Passport Photo Print Studio compositions.
 * Saves serializable [PrintProject] JSON files in app-private storage; never uploads user photos.
 */
@Singleton
class PrintStudioRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val projectsDir: File
        get() = File(context.filesDir, "print_studio_projects").apply { mkdirs() }

    suspend fun saveProject(project: PrintProject): SavedPrintProjectSummary = withContext(ioDispatcher) {
        val stamped = project.copy(updatedAtEpochMs = System.currentTimeMillis())
        val target = File(projectsDir, "${safeId(stamped.projectId)}.json")
        val tmp = File(projectsDir, "${safeId(stamped.projectId)}.tmp")
        tmp.writeText(json.encodeToString(stamped))
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        toSummary(stamped)
    }

    suspend fun loadProject(projectId: String): PrintProject? = withContext(ioDispatcher) {
        val file = File(projectsDir, "${safeId(projectId)}.json")
        if (!file.exists()) return@withContext null
        runCatching { json.decodeFromString<PrintProject>(file.readText()) }.getOrNull()
    }

    suspend fun listSavedProjects(): List<SavedPrintProjectSummary> = withContext(ioDispatcher) {
        projectsDir.listFiles { f -> f.extension == "json" }
            ?.mapNotNull { file ->
                runCatching { json.decodeFromString<PrintProject>(file.readText()) }
                    .getOrNull()
                    ?.let(::toSummary)
            }
            ?.sortedByDescending { it.updatedAtEpochMs }
            ?: emptyList()
    }

    suspend fun deleteProject(projectId: String): Boolean = withContext(ioDispatcher) {
        File(projectsDir, "${safeId(projectId)}.json").delete()
    }

    private fun toSummary(project: PrintProject): SavedPrintProjectSummary = SavedPrintProjectSummary(
        projectId = project.projectId,
        name = project.name,
        paperLabel = "${project.paper.preset.label} (${project.paper.orientation.label})",
        photoCount = project.photos.size,
        dpi = project.dpi,
        updatedAtEpochMs = project.updatedAtEpochMs
    )

    private fun safeId(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "default" }
}
