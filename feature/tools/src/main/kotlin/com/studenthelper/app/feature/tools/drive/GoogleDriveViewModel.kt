package com.studenthelper.app.feature.tools.drive

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.GoogleDriveRepository
import com.studenthelper.app.core.model.GoogleDriveItem
import com.studenthelper.app.core.ui.components.GoogleDriveUiModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class GoogleDriveViewModel @Inject constructor(
    private val repository: GoogleDriveRepository
) : ViewModel() {

    private val localAuthError = MutableStateFlow<String?>(null)

    val uiModel: StateFlow<GoogleDriveUiModel> = combine(
        repository.sessionState,
        localAuthError
    ) { session, authErr ->
        GoogleDriveUiModel(
            isConnected = session.isConnected,
            folderStack = session.folderStack,
            items = session.items,
            isBusy = session.isBusy,
            statusMessage = session.statusMessage,
            errorMessage = authErr ?: session.errorMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GoogleDriveUiModel()
    )

    fun onAccessTokenGranted(token: String) {
        localAuthError.value = null
        viewModelScope.launch {
            repository.onAuthorized(token)
        }
    }

    fun onAuthError(message: String) {
        localAuthError.value = message
    }

    fun disconnect() {
        localAuthError.value = null
        repository.disconnect()
    }

    fun refresh() {
        localAuthError.value = null
        viewModelScope.launch { repository.refreshCurrentFolder() }
    }

    fun openFolder(folder: GoogleDriveItem) {
        localAuthError.value = null
        viewModelScope.launch { repository.openFolder(folder) }
    }

    fun navigateUp() {
        localAuthError.value = null
        viewModelScope.launch { repository.navigateUp() }
    }

    fun createFolder(name: String) {
        localAuthError.value = null
        viewModelScope.launch { repository.createFolder(name) }
    }

    fun uploadFile(file: File, desiredName: String, mimeType: String) {
        localAuthError.value = null
        viewModelScope.launch {
            repository.uploadFileToCurrentFolder(file, desiredName, mimeType)
        }
    }

    fun uploadUri(context: Context, uri: Uri, desiredName: String, mimeType: String) {
        localAuthError.value = null
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }
            if (bytes == null) {
                localAuthError.value = "Unable to read local file for Google Drive upload."
                return@launch
            }
            repository.uploadBytesToCurrentFolder(desiredName, mimeType, bytes)
        }
    }

    fun renameItem(fileId: String, newName: String) {
        localAuthError.value = null
        viewModelScope.launch { repository.renameItem(fileId, newName) }
    }

    fun deleteItem(item: GoogleDriveItem) {
        localAuthError.value = null
        viewModelScope.launch { repository.deleteItem(item) }
    }

    fun downloadFile(context: Context, item: GoogleDriveItem, onDownloaded: (File) -> Unit) {
        localAuthError.value = null
        viewModelScope.launch {
            when (val result = repository.downloadFileToCache(item, context.cacheDir)) {
                is AppResult.Success -> withContext(Dispatchers.Main) { onDownloaded(result.data) }
                is AppResult.Error -> localAuthError.value = result.message
                AppResult.Loading -> Unit
            }
        }
    }
}
