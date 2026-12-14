package com.studenthelper.app.core.data

import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.model.GoogleDriveFolderRef
import com.studenthelper.app.core.model.GoogleDriveItem
import com.studenthelper.app.core.network.GoogleDriveRestClient
import com.studenthelper.app.core.network.GoogleDriveUnauthorizedException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class GoogleDriveSessionState(
    val isConnected: Boolean = false,
    val folderStack: List<GoogleDriveFolderRef> = emptyList(),
    val items: List<GoogleDriveItem> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val currentFolder: GoogleDriveFolderRef? get() = folderStack.lastOrNull()
}

/**
 * Opt-in Google Drive storage repository.
 * Access token is kept strictly in memory (never logged, never shared with analytics/ads),
 * and uploads only happen when the user explicitly chooses "Save to Google Drive".
 */
@Singleton
class GoogleDriveRepository @Inject constructor(
    private val driveClient: GoogleDriveRestClient
) {
    @Volatile
    private var accessToken: String? = null

    private val _sessionState = MutableStateFlow(GoogleDriveSessionState())
    val sessionState: StateFlow<GoogleDriveSessionState> = _sessionState.asStateFlow()

    suspend fun onAuthorized(token: String): AppResult<GoogleDriveFolderRef> {
        accessToken = token
        _sessionState.update {
            it.copy(
                isConnected = true,
                isBusy = true,
                errorMessage = null,
                statusMessage = "Connecting to Google Drive…"
            )
        }
        return try {
            val root = driveClient.ensureRootFolder(token)
            val items = driveClient.listItems(token, root.id)
            _sessionState.update {
                it.copy(
                    isConnected = true,
                    folderStack = listOf(root),
                    items = items,
                    isBusy = false,
                    statusMessage = "Connected to Google Drive / ${root.name}",
                    errorMessage = null
                )
            }
            AppResult.Success(root)
        } catch (t: Throwable) {
            handleError(t)
        }
    }

    fun disconnect() {
        accessToken = null
        _sessionState.value = GoogleDriveSessionState(
            isConnected = false,
            statusMessage = "Disconnected from Google Drive."
        )
    }

    suspend fun refreshCurrentFolder(): AppResult<List<GoogleDriveItem>> {
        val token = accessToken ?: return AppResult.Error("Please connect Google Drive first.")
        val current = _sessionState.value.currentFolder
        _sessionState.update { it.copy(isBusy = true, errorMessage = null) }
        return try {
            val folder = current ?: driveClient.ensureRootFolder(token)
            val stack = if (current == null) listOf(folder) else _sessionState.value.folderStack
            val items = driveClient.listItems(token, folder.id)
            _sessionState.update {
                it.copy(
                    folderStack = stack,
                    items = items,
                    isBusy = false,
                    errorMessage = null
                )
            }
            AppResult.Success(items)
        } catch (t: Throwable) {
            handleError(t)
        }
    }

    suspend fun openFolder(folder: GoogleDriveItem): AppResult<List<GoogleDriveItem>> {
        if (!folder.isFolder) return AppResult.Error("Selected item is not a folder.")
        val token = accessToken ?: return AppResult.Error("Please connect Google Drive first.")
        _sessionState.update { it.copy(isBusy = true, errorMessage = null) }
        return try {
            val items = driveClient.listItems(token, folder.id)
            _sessionState.update {
                it.copy(
                    folderStack = it.folderStack + GoogleDriveFolderRef(folder.id, folder.name),
                    items = items,
                    isBusy = false,
                    statusMessage = "Opened ${folder.name}",
                    errorMessage = null
                )
            }
            AppResult.Success(items)
        } catch (t: Throwable) {
            handleError(t)
        }
    }

    suspend fun navigateUp(): AppResult<List<GoogleDriveItem>> {
        val stack = _sessionState.value.folderStack
        if (stack.size <= 1) return AppResult.Success(_sessionState.value.items)
        val token = accessToken ?: return AppResult.Error("Please connect Google Drive first.")
        val parentStack = stack.dropLast(1)
        val target = parentStack.last()
        _sessionState.update { it.copy(isBusy = true, errorMessage = null) }
        return try {
            val items = driveClient.listItems(token, target.id)
            _sessionState.update {
                it.copy(
                    folderStack = parentStack,
                    items = items,
                    isBusy = false,
                    errorMessage = null
                )
            }
            AppResult.Success(items)
        } catch (t: Throwable) {
            handleError(t)
        }
    }

    suspend fun createFolder(folderName: String): AppResult<GoogleDriveItem> {
        val token = accessToken ?: return AppResult.Error("Please connect Google Drive first.")
        val parent = _sessionState.value.currentFolder
            ?: return AppResult.Error("Root folder not loaded yet.")
        val clean = folderName.trim()
        if (clean.isEmpty()) return AppResult.Error("Enter a folder name.")

        _sessionState.update { it.copy(isBusy = true, errorMessage = null) }
        return try {
            val created = driveClient.createFolder(token, parent.id, clean)
            val refreshed = driveClient.listItems(token, parent.id)
            _sessionState.update {
                it.copy(
                    items = refreshed,
                    isBusy = false,
                    statusMessage = "Created folder '${created.name}'",
                    errorMessage = null
                )
            }
            AppResult.Success(created)
        } catch (t: Throwable) {
            handleError(t)
        }
    }

    suspend fun uploadBytesToCurrentFolder(
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): AppResult<GoogleDriveItem> {
        val token = accessToken ?: return AppResult.Error("Please connect Google Drive first.")
        val parent = _sessionState.value.currentFolder
            ?: return AppResult.Error("Root folder not loaded yet.")
        _sessionState.update {
            it.copy(isBusy = true, errorMessage = null, statusMessage = "Uploading $fileName…")
        }
        return try {
            val uploaded = driveClient.uploadFile(
                accessToken = token,
                parentFolderId = parent.id,
                fileName = fileName,
                mimeType = mimeType,
                bytes = bytes
            )
            val refreshed = driveClient.listItems(token, parent.id)
            _sessionState.update {
                it.copy(
                    items = refreshed,
                    isBusy = false,
                    statusMessage = "Saved '${uploaded.name}' to Google Drive / ${parent.name}",
                    errorMessage = null
                )
            }
            AppResult.Success(uploaded)
        } catch (t: Throwable) {
            handleError(t)
        }
    }

    suspend fun uploadFileToCurrentFolder(
        file: File,
        desiredName: String,
        mimeType: String
    ): AppResult<GoogleDriveItem> {
        if (!file.exists()) return AppResult.Error("Local file not found: ${file.name}")
        return uploadBytesToCurrentFolder(
            fileName = desiredName,
            mimeType = mimeType,
            bytes = file.readBytes()
        )
    }

    suspend fun renameItem(fileId: String, newName: String): AppResult<GoogleDriveItem> {
        val token = accessToken ?: return AppResult.Error("Please connect Google Drive first.")
        val parent = _sessionState.value.currentFolder
            ?: return AppResult.Error("Root folder not loaded yet.")
        val clean = newName.trim()
        if (clean.isEmpty()) return AppResult.Error("File name cannot be empty.")

        _sessionState.update { it.copy(isBusy = true, errorMessage = null) }
        return try {
            val renamed = driveClient.renameItem(token, fileId, clean)
            val refreshed = driveClient.listItems(token, parent.id)
            _sessionState.update {
                it.copy(
                    items = refreshed,
                    isBusy = false,
                    statusMessage = "Renamed to '${renamed.name}'",
                    errorMessage = null
                )
            }
            AppResult.Success(renamed)
        } catch (t: Throwable) {
            handleError(t)
        }
    }

    suspend fun deleteItem(item: GoogleDriveItem): AppResult<Unit> {
        val token = accessToken ?: return AppResult.Error("Please connect Google Drive first.")
        val parent = _sessionState.value.currentFolder
            ?: return AppResult.Error("Root folder not loaded yet.")

        _sessionState.update { it.copy(isBusy = true, errorMessage = null) }
        return try {
            driveClient.trashItem(token, item.id)
            val refreshed = driveClient.listItems(token, parent.id)
            _sessionState.update {
                it.copy(
                    items = refreshed,
                    isBusy = false,
                    statusMessage = "Moved '${item.name}' to Google Drive Trash",
                    errorMessage = null
                )
            }
            AppResult.Success(Unit)
        } catch (t: Throwable) {
            handleError(t)
        }
    }

    suspend fun downloadFileBytes(fileId: String): AppResult<ByteArray> {
        val token = accessToken ?: return AppResult.Error("Please connect Google Drive first.")
        return try {
            AppResult.Success(driveClient.downloadFile(token, fileId))
        } catch (t: Throwable) {
            handleError(t)
        }
    }

    suspend fun downloadFileToCache(item: GoogleDriveItem, cacheDir: File): AppResult<File> {
        val token = accessToken ?: return AppResult.Error("Please connect Google Drive first.")
        _sessionState.update {
            it.copy(isBusy = true, errorMessage = null, statusMessage = "Downloading '${item.name}'…")
        }
        return try {
            val bytes = driveClient.downloadFile(token, item.id)
            val targetDir = File(cacheDir, "drive_downloads").apply { mkdirs() }
            val safeName = item.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "drive_file_${item.id}" }
            val outFile = File(targetDir, safeName)
            outFile.writeBytes(bytes)
            _sessionState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = "Ready: '${item.name}'",
                    errorMessage = null
                )
            }
            AppResult.Success(outFile)
        } catch (t: Throwable) {
            handleError(t)
        }
    }

    fun clearMessages() {
        _sessionState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private fun <T> handleError(t: Throwable): AppResult<T> {
        val unauthorized = t is GoogleDriveUnauthorizedException
        if (unauthorized) {
            accessToken = null
        }
        val msg = t.localizedMessage ?: "Google Drive operation failed."
        _sessionState.update {
            it.copy(
                isConnected = if (unauthorized) false else it.isConnected,
                isBusy = false,
                errorMessage = msg
            )
        }
        return AppResult.Error(msg, t)
    }
}
