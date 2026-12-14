package com.studenthelper.app.core.ui.components

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.studenthelper.app.core.model.FileSizeConverter
import com.studenthelper.app.core.model.GoogleDriveFolderRef
import com.studenthelper.app.core.model.GoogleDriveItem
import com.studenthelper.app.core.ui.theme.ExamSaathiColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"

data class DriveUploadCandidate(
    val defaultFileName: String,
    val mimeType: String,
    val sizeBytes: Long
)

data class GoogleDriveUiModel(
    val isConnected: Boolean = false,
    val folderStack: List<GoogleDriveFolderRef> = emptyList(),
    val items: List<GoogleDriveItem> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
) {
    val currentFolder: GoogleDriveFolderRef? get() = folderStack.lastOrNull()
    val breadcrumbPath: String
        get() = if (folderStack.isEmpty()) "Google Drive" else folderStack.joinToString(" / ") { it.name }
}

/**
 * Full-screen Google Drive Storage Manager & Save-to-Drive picker.
 * Supports explicit OAuth2 consent (drive.file scope only), creating folders, navigating
 * nested folders, saving/uploading documents & images with custom names, renaming items,
 * and trashing items.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoogleDriveStorageDialog(
    uiModel: GoogleDriveUiModel,
    uploadCandidate: DriveUploadCandidate? = null,
    onAccessTokenGranted: (String) -> Unit,
    onAuthError: (String) -> Unit,
    onDisconnect: () -> Unit,
    onRefresh: () -> Unit,
    onOpenFolder: (GoogleDriveItem) -> Unit,
    onNavigateUp: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onUploadToCurrentFolder: (fileName: String) -> Unit,
    onRenameItem: (fileId: String, newName: String) -> Unit,
    onDeleteItem: (GoogleDriveItem) -> Unit,
    onDownloadItem: ((GoogleDriveItem, (File) -> Unit) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<GoogleDriveItem?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var selectedFileForAction by remember { mutableStateOf<GoogleDriveItem?>(null) }
    var uploadFileName by remember(uploadCandidate?.defaultFileName) {
        mutableStateOf(uploadCandidate?.defaultFileName.orEmpty())
    }

    val authLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            runCatching {
                val authResult = Identity.getAuthorizationClient(context)
                    .getAuthorizationResultFromIntent(result.data)
                val token = authResult.accessToken
                if (!token.isNullOrBlank()) {
                    onAccessTokenGranted(token)
                } else {
                    onAuthError("Google Drive did not return an access token. Check OAuth configuration in Google Cloud Console.")
                }
            }.onFailure { err ->
                onAuthError(err.localizedMessage ?: "Google Drive authorization failed.")
            }
        } else {
            onAuthError("Google Drive sign-in was cancelled.")
        }
    }

    fun requestDriveAuthorization() {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .build()
        Identity.getAuthorizationClient(context)
            .authorize(request)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pendingIntent = result.pendingIntent
                    if (pendingIntent != null) {
                        authLauncher.launch(IntentSenderRequest.Builder(pendingIntent).build())
                    } else {
                        onAuthError("Unable to launch Google Drive consent dialog.")
                    }
                } else {
                    val token = result.accessToken
                    if (!token.isNullOrBlank()) {
                        onAccessTokenGranted(token)
                    } else {
                        onAuthError("No Google Drive access token granted.")
                    }
                }
            }
            .addOnFailureListener { err ->
                onAuthError(
                    "Google Drive auth unavailable: ${err.localizedMessage ?: "Ensure Google Play Services is enabled and your debug SHA-1 OAuth client + Drive API are enabled in Google Cloud Console."}"
                )
            }
    }

    if (showCreateFolderDialog) {
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text("Create Folder in Google Drive") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder name (e.g. SSC CGL 2026)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = newFolderName.trim()
                        if (name.isNotEmpty()) {
                            onCreateFolder(name)
                            newFolderName = ""
                            showCreateFolderDialog = false
                        }
                    }
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(if (target.isFolder) "Rename Folder" else "Rename File") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("New name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = renameInput.trim()
                        if (clean.isNotEmpty()) {
                            onRenameItem(target.id, clean)
                            renameTarget = null
                        }
                    }
                ) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    selectedFileForAction?.let { fileItem ->
        AlertDialog(
            onDismissRequest = { selectedFileForAction = null },
            title = {
                Text(
                    text = fileItem.name,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${FileSizeConverter.formatBytes(fileItem.sizeBytes)} • ${fileItem.mimeType}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (onDownloadItem != null) {
                        Button(
                            onClick = {
                                selectedFileForAction = null
                                onDownloadItem(fileItem) { localFile ->
                                    openDownloadedDriveFile(context, localFile, fileItem.mimeType)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Open / Preview File")
                        }
                        OutlinedButton(
                            onClick = {
                                selectedFileForAction = null
                                onDownloadItem(fileItem) { localFile ->
                                    scope.launch {
                                        val msg = withContext(Dispatchers.IO) {
                                            saveCopyToPhoneDownloads(context, localFile, fileItem.name, fileItem.mimeType)
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Save Copy to Phone Downloads")
                        }
                        OutlinedButton(
                            onClick = {
                                selectedFileForAction = null
                                onDownloadItem(fileItem) { localFile ->
                                    shareDownloadedDriveFile(context, localFile, fileItem.mimeType)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Share Document / Image")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            selectedFileForAction = null
                            val url = fileItem.webViewLink ?: "https://drive.google.com/file/d/${fileItem.id}/view"
                            SafeExternalUrlLauncher.openUrl(context, url)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open in Google Drive App")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedFileForAction = null }) {
                    Text("Close")
                }
            }
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = if (uploadCandidate != null) "Save to Google Drive" else "Google Drive Storage",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = uiModel.breadcrumbPath,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Close Google Drive"
                            )
                        }
                    },
                    actions = {
                        if (uiModel.isConnected) {
                            IconButton(onClick = { showCreateFolderDialog = true }) {
                                Icon(
                                    imageVector = Icons.Outlined.CreateNewFolder,
                                    contentDescription = "Create folder"
                                )
                            }
                            IconButton(onClick = onRefresh) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Refresh Drive folder"
                                )
                            }
                            IconButton(onClick = onDisconnect) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudOff,
                                    contentDescription = "Disconnect Google Drive"
                                )
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (uiModel.isBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                uiModel.errorMessage?.let { error ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = ExamSaathiColors.ErrorRedContainer,
                        contentColor = ExamSaathiColors.ErrorRed
                    ) {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        )
                    }
                }

                uiModel.statusMessage?.let { status ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = ExamSaathiColors.VerifiedGreenContainer,
                        contentColor = ExamSaathiColors.VerifiedGreen
                    ) {
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        )
                    }
                }

                if (!uiModel.isConnected) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudDone,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(30.dp)
                                )
                                Text(
                                    text = "Connect Your Google Drive (Optional)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "Explicit Consent: StudentHelper requests only the privacy-scoped 'drive.file' permission. It can ONLY access folders and files you create or save from StudentHelper — never your other Google Drive files. Nothing is uploaded automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = ::requestDriveAuthorization,
                                enabled = !uiModel.isBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Authorize & Connect Google Drive")
                            }
                        }
                    }
                } else {
                    // Pending upload box (save image/document into current folder with custom rename)
                    if (uploadCandidate != null) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Save into: ${uiModel.breadcrumbPath}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Size: ${FileSizeConverter.formatBytes(uploadCandidate.sizeBytes)} • ${uploadCandidate.mimeType}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                OutlinedTextField(
                                    value = uploadFileName,
                                    onValueChange = { uploadFileName = it },
                                    label = { Text("File Name (rename before saving)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { showCreateFolderDialog = true },
                                        enabled = !uiModel.isBusy,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("New Folder")
                                    }
                                    Button(
                                        onClick = {
                                            val finalName = uploadFileName.trim().ifEmpty { uploadCandidate.defaultFileName }
                                            onUploadToCurrentFolder(finalName)
                                        },
                                        enabled = !uiModel.isBusy,
                                        modifier = Modifier.weight(1.2f)
                                    ) {
                                        Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Save Here")
                                    }
                                }
                            }
                        }
                    }

                    // Folder navigation bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (uiModel.folderStack.size > 1) {
                            OutlinedButton(onClick = onNavigateUp, enabled = !uiModel.isBusy) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Up Folder")
                            }
                        } else {
                            Text(
                                text = "Folders & Files (${uiModel.items.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (uploadCandidate == null) {
                            OutlinedButton(
                                onClick = { showCreateFolderDialog = true },
                                enabled = !uiModel.isBusy
                            ) {
                                Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("New Folder")
                            }
                        }
                    }

                    if (uiModel.items.isEmpty() && !uiModel.isBusy) {
                        EmptyStateView(
                            title = "This Drive folder is empty",
                            subtitle = "Create a subfolder (e.g., SSC, UPSC, Certificates) or save documents and images here."
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(uiModel.items, key = { it.id }) { item ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !uiModel.isBusy) {
                                            if (item.isFolder) {
                                                onOpenFolder(item)
                                            } else {
                                                selectedFileForAction = item
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = when {
                                                item.isFolder -> Icons.Outlined.Folder
                                                item.isImage -> Icons.Outlined.Image
                                                item.isPdf -> Icons.Outlined.PictureAsPdf
                                                else -> Icons.Outlined.Description
                                            },
                                            contentDescription = null,
                                            tint = if (item.isFolder) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.secondary
                                            },
                                            modifier = Modifier.size(26.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (item.isFolder) {
                                                    "Folder • Tap to open"
                                                } else {
                                                    "${FileSizeConverter.formatBytes(item.sizeBytes)} • Tap to open or download"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                renameTarget = item
                                                renameInput = item.name
                                            },
                                            enabled = !uiModel.isBusy
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DriveFileRenameOutline,
                                                contentDescription = "Rename ${item.name}"
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteItem(item) },
                                            enabled = !uiModel.isBusy
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = "Delete ${item.name}"
                                            )
                                        }
                                    }
                                }
                            }
                            item { Spacer(modifier = Modifier.height(12.dp)) }
                        }
                    }
                }
            }
        }
    }
}

private fun openDownloadedDriveFile(context: Context, file: File, mimeType: String) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(viewIntent, "Open ${file.name}"))
    }.onFailure {
        Toast.makeText(context, "No viewer app found for ${file.name}. Try 'Share' or 'Open in Google Drive'.", Toast.LENGTH_LONG).show()
    }
}

private fun shareDownloadedDriveFile(context: Context, file: File, mimeType: String) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share ${file.name}"))
    }.onFailure {
        Toast.makeText(context, "Unable to share ${file.name}.", Toast.LENGTH_SHORT).show()
    }
}

private fun saveCopyToPhoneDownloads(
    context: Context,
    sourceFile: File,
    displayName: String,
    mimeType: String
): String {
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/StudentHelper")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create file in Downloads")
            resolver.openOutputStream(itemUri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            "Saved to Downloads/StudentHelper/$displayName"
        } else {
            val downloadsDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "StudentHelper"
            ).apply { mkdirs() }
            val dest = File(downloadsDir, displayName)
            sourceFile.copyTo(dest, overwrite = true)
            "Saved to Downloads/StudentHelper/$displayName"
        }
    }.getOrElse { err ->
        "Save to Downloads failed: ${err.localizedMessage ?: "unknown error"}"
    }
}

