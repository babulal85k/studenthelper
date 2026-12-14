package com.studenthelper.app.feature.profile

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.model.ApplicationStatus
import com.studenthelper.app.core.model.AuthorityCategory
import com.studenthelper.app.core.model.DocumentCategory
import com.studenthelper.app.core.model.DocumentVaultItem
import com.studenthelper.app.core.model.EligibilityDecision
import com.studenthelper.app.core.model.EligibilityResult
import com.studenthelper.app.core.model.FileSizeConverter
import com.studenthelper.app.core.model.IndianStatesRegistry
import com.studenthelper.app.core.model.QualificationLevel
import com.studenthelper.app.core.model.ReservationCategory
import com.studenthelper.app.core.model.StudentProfile
import com.studenthelper.app.core.model.SupportedLanguage
import com.studenthelper.app.core.model.TrackedApplication
import com.studenthelper.app.core.ui.components.CropAspectOption
import com.studenthelper.app.core.ui.components.DriveUploadCandidate
import com.studenthelper.app.core.ui.components.EmptyStateView
import com.studenthelper.app.core.ui.components.GoogleDriveStorageDialog
import com.studenthelper.app.core.ui.components.ImageCropDialog
import com.studenthelper.app.core.ui.components.ImageCropUtils
import com.studenthelper.app.core.ui.components.OfficialDisclaimerBanner
import com.studenthelper.app.core.ui.components.SafeExternalUrlLauncher
import com.studenthelper.app.core.ui.components.SmartCameraCaptureDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class PendingVaultImageCrop(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val category: DocumentCategory
)

@Composable
fun ProfileRoute(
    selectedLanguage: SupportedLanguage,
    onLanguageSelected: (SupportedLanguage) -> Unit,
    onOpenRecruitment: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    ProfileScreen(
        uiState = uiState,
        selectedLanguage = selectedLanguage,
        onLanguageSelected = onLanguageSelected,
        onSelectTab = viewModel::selectTab,
        onSaveProfile = viewModel::saveProfile,
        onSelectVaultCategory = viewModel::selectVaultCategory,
        onImportVaultDocument = viewModel::importVaultDocument,
        onRenameVaultDocument = viewModel::renameVaultDocument,
        onDeleteVaultDocument = viewModel::deleteVaultDocument,
        onDecryptVaultDocument = viewModel::decryptDocumentForExport,
        onUpdateEligibilityForm = viewModel::updateEligibilityForm,
        onRunEligibility = {
            val rec = uiState.availableRecruitments.firstOrNull {
                it.id == uiState.eligibilityForm.selectedRecruitmentId
            }
            viewModel.evaluateEligibility(uiState.profile, rec)
        },
        onUpdateApplicationStatus = viewModel::updateApplicationStatus,
        onToggleChecklistItem = viewModel::toggleChecklistItem,
        onRemoveTrackedApplication = viewModel::removeTrackedApplication,
        onOpenRecruitment = onOpenRecruitment,
        onClearMessages = viewModel::clearMessages,
        modifier = modifier
    )
}

@Composable
fun ProfileScreen(
    uiState: ProfileUiState,
    selectedLanguage: SupportedLanguage,
    onLanguageSelected: (SupportedLanguage) -> Unit,
    onSelectTab: (ProfileTab) -> Unit,
    onSaveProfile: (
        String, String?, String?, SupportedLanguage, String?, String,
        List<AuthorityCategory>, ReservationCategory?, Boolean
    ) -> Unit,
    onSelectVaultCategory: (DocumentCategory?) -> Unit,
    onImportVaultDocument: (String, DocumentCategory, String, ByteArray) -> Unit,
    onRenameVaultDocument: (String, String) -> Unit,
    onDeleteVaultDocument: (String) -> Unit,
    onDecryptVaultDocument: suspend (String) -> AppResult<ByteArray>,
    onUpdateEligibilityForm: ((CustomEligibilityForm) -> CustomEligibilityForm) -> Unit,
    onRunEligibility: () -> Unit,
    onUpdateApplicationStatus: (String, ApplicationStatus) -> Unit,
    onToggleChecklistItem: (String, String) -> Unit,
    onRemoveTrackedApplication: (String) -> Unit,
    onOpenRecruitment: (String) -> Unit,
    onClearMessages: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = uiState.activeTab.ordinal) {
            ProfileTab.entries.forEach { tab ->
                Tab(
                    selected = tab == uiState.activeTab,
                    onClick = { onSelectTab(tab) },
                    text = { Text(tab.label, maxLines = 1) }
                )
            }
        }

        uiState.statusMessage?.let { msg ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClearMessages) { Text("OK") }
                }
            }
        }

        uiState.errorMessage?.let { err ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClearMessages) { Text("Dismiss") }
                }
            }
        }

        when (uiState.activeTab) {
            ProfileTab.PROFILE -> StudentProfileTab(
                profile = uiState.profile,
                selectedLanguage = selectedLanguage,
                onLanguageSelected = onLanguageSelected,
                onSaveProfile = onSaveProfile
            )

            ProfileTab.VAULT -> DocumentVaultTab(
                documents = uiState.documents,
                selectedCategory = uiState.selectedVaultCategory,
                onSelectCategory = onSelectVaultCategory,
                onImportDocument = onImportVaultDocument,
                onRenameDocument = onRenameVaultDocument,
                onDeleteDocument = onDeleteVaultDocument,
                onDecryptDocument = onDecryptVaultDocument
            )

            ProfileTab.ELIGIBILITY -> EligibilityCheckerTab(
                uiState = uiState,
                onUpdateForm = onUpdateEligibilityForm,
                onRunEligibility = onRunEligibility
            )

            ProfileTab.TRACKER -> SavedTrackerTab(
                trackedApplications = uiState.trackedApplications,
                onUpdateStatus = onUpdateApplicationStatus,
                onToggleChecklist = onToggleChecklistItem,
                onRemove = onRemoveTrackedApplication,
                onOpenRecruitment = onOpenRecruitment
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudentProfileTab(
    profile: StudentProfile,
    selectedLanguage: SupportedLanguage,
    onLanguageSelected: (SupportedLanguage) -> Unit,
    onSaveProfile: (
        String, String?, String?, SupportedLanguage, String?, String,
        List<AuthorityCategory>, ReservationCategory?, Boolean
    ) -> Unit
) {
    var fullName by rememberSaveable(profile.fullName) { mutableStateOf(profile.fullName) }
    var dobIso by rememberSaveable(profile.dateOfBirthIso) { mutableStateOf(profile.dateOfBirthIso.orEmpty()) }
    var domicileState by rememberSaveable(profile.domicileStateCode) {
        mutableStateOf(profile.domicileStateCode.orEmpty())
    }
    var highestQualification by rememberSaveable(profile.highestQualification) {
        mutableStateOf(profile.highestQualification.orEmpty())
    }
    var qualificationsCsv by rememberSaveable(profile.qualifications) {
        mutableStateOf(profile.qualifications.joinToString(", "))
    }
    var selectedCategory by remember(profile.category) { mutableStateOf(profile.category) }
    var selectedInterests by remember(profile.examInterests) { mutableStateOf(profile.examInterests.toSet()) }
    var notificationsEnabled by remember(profile.notificationsEnabled) {
        mutableStateOf(profile.notificationsEnabled)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Student Profile (Local-First)",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "All fields are optional and stored locally on your device. No Aadhaar, PAN, or account is required to browse public recruitments or use offline tools.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = fullName,
            onValueChange = { fullName = it },
            label = { Text("Full Name") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        OutlinedTextField(
            value = dobIso,
            onValueChange = { dobIso = it },
            label = { Text("Date of Birth (YYYY-MM-DD, for eligibility check)") },
            placeholder = { Text("e.g. 2000-08-15") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        Text("Domicile State / UT", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IndianStatesRegistry.allRegions.filter { it.code != "IN" }.take(12).forEach { state ->
                FilterChip(
                    selected = domicileState.equals(state.code, ignoreCase = true),
                    onClick = {
                        domicileState = if (domicileState.equals(state.code, ignoreCase = true)) "" else state.code
                    },
                    label = { Text("${state.code} · ${state.name}") }
                )
            }
        }
        OutlinedTextField(
            value = domicileState,
            onValueChange = { domicileState = it.uppercase().take(4) },
            label = { Text("Or enter 2-letter State/UT code (e.g. CG, UP, MH, TN)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        OutlinedTextField(
            value = highestQualification,
            onValueChange = { highestQualification = it },
            label = { Text("Highest Education (e.g. Graduate, 12th Pass, B.Tech)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        OutlinedTextField(
            value = qualificationsCsv,
            onValueChange = { qualificationsCsv = it },
            label = { Text("Additional Qualifications / Degrees (comma-separated)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        Text("Reservation Category (Voluntary — for age relaxation only)", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = selectedCategory == null,
                onClick = { selectedCategory = null },
                label = { Text("Prefer not to say") }
            )
            ReservationCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat.name.replace('_', ' ')) }
                )
            }
        }

        Text("Examination Interests", style = MaterialTheme.typography.labelLarge)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AuthorityCategory.entries.forEach { interest ->
                val isSelected = interest in selectedInterests
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        selectedInterests = if (isSelected) selectedInterests - interest else selectedInterests + interest
                    },
                    label = { Text(interest.name.replace('_', ' ')) }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Deadline & Admit Card Reminders", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = notificationsEnabled, onCheckedChange = { notificationsEnabled = it })
        }

        Button(
            onClick = {
                onSaveProfile(
                    fullName,
                    dobIso,
                    domicileState,
                    selectedLanguage,
                    highestQualification,
                    qualificationsCsv,
                    selectedInterests.toList(),
                    selectedCategory,
                    notificationsEnabled
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Text("Save Student Profile")
        }

        Text("App Language (14 Indian Languages)", style = MaterialTheme.typography.titleMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SupportedLanguage.entries.forEach { language ->
                FilterChip(
                    selected = language == selectedLanguage,
                    onClick = { onLanguageSelected(language) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    label = { Text("${language.nativeName} (${language.englishName})") }
                )
            }
        }

        OfficialDisclaimerBanner()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DocumentVaultTab(
    documents: List<DocumentVaultItem>,
    selectedCategory: DocumentCategory?,
    onSelectCategory: (DocumentCategory?) -> Unit,
    onImportDocument: (String, DocumentCategory, String, ByteArray) -> Unit,
    onRenameDocument: (String, String) -> Unit,
    onDeleteDocument: (String) -> Unit,
    onDecryptDocument: suspend (String) -> AppResult<ByteArray>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val driveViewModel: VaultDriveViewModel = hiltViewModel()
    val driveUiModel by driveViewModel.uiModel.collectAsStateWithLifecycle()
    var importCategory by remember { mutableStateOf(DocumentCategory.EDUCATIONAL_CERTIFICATE) }
    var renameTarget by remember { mutableStateOf<DocumentVaultItem?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var pendingExportDoc by remember { mutableStateOf<DocumentVaultItem?>(null) }
    var showDriveBrowser by remember { mutableStateOf(false) }
    var pendingDriveBackupDoc by remember { mutableStateOf<DocumentVaultItem?>(null) }
    var showSmartCamera by rememberSaveable { mutableStateOf(false) }
    var pendingImageCrop by remember { mutableStateOf<PendingVaultImageCrop?>(null) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showSmartCamera = true
        }
    }

    if (showDriveBrowser || pendingDriveBackupDoc != null) {
        val backupDoc = pendingDriveBackupDoc
        val defaultExt = when {
            backupDoc?.mimeType?.contains("pdf", true) == true -> "pdf"
            backupDoc?.mimeType?.contains("png", true) == true -> "png"
            else -> "jpg"
        }
        GoogleDriveStorageDialog(
            uiModel = driveUiModel,
            uploadCandidate = backupDoc?.let {
                DriveUploadCandidate(
                    defaultFileName = FileSizeConverter.normalizeFileName(it.title, defaultExt),
                    mimeType = it.mimeType,
                    sizeBytes = it.sizeBytes
                )
            },
            onAccessTokenGranted = driveViewModel::onAccessTokenGranted,
            onAuthError = driveViewModel::onAuthError,
            onDisconnect = driveViewModel::disconnect,
            onRefresh = driveViewModel::refresh,
            onOpenFolder = driveViewModel::openFolder,
            onNavigateUp = driveViewModel::navigateUp,
            onCreateFolder = driveViewModel::createFolder,
            onUploadToCurrentFolder = { desiredName ->
                val target = backupDoc ?: return@GoogleDriveStorageDialog
                scope.launch {
                    when (val decrypted = onDecryptDocument(target.id)) {
                        is AppResult.Success -> {
                            val finalName = FileSizeConverter.normalizeFileName(desiredName, defaultExt)
                            driveViewModel.uploadBytes(finalName, target.mimeType, decrypted.data)
                        }
                        is AppResult.Error -> {
                            driveViewModel.onAuthError(decrypted.message)
                        }
                        AppResult.Loading -> Unit
                    }
                }
            },
            onRenameItem = driveViewModel::renameItem,
            onDeleteItem = driveViewModel::deleteItem,
            onDownloadItem = { item, onReady -> driveViewModel.downloadFile(context, item, onReady) },
            onDismiss = {
                showDriveBrowser = false
                pendingDriveBackupDoc = null
            }
        )
    }

    if (showSmartCamera) {
        SmartCameraCaptureDialog(
            title = "Vault Camera (${importCategory.displayName})",
            onPhotoCaptured = { capturedUri ->
                showSmartCamera = false
                pendingImageCrop = PendingVaultImageCrop(
                    uri = capturedUri,
                    displayName = "${importCategory.displayName}_${System.currentTimeMillis()}.jpg",
                    mimeType = "image/jpeg",
                    category = importCategory
                )
            },
            onDismiss = { showSmartCamera = false }
        )
    }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val (mimeType, displayName) = withContext(Dispatchers.IO) {
                    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    val name = queryDisplayName(context.contentResolver, uri) ?: "Imported Document"
                    mime to name
                }
                if (mimeType.startsWith("image/")) {
                    pendingImageCrop = PendingVaultImageCrop(
                        uri = uri,
                        displayName = displayName,
                        mimeType = mimeType,
                        category = importCategory
                    )
                } else {
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }
                    if (bytes != null) {
                        onImportDocument(displayName, importCategory, mimeType, bytes)
                    }
                }
            }
        }
    }

    pendingImageCrop?.let { pending ->
        val defaultAspect = when (pending.category) {
            DocumentCategory.PHOTOGRAPH -> CropAspectOption.PASSPORT
            DocumentCategory.SIGNATURE -> CropAspectOption.SIGNATURE
            else -> CropAspectOption.FREE
        }
        ImageCropDialog(
            imageUri = pending.uri,
            initialAspectOption = defaultAspect,
            title = "Crop ${pending.category.displayName}",
            onApplyCrop = { result ->
                pendingImageCrop = null
                scope.launch {
                    runCatching {
                        ImageCropUtils.cropImageUriToJpegBytes(
                            context = context,
                            sourceUri = result.sourceUri,
                            cropBounds = result.cropBounds,
                            rotationDegrees = result.rotationDegrees,
                            quad = result.quad
                        )
                    }.onSuccess { croppedBytes ->
                        onImportDocument(pending.displayName, pending.category, "image/jpeg", croppedBytes)
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.localizedMessage ?: "Failed to crop image",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onUseOriginal = { originalUri ->
                pendingImageCrop = null
                scope.launch {
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(originalUri)?.use { it.readBytes() }
                    }
                    if (bytes != null) {
                        onImportDocument(pending.displayName, pending.category, pending.mimeType, bytes)
                    }
                }
            },
            onDismiss = { pendingImageCrop = null }
        )
    }

    val exportDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destUri: Uri? ->
        val doc = pendingExportDoc
        pendingExportDoc = null
        if (destUri != null && doc != null) {
            scope.launch {
                val res = onDecryptDocument(doc.id)
                if (res is AppResult.Success) {
                    val writeResult = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openOutputStream(destUri)?.use { out ->
                                out.write(res.data)
                            } ?: error("Unable to open destination file.")
                        }
                    }
                    if (writeResult.isSuccess) {
                        Toast.makeText(context, "Exported ${doc.title}", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(
                            context,
                            writeResult.exceptionOrNull()?.localizedMessage ?: "Export failed.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Lock, contentDescription = null)
                    Column {
                        Text(
                            text = "Android Keystore Encrypted Vault",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Files are AES-256-GCM encrypted locally. Zero automatic cloud upload. Never sent to analytics or ads.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        item {
            Text("Import into Category", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 6.dp)
            ) {
                DocumentCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = importCategory == cat,
                        onClick = { importCategory = cat },
                        label = { Text(cat.displayName) }
                    )
                }
            }
            Row(
                modifier = Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            showSmartCamera = true
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Camera")
                }
                Button(
                    onClick = { openDocLauncher.launch(arrayOf("image/*", "application/pdf")) },
                    modifier = Modifier
                        .weight(1.4f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Folder (${importCategory.displayName})")
                }
            }
            OutlinedButton(
                onClick = { showDriveBrowser = true },
                modifier = Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Google Drive Storage (Folders & Rename)")
            }
        }

        item {
            Text("Filter Vault", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 6.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { onSelectCategory(null) },
                    label = { Text("All") }
                )
                DocumentCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { onSelectCategory(cat) },
                        label = { Text(cat.displayName) }
                    )
                }
            }
        }

        if (documents.isEmpty()) {
            item {
                EmptyStateView(
                    title = "No encrypted documents yet",
                    subtitle = "Import photographs, signatures, or certificates to keep them encrypted locally for fast form uploads."
                )
            }
        } else {
            items(documents, key = { it.id }) { doc ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(doc.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "${doc.category.displayName} · ${FileSizeConverter.formatBytes(doc.sizeBytes)} · ${doc.mimeType}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row {
                            IconButton(onClick = { pendingDriveBackupDoc = doc }) {
                                Icon(Icons.Outlined.CloudUpload, contentDescription = "Save to Google Drive")
                            }
                            IconButton(onClick = {
                                renameTarget = doc
                                renameInput = doc.title
                            }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Rename")
                            }
                            IconButton(onClick = {
                                pendingExportDoc = doc
                                exportDocLauncher.launch(doc.title)
                            }) {
                                Icon(Icons.Outlined.Download, contentDescription = "Export decrypted copy")
                            }
                            IconButton(onClick = { onDeleteDocument(doc.id) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Delete")
                            }
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Document") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("New Title") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameDocument(target.id, renameInput)
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EligibilityCheckerTab(
    uiState: ProfileUiState,
    onUpdateForm: ((CustomEligibilityForm) -> CustomEligibilityForm) -> Unit,
    onRunEligibility: () -> Unit
) {
    val form = uiState.eligibilityForm
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Deterministic Eligibility Engine",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Uses your saved Profile DOB (${uiState.profile.dateOfBirthIso ?: "not set"}), Education (${uiState.profile.highestQualification ?: "not set"}), State (${uiState.profile.domicileStateCode ?: "not set"}), and optional Category (${uiState.profile.category?.name ?: "none"}).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (uiState.availableRecruitments.isNotEmpty()) {
            Text("Check Against Verified Recruitment (or Custom)", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = form.selectedRecruitmentId == null,
                    onClick = { onUpdateForm { it.copy(selectedRecruitmentId = null) } },
                    label = { Text("Custom Rules") }
                )
                uiState.availableRecruitments.take(8).forEach { rec ->
                    FilterChip(
                        selected = form.selectedRecruitmentId == rec.id,
                        onClick = { onUpdateForm { it.copy(selectedRecruitmentId = rec.id) } },
                        label = { Text("${rec.authorityCode}: ${rec.referenceNumber}") }
                    )
                }
            }
        }

        if (form.selectedRecruitmentId == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = form.minAgeInput,
                    onValueChange = { v -> onUpdateForm { it.copy(minAgeInput = v.filter(Char::isDigit).take(2)) } },
                    label = { Text("Min Age") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                OutlinedTextField(
                    value = form.maxAgeInput,
                    onValueChange = { v -> onUpdateForm { it.copy(maxAgeInput = v.filter(Char::isDigit).take(2)) } },
                    label = { Text("Base Max Age") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
            }
            OutlinedTextField(
                value = form.cutoffDateIso,
                onValueChange = { v -> onUpdateForm { it.copy(cutoffDateIso = v) } },
                label = { Text("Age Cutoff Date (YYYY-MM-DD)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Text("Required Qualification Level", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QualificationLevel.entries.forEach { level ->
                    FilterChip(
                        selected = form.requiredLevel == level,
                        onClick = { onUpdateForm { it.copy(requiredLevel = level) } },
                        label = { Text(level.displayName) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = form.marksInput,
                    onValueChange = { v -> onUpdateForm { it.copy(marksInput = v) } },
                    label = { Text("Your Marks %") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                OutlinedTextField(
                    value = form.minMarksInput,
                    onValueChange = { v -> onUpdateForm { it.copy(minMarksInput = v) } },
                    label = { Text("Required Min %") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
            }
            OutlinedTextField(
                value = form.qualificationCompletedDateIso,
                onValueChange = { v -> onUpdateForm { it.copy(qualificationCompletedDateIso = v) } },
                label = { Text("Qualification Completion Date (YYYY-MM-DD)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }

        Button(
            onClick = onRunEligibility,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Text("Run Deterministic Eligibility Check")
        }

        uiState.eligibilityResult?.let { result ->
            EligibilityResultCard(
                result = result,
                onOpenUrl = { url ->
                    SafeExternalUrlLauncher.openUrl(context, url)
                }
            )
        }
    }
}

@Composable
private fun EligibilityResultCard(
    result: EligibilityResult,
    onOpenUrl: (String) -> Unit
) {
    val (label, containerColor, icon) = when (result.decision) {
        EligibilityDecision.ELIGIBLE -> Triple(
            "ELIGIBLE (Informational)",
            MaterialTheme.colorScheme.secondaryContainer,
            Icons.Outlined.CheckCircle
        )
        EligibilityDecision.NOT_ELIGIBLE -> Triple(
            "NOT ELIGIBLE",
            MaterialTheme.colorScheme.errorContainer,
            Icons.Outlined.ErrorOutline
        )
        EligibilityDecision.NEEDS_VERIFICATION -> Triple(
            "NEEDS VERIFICATION",
            MaterialTheme.colorScheme.tertiaryContainer,
            Icons.AutoMirrored.Outlined.HelpOutline
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null)
                Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            result.cutoffDateIso?.let {
                Text("Cutoff Date Applied: $it", style = MaterialTheme.typography.bodySmall)
            }
            result.rulesEvaluated.forEach { eval ->
                val statusSymbol = when (eval.passed) {
                    true -> "PASS"
                    false -> "FAIL"
                    null -> "VERIFY"
                }
                Text(
                    text = "[$statusSymbol] ${eval.ruleName}: ${eval.explanation}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (result.missingInformation.isNotEmpty()) {
                Text(
                    text = "Missing / Needs Confirmation: ${result.missingInformation.joinToString(", ")}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            result.sourceNotificationUrl?.let { url ->
                OutlinedButton(onClick = { onOpenUrl(url) }) {
                    Text("Open Official Notification")
                }
            }
            Text(result.disclaimer, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedTrackerTab(
    trackedApplications: List<TrackedApplication>,
    onUpdateStatus: (String, ApplicationStatus) -> Unit,
    onToggleChecklist: (String, String) -> Unit,
    onRemove: (String) -> Unit,
    onOpenRecruitment: (String) -> Unit
) {
    if (trackedApplications.isEmpty()) {
        Column(modifier = Modifier.padding(16.dp)) {
            EmptyStateView(
                title = "No saved recruitments yet",
                subtitle = "Bookmark any verified recruitment from the Jobs tab to track stages and document checklists here."
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(trackedApplications, key = { it.recruitmentId }) { app ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${app.authorityCode} · ${app.recruitmentTitle}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Checklist: ${app.completedChecklistCount}/${app.checklist.size} · Closing: ${app.closingDateIso ?: "See notice"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onRemove(app.recruitmentId) }) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Remove saved recruitment")
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ApplicationStatus.entries.forEach { st ->
                            FilterChip(
                                selected = app.status == st,
                                onClick = { onUpdateStatus(app.recruitmentId, st) },
                                label = { Text(st.displayName) }
                            )
                        }
                    }

                    app.checklist.forEach { item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Checkbox(
                                checked = item.isDone,
                                onCheckedChange = { onToggleChecklist(app.recruitmentId, item.id) }
                            )
                            Text(item.label, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    TextButton(onClick = { onOpenRecruitment(app.recruitmentId) }) {
                        Text("Open Recruitment Details")
                    }
                }
            }
        }
    }
}

private fun queryDisplayName(resolver: android.content.ContentResolver, uri: Uri): String? =
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
