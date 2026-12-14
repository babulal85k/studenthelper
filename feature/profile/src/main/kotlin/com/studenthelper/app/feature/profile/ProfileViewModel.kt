package com.studenthelper.app.feature.profile

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.core.data.DocumentVaultRepository
import com.studenthelper.app.core.datastore.ThemeMode
import com.studenthelper.app.core.datastore.UserPreferences
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.DocumentCategory
import com.studenthelper.app.core.model.DocumentVaultItem
import com.studenthelper.app.core.model.SupportedLanguage
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.core.ui.i18n.localizedFor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject

data class LocalExportFileItem(
    val file: File,
    val sourceLabelRes: Int,
    val sizeBytes: Long,
    val lastModifiedEpochMs: Long,
    val mimeType: String
)

data class VaultSettingsUiState(
    val vaultDocuments: List<DocumentVaultItem> = emptyList(),
    val selectedCategory: DocumentCategory? = null,
    val printHistoryFiles: List<LocalExportFileItem> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val vaultRepository: DocumentVaultRepository,
    private val preferencesDataSource: UserPreferencesDataSource,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : ViewModel() {

    private val localState = MutableStateFlow(LocalOverlay())

    val uiState: StateFlow<VaultSettingsUiState> = combine(
        vaultRepository.observeDocuments(),
        preferencesDataSource.userPreferences,
        localState
    ) { docs, prefs, overlay ->
        val filtered = if (overlay.selectedCategory == null) docs
        else docs.filter { it.category == overlay.selectedCategory }

        VaultSettingsUiState(
            vaultDocuments = filtered,
            selectedCategory = overlay.selectedCategory,
            printHistoryFiles = overlay.printHistoryFiles,
            preferences = prefs,
            statusMessage = overlay.statusMessage,
            errorMessage = overlay.errorMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = VaultSettingsUiState()
    )

    init {
        refreshPrintHistory()
    }

    private suspend fun localizedContext(): Context {
        val lang = preferencesDataSource.userPreferences.first().selectedLanguage
        return context.localizedFor(lang)
    }

    fun selectVaultCategory(category: DocumentCategory?) {
        localState.update { it.copy(selectedCategory = category) }
    }

    fun refreshPrintHistory() {
        viewModelScope.launch {
            val files = withContext(ioDispatcher) {
                val roots = listOf(
                    File(context.filesDir, "print_studio_exports") to CoreUiR.string.source_print_studio,
                    File(context.filesDir, "photo_editor_exports") to CoreUiR.string.source_photo_editor,
                    File(context.filesDir, "pdf_exports") to CoreUiR.string.source_pdf_tools,
                    File(context.filesDir, "studio_exports") to CoreUiR.string.source_photo_compressor
                )
                roots.flatMap { (dir, labelRes) ->
                    dir.listFiles()?.filter { it.isFile && it.length() > 0 }?.map { f ->
                        val mime = when (f.extension.lowercase()) {
                            "pdf" -> "application/pdf"
                            "png" -> "image/png"
                            "webp" -> "image/webp"
                            else -> "image/jpeg"
                        }
                        LocalExportFileItem(
                            file = f,
                            sourceLabelRes = labelRes,
                            sizeBytes = f.length(),
                            lastModifiedEpochMs = f.lastModified(),
                            mimeType = mime
                        )
                    }.orEmpty()
                }.sortedByDescending { it.lastModifiedEpochMs }
            }
            localState.update { it.copy(printHistoryFiles = files) }
        }
    }

    fun deleteExportHistoryFile(file: File) {
        viewModelScope.launch {
            val resCtx = localizedContext()
            withContext(ioDispatcher) {
                if (file.exists()) file.delete()
            }
            refreshPrintHistory()
            localState.update {
                it.copy(statusMessage = resCtx.getString(CoreUiR.string.msg_deleted_file, file.name))
            }
        }
    }

    fun importVaultDocumentFromUri(uri: Uri, category: DocumentCategory) {
        viewModelScope.launch {
            val resCtx = localizedContext()
            val loaded = withContext(ioDispatcher) {
                runCatching {
                    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    val name = resolveDisplayName(uri)
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error(resCtx.getString(CoreUiR.string.msg_cannot_access_file))
                    Triple(name, mime, bytes)
                }
            }
            loaded.onFailure { err ->
                localState.update {
                    it.copy(errorMessage = err.localizedMessage ?: resCtx.getString(CoreUiR.string.msg_cannot_access_file))
                }
                return@launch
            }
            val (name, mime, bytes) = loaded.getOrThrow()
            when (val res = vaultRepository.importDocument(name, category, mime, bytes)) {
                is AppResult.Success -> localState.update {
                    it.copy(
                        statusMessage = resCtx.getString(CoreUiR.string.msg_vault_saved, res.data.title),
                        errorMessage = null
                    )
                }
                is AppResult.Error -> localState.update {
                    it.copy(errorMessage = res.message)
                }
                AppResult.Loading -> Unit
            }
        }
    }

    fun decryptVaultItemToShareFile(
        item: DocumentVaultItem,
        onReady: (File, String) -> Unit
    ) {
        viewModelScope.launch {
            when (val res = vaultRepository.decryptDocument(item.id)) {
                is AppResult.Success -> {
                    val tempFile = withContext(ioDispatcher) {
                        val ext = when {
                            item.mimeType.contains("pdf") -> "pdf"
                            item.mimeType.contains("png") -> "png"
                            item.mimeType.contains("webp") -> "webp"
                            else -> "jpg"
                        }
                        val dir = File(context.cacheDir, "print_handoff").apply { mkdirs() }
                        val out = File(dir, "vault_${item.id.take(8)}.$ext")
                        FileOutputStream(out).use { it.write(res.data) }
                        out
                    }
                    onReady(tempFile, item.mimeType)
                }
                is AppResult.Error -> localState.update { it.copy(errorMessage = res.message) }
                AppResult.Loading -> Unit
            }
        }
    }

    fun renameVaultDocument(id: String, newTitle: String) {
        viewModelScope.launch {
            val resCtx = localizedContext()
            when (val res = vaultRepository.renameDocument(id, newTitle)) {
                is AppResult.Success -> localState.update {
                    it.copy(statusMessage = resCtx.getString(CoreUiR.string.msg_vault_renamed))
                }
                is AppResult.Error -> localState.update { it.copy(errorMessage = res.message) }
                AppResult.Loading -> Unit
            }
        }
    }

    fun deleteVaultDocument(id: String) {
        viewModelScope.launch {
            val resCtx = localizedContext()
            when (val res = vaultRepository.deleteDocument(id)) {
                is AppResult.Success -> localState.update {
                    it.copy(statusMessage = resCtx.getString(CoreUiR.string.msg_vault_removed))
                }
                is AppResult.Error -> localState.update { it.copy(errorMessage = res.message) }
                AppResult.Loading -> Unit
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesDataSource.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { preferencesDataSource.setDynamicColor(enabled) }
    }

    fun setDefaultPrintDpi(dpi: Int) {
        viewModelScope.launch { preferencesDataSource.setDefaultPrintDpi(dpi) }
    }

    fun setLanguage(language: SupportedLanguage) {
        viewModelScope.launch { preferencesDataSource.setLanguage(language) }
    }

    fun clearBanner() {
        localState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private fun resolveDisplayName(uri: Uri): String {
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
        }.getOrNull()
        return queried?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
            ?: "Document_${System.currentTimeMillis()}"
    }

    private data class LocalOverlay(
        val selectedCategory: DocumentCategory? = null,
        val printHistoryFiles: List<LocalExportFileItem> = emptyList(),
        val statusMessage: String? = null,
        val errorMessage: String? = null
    )
}
