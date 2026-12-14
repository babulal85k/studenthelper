package com.studenthelper.app.feature.tools.photo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.model.FileSizeConverter
import com.studenthelper.app.core.model.FileSizeUnit
import com.studenthelper.app.core.ui.components.CropAspectOption
import com.studenthelper.app.core.ui.components.CropBounds
import com.studenthelper.app.core.ui.components.DriveUploadCandidate
import com.studenthelper.app.core.ui.components.EmptyStateView
import com.studenthelper.app.core.ui.components.FileSizeTargetRow
import com.studenthelper.app.core.ui.components.GoogleDriveStorageDialog
import com.studenthelper.app.core.ui.components.ImageCropDialog
import com.studenthelper.app.core.ui.components.ImageCropUtils
import com.studenthelper.app.core.ui.components.PhotoEnhancePreset
import com.studenthelper.app.core.ui.components.PhotoEnhancer
import com.studenthelper.app.core.ui.components.SizeQuickPreset
import com.studenthelper.app.core.ui.components.SmartCameraCaptureDialog
import com.studenthelper.app.feature.tools.drive.GoogleDriveViewModel
import com.studenthelper.app.core.ui.theme.ExamSaathiColors
import com.studenthelper.app.core.ui.theme.ExamSaathiTheme
import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.BitmapFactory
import androidx.compose.runtime.produceState
import kotlin.math.max
import kotlin.math.roundToInt

private fun AspectRatioPreset.toCropAspectOption(): CropAspectOption = when (this) {
    AspectRatioPreset.FREE -> CropAspectOption.FREE
    AspectRatioPreset.PASSPORT_35X45 -> CropAspectOption.PASSPORT
    AspectRatioPreset.SQUARE_1X1 -> CropAspectOption.SQUARE
    AspectRatioPreset.SIGNATURE_3X1 -> CropAspectOption.SIGNATURE
    AspectRatioPreset.CARD_4X3 -> CropAspectOption.CARD_4X3
}

private fun CropAspectOption.toAspectRatioPreset(): AspectRatioPreset = when (this) {
    CropAspectOption.FREE, CropAspectOption.A4 -> AspectRatioPreset.FREE
    CropAspectOption.PASSPORT -> AspectRatioPreset.PASSPORT_35X45
    CropAspectOption.SQUARE -> AspectRatioPreset.SQUARE_1X1
    CropAspectOption.SIGNATURE -> AspectRatioPreset.SIGNATURE_3X1
    CropAspectOption.CARD_4X3 -> AspectRatioPreset.CARD_4X3
}

@Composable
fun PhotoStudioRoute(
    onBack: () -> Unit,
    initialImageUri: String? = null,
    viewModel: PhotoStudioViewModel = hiltViewModel(),
    driveViewModel: GoogleDriveViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val driveUiModel by driveViewModel.uiModel.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSmartCamera by rememberSaveable { mutableStateOf(false) }
    var pendingCropUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var isRecroppingExisting by rememberSaveable { mutableStateOf(false) }
    var driveUploadOutput by remember { mutableStateOf<ProcessedImageOutput?>(null) }

    LaunchedEffect(initialImageUri) {
        if (!initialImageUri.isNullOrBlank()) {
            viewModel.onImagesSelected(listOf(Uri.parse(initialImageUri)))
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showSmartCamera = true
        }
    }

    val singleGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            isRecroppingExisting = false
            pendingCropUriString = uri.toString()
        }
    }

    val folderImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            isRecroppingExisting = false
            pendingCropUriString = uri.toString()
        }
    }

    val batchGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.onImagesSelected(uris)
        }
    }

    if (showSmartCamera) {
        SmartCameraCaptureDialog(
            title = "Photo & Signature Camera",
            onPhotoCaptured = { capturedUri ->
                showSmartCamera = false
                isRecroppingExisting = false
                pendingCropUriString = capturedUri.toString()
            },
            onDismiss = { showSmartCamera = false }
        )
    }

    driveUploadOutput?.let { output ->
        val defaultName = FileSizeConverter.normalizeFileName(
            rawName = uiState.outputFileNameInput.ifBlank { output.outputFile.nameWithoutExtension },
            defaultExtension = output.format.extension
        )
        GoogleDriveStorageDialog(
            uiModel = driveUiModel,
            uploadCandidate = DriveUploadCandidate(
                defaultFileName = defaultName,
                mimeType = output.format.mimeType,
                sizeBytes = output.sizeBytes
            ),
            onAccessTokenGranted = driveViewModel::onAccessTokenGranted,
            onAuthError = driveViewModel::onAuthError,
            onDisconnect = driveViewModel::disconnect,
            onRefresh = driveViewModel::refresh,
            onOpenFolder = driveViewModel::openFolder,
            onNavigateUp = driveViewModel::navigateUp,
            onCreateFolder = driveViewModel::createFolder,
            onUploadToCurrentFolder = { desiredName ->
                val finalName = FileSizeConverter.normalizeFileName(desiredName, output.format.extension)
                driveViewModel.uploadFile(output.outputFile, finalName, output.format.mimeType)
            },
            onRenameItem = driveViewModel::renameItem,
            onDeleteItem = driveViewModel::deleteItem,
            onDownloadItem = { item, onReady -> driveViewModel.downloadFile(context, item, onReady) },
            onDismiss = { driveUploadOutput = null }
        )
    }

    pendingCropUriString?.let(Uri::parse)?.let { cropTargetUri ->
        val existingRect = uiState.spec.cropRect
        ImageCropDialog(
            imageUri = cropTargetUri,
            initialCropBounds = if (isRecroppingExisting) {
                CropBounds(
                    left = existingRect.left,
                    top = existingRect.top,
                    right = existingRect.right,
                    bottom = existingRect.bottom
                )
            } else {
                CropBounds.FULL
            },
            initialRotationDegrees = if (isRecroppingExisting) uiState.spec.rotationDegrees else 0,
            initialAspectOption = uiState.spec.aspectRatio.toCropAspectOption(),
            autoDetectOnOpen = !isRecroppingExisting,
            title = if (isRecroppingExisting) "Adjust Crop" else "Smart Crop",
            onApplyCrop = { result ->
                pendingCropUriString = null
                val detectedLabel = result.detectedType.label
                if (result.requiresPerspectiveWarp) {
                    scope.launch {
                        runCatching {
                            ImageCropUtils.cropImageUriToFile(
                                context = context,
                                sourceUri = result.sourceUri,
                                cropBounds = result.cropBounds,
                                rotationDegrees = result.rotationDegrees,
                                quad = result.quad,
                                prefix = "studio_doc"
                            )
                        }.onSuccess { warpedFile ->
                            viewModel.onImageSelectedWithCrop(
                                uri = Uri.fromFile(warpedFile),
                                cropRect = NormalizedCropRect(),
                                rotationDegrees = 0,
                                aspectRatio = AspectRatioPreset.FREE,
                                detectedImageTypeLabel = detectedLabel
                            )
                        }.onFailure { err ->
                            Toast.makeText(
                                context,
                                err.localizedMessage ?: "Failed to crop document",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                } else {
                    val rect = NormalizedCropRect(
                        left = result.cropBounds.left,
                        top = result.cropBounds.top,
                        right = result.cropBounds.right,
                        bottom = result.cropBounds.bottom
                    )
                    if (isRecroppingExisting) {
                        viewModel.onApplyInteractiveCrop(
                            cropRect = rect,
                            rotationDegrees = result.rotationDegrees,
                            aspectRatio = result.aspectOption.toAspectRatioPreset(),
                            detectedImageTypeLabel = detectedLabel
                        )
                    } else {
                        viewModel.onImageSelectedWithCrop(
                            uri = result.sourceUri,
                            cropRect = rect,
                            rotationDegrees = result.rotationDegrees,
                            aspectRatio = result.aspectOption.toAspectRatioPreset(),
                            detectedImageTypeLabel = detectedLabel
                        )
                    }
                }
            },
            onUseOriginal = { uri ->
                if (isRecroppingExisting) {
                    viewModel.onApplyInteractiveCrop(
                        cropRect = NormalizedCropRect(),
                        rotationDegrees = 0,
                        aspectRatio = AspectRatioPreset.FREE
                    )
                } else {
                    viewModel.onImagesSelected(listOf(uri))
                }
                pendingCropUriString = null
            },
            onDismiss = { pendingCropUriString = null }
        )
    }

    PhotoStudioScreen(
        uiState = uiState,
        onBack = onBack,
        onModeSelected = viewModel::setOperatingMode,
        onCaptureCamera = {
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
        onPickSingleGallery = {
            singleGalleryLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        },
        onPickFromFolder = {
            folderImageLauncher.launch(arrayOf("image/*"))
        },
        onPickBatchGallery = {
            batchGalleryLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        },
        onCropSelectedImage = {
            uiState.selectedUris.firstOrNull()?.let { existing ->
                isRecroppingExisting = true
                pendingCropUriString = existing.toString()
            }
        },
        onSelectRecruitment = viewModel::selectRecruitment,
        onSelectPresetSpec = viewModel::applyRecruitmentSpec,
        onWidthChanged = viewModel::onWidthChanged,
        onHeightChanged = viewModel::onHeightChanged,
        onMinKbChanged = viewModel::onMinKbChanged,
        onMaxKbChanged = viewModel::onMaxKbChanged,
        onSizeUnitChanged = viewModel::onSizeUnitChanged,
        onOutputFileNameChanged = viewModel::onOutputFileNameChanged,
        onToggleLockExact = viewModel::onToggleLockExactDimensions,
        onRotateClockwise = viewModel::onRotateClockwise,
        onAspectRatioSelected = viewModel::onAspectRatioSelected,
        onCropInsetsChanged = viewModel::onCropInsetsChanged,
        onFormatSelected = viewModel::onFormatSelected,
        onBackgroundModeSelected = viewModel::onBackgroundModeSelected,
        onEnhancePresetSelected = viewModel::onEnhancePresetSelected,
        onToggleQuickAutoEnhance = viewModel::onToggleQuickAutoEnhance,
        onSharpnessChanged = viewModel::onSharpnessChanged,
        onSaturationChanged = viewModel::onSaturationChanged,
        onBrightnessChanged = viewModel::onBrightnessChanged,
        onContrastChanged = viewModel::onContrastChanged,
        onGrayscaleChanged = viewModel::onGrayscaleChanged,
        onSignatureCleanupChanged = viewModel::onSignatureCleanupChanged,
        onSignatureThresholdChanged = viewModel::onSignatureThresholdChanged,
        onProcessClick = viewModel::processSelected,
        onSaveClick = viewModel::saveLatestToGallery,
        onSaveToDriveClick = { output -> driveUploadOutput = output },
        onShareClick = { output ->
            val shareUri = viewModel.getShareUri(output)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = output.format.mimeType
                putExtra(Intent.EXTRA_STREAM, shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share processed image"))
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PhotoStudioScreen(
    uiState: PhotoStudioUiState,
    onBack: () -> Unit,
    onModeSelected: (StudioOperatingMode) -> Unit,
    onCaptureCamera: () -> Unit,
    onPickSingleGallery: () -> Unit,
    onPickFromFolder: () -> Unit,
    onPickBatchGallery: () -> Unit,
    onCropSelectedImage: () -> Unit,
    onSelectRecruitment: (String) -> Unit,
    onSelectPresetSpec: (com.studenthelper.app.core.model.RecruitmentDocumentSpec) -> Unit,
    onWidthChanged: (String) -> Unit,
    onHeightChanged: (String) -> Unit,
    onMinKbChanged: (String) -> Unit,
    onMaxKbChanged: (String) -> Unit,
    onSizeUnitChanged: (FileSizeUnit) -> Unit,
    onOutputFileNameChanged: (String) -> Unit,
    onToggleLockExact: (Boolean) -> Unit,
    onRotateClockwise: () -> Unit,
    onAspectRatioSelected: (AspectRatioPreset) -> Unit,
    onCropInsetsChanged: (Float, Float) -> Unit,
    onFormatSelected: (ImageOutputFormat) -> Unit,
    onBackgroundModeSelected: (BackgroundMode) -> Unit,
    onEnhancePresetSelected: (PhotoEnhancePreset) -> Unit,
    onToggleQuickAutoEnhance: () -> Unit,
    onSharpnessChanged: (Float) -> Unit,
    onSaturationChanged: (Float) -> Unit,
    onBrightnessChanged: (Float) -> Unit,
    onContrastChanged: (Float) -> Unit,
    onGrayscaleChanged: (Boolean) -> Unit,
    onSignatureCleanupChanged: (Boolean) -> Unit,
    onSignatureThresholdChanged: (Int) -> Unit,
    onProcessClick: () -> Unit,
    onSaveClick: () -> Unit,
    onSaveToDriveClick: (ProcessedImageOutput) -> Unit,
    onShareClick: (ProcessedImageOutput) -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Photo & Signature Studio") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                StudioOperatingMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = uiState.mode == mode,
                        onClick = { onModeSelected(mode) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = StudioOperatingMode.entries.size
                        )
                    ) {
                        Text(mode.label)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onCaptureCamera,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Camera")
                    }
                    OutlinedButton(
                        onClick = onPickSingleGallery,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Gallery")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onPickFromFolder,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Folder")
                    }
                    OutlinedButton(
                        onClick = onPickBatchGallery,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Collections, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Batch")
                    }
                }
            }

            if (uiState.selectedUris.isNotEmpty()) {
                val rect = uiState.spec.cropRect
                val isCropped = rect.left > 0.001f || rect.top > 0.001f || rect.right < 0.999f || rect.bottom < 0.999f
                Card(shape = MaterialTheme.shapes.medium) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (uiState.selectedUris.size == 1) {
                                        "Source preview (original preserved)"
                                    } else {
                                        "Batch queue: ${uiState.selectedUris.size} images selected"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                uiState.detectedImageTypeLabel?.let { label ->
                                    Text(
                                        text = "Auto-detected: $label",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                if (isCropped || uiState.spec.rotationDegrees != 0) {
                                    val wPct = ((rect.right - rect.left) * 100).roundToInt()
                                    val hPct = ((rect.bottom - rect.top) * 100).roundToInt()
                                    Text(
                                        text = "Crop: ${wPct}% × ${hPct}% • Rotation: ${uiState.spec.rotationDegrees}°",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (uiState.selectedUris.size == 1) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val isEnhanced = uiState.spec.enhancePreset != PhotoEnhancePreset.NONE
                                    if (isEnhanced) {
                                        Button(onClick = onToggleQuickAutoEnhance) {
                                            Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Enhanced")
                                        }
                                    } else {
                                        OutlinedButton(onClick = onToggleQuickAutoEnhance) {
                                            Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Enhance")
                                        }
                                    }
                                    OutlinedButton(onClick = onCropSelectedImage) {
                                        Icon(Icons.Outlined.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Crop")
                                    }
                                }
                            }
                        }
                        DownsampledImagePreview(
                            modelUri = uiState.selectedUris.first(),
                            contentDescription = "Selected source image",
                            cropRect = uiState.spec.cropRect,
                            rotationDegrees = uiState.spec.rotationDegrees,
                            enhancePreset = uiState.spec.enhancePreset,
                            sharpness = uiState.spec.sharpness,
                            saturation = uiState.spec.saturation,
                            brightness = uiState.spec.brightness,
                            contrast = uiState.spec.contrast,
                            grayscale = uiState.spec.grayscale,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                        )
                    }
                }
            }

            if (uiState.mode == StudioOperatingMode.RECRUITMENT_PRESET) {
                Card(shape = MaterialTheme.shapes.medium) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Official Recruitment Preset", style = MaterialTheme.typography.titleMedium)
                        if (uiState.availableRecruitments.isEmpty()) {
                            EmptyStateView(
                                title = "No synced recruitments cached",
                                subtitle = "Refresh Home/Jobs when online to load official document requirements, or switch to Custom Specs."
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                uiState.availableRecruitments.take(10).forEach { rec ->
                                    FilterChip(
                                        selected = rec.id == uiState.selectedRecruitmentId,
                                        onClick = { onSelectRecruitment(rec.id) },
                                        label = { Text("${rec.authorityCode}: ${rec.referenceNumber}") }
                                    )
                                }
                            }
                            if (uiState.isLoadingPresets) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            if (uiState.presetError != null) {
                                Text(
                                    text = uiState.presetError,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            if (uiState.recruitmentSpecs.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    uiState.recruitmentSpecs.forEach { docSpec ->
                                        FilterChip(
                                            selected = docSpec.id == uiState.selectedPresetSpecId,
                                            onClick = { onSelectPresetSpec(docSpec) },
                                            label = { Text(docSpec.label) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Card(shape = MaterialTheme.shapes.medium) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Dimensions, Format & Size Limit", style = MaterialTheme.typography.titleMedium)

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = uiState.widthInput,
                            onValueChange = onWidthChanged,
                            label = { Text("Width (px)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = uiState.heightInput,
                            onValueChange = onHeightChanged,
                            label = { Text("Height (px)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    FileSizeTargetRow(
                        sizeInput = uiState.maxKbInput,
                        unit = uiState.sizeUnit,
                        onSizeInputChanged = onMaxKbChanged,
                        onUnitChanged = onSizeUnitChanged,
                        label = "Max Size",
                        quickPresets = listOf(
                            SizeQuickPreset("20 KB", "20", FileSizeUnit.KB),
                            SizeQuickPreset("50 KB", "50", FileSizeUnit.KB),
                            SizeQuickPreset("100 KB", "100", FileSizeUnit.KB),
                            SizeQuickPreset("500 KB", "500", FileSizeUnit.KB),
                            SizeQuickPreset("1 MB", "1", FileSizeUnit.MB),
                            SizeQuickPreset("2 MB", "2", FileSizeUnit.MB)
                        )
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = uiState.minKbInput,
                            onValueChange = onMinKbChanged,
                            label = { Text("Min Size (${uiState.sizeUnit.label})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = uiState.outputFileNameInput,
                            onValueChange = onOutputFileNameChanged,
                            label = { Text("File Name (Rename)") },
                            placeholder = { Text("e.g. passport_photo") },
                            singleLine = true,
                            modifier = Modifier.weight(1.3f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Enforce exact pixel dimensions", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = uiState.spec.lockExactDimensions,
                            onCheckedChange = onToggleLockExact
                        )
                    }

                    Text("Output Format", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ImageOutputFormat.entries.forEach { format ->
                            FilterChip(
                                selected = uiState.spec.format == format,
                                onClick = { onFormatSelected(format) },
                                label = { Text(format.label) }
                            )
                        }
                    }

                    Text("Aspect Ratio & Rotation (${uiState.spec.rotationDegrees}°)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AspectRatioPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = uiState.spec.aspectRatio == preset,
                                onClick = { onAspectRatioSelected(preset) },
                                label = { Text(preset.label) }
                            )
                        }
                        OutlinedButton(onClick = onRotateClockwise) {
                            Icon(Icons.AutoMirrored.Outlined.RotateRight, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Rotate 90°")
                        }
                    }

                    Text(
                        text = "Crop Margins: H ${(uiState.cropInsetHorizontal * 100).roundToInt()}%, V ${(uiState.cropInsetVertical * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = uiState.cropInsetHorizontal,
                        onValueChange = { onCropInsetsChanged(it, uiState.cropInsetVertical) },
                        valueRange = 0f..0.35f
                    )
                    Slider(
                        value = uiState.cropInsetVertical,
                        onValueChange = { onCropInsetsChanged(uiState.cropInsetHorizontal, it) },
                        valueRange = 0f..0.35f
                    )
                }
            }

            Card(shape = MaterialTheme.shapes.medium) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Enhancements, Background & Signature Cleanup", style = MaterialTheme.typography.titleMedium)

                    Text("Photo Enhance (Offline)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PhotoEnhancePreset.entries.forEach { preset ->
                            FilterChip(
                                selected = uiState.spec.enhancePreset == preset,
                                onClick = { onEnhancePresetSelected(preset) },
                                label = { Text(preset.label) }
                            )
                        }
                    }

                    Text("Background Replacement", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BackgroundMode.entries.forEach { bgMode ->
                            FilterChip(
                                selected = uiState.spec.backgroundMode == bgMode,
                                onClick = { onBackgroundModeSelected(bgMode) },
                                label = { Text(bgMode.label) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Signature cleanup (white paper + dark ink)")
                        Switch(
                            checked = uiState.spec.signatureCleanup,
                            onCheckedChange = onSignatureCleanupChanged
                        )
                    }

                    if (uiState.spec.signatureCleanup) {
                        Text("Cleanup Threshold: ${uiState.spec.signatureThreshold}")
                        Slider(
                            value = uiState.spec.signatureThreshold.toFloat(),
                            onValueChange = { onSignatureThresholdChanged(it.roundToInt()) },
                            valueRange = 80f..230f
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Grayscale")
                        Switch(
                            checked = uiState.spec.grayscale,
                            onCheckedChange = onGrayscaleChanged
                        )
                    }

                    Text("Brightness (${(uiState.spec.brightness * 100).roundToInt()}%)")
                    Slider(
                        value = uiState.spec.brightness,
                        onValueChange = onBrightnessChanged,
                        valueRange = -0.5f..0.5f
                    )

                    Text("Contrast (${String.format("%.2f", uiState.spec.contrast)}x)")
                    Slider(
                        value = uiState.spec.contrast,
                        onValueChange = onContrastChanged,
                        valueRange = 0.5f..2.0f
                    )

                    Text("Sharpness (${(uiState.spec.sharpness * 100).roundToInt()}%)")
                    Slider(
                        value = uiState.spec.sharpness,
                        onValueChange = onSharpnessChanged,
                        valueRange = 0f..1f
                    )

                    Text("Color Saturation (${(uiState.spec.saturation * 100).roundToInt()}%)")
                    Slider(
                        value = uiState.spec.saturation,
                        onValueChange = onSaturationChanged,
                        valueRange = 0f..2f
                    )
                }
            }

            Button(
                onClick = onProcessClick,
                enabled = uiState.selectedUris.isNotEmpty() && !uiState.isProcessing,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 320.dp)
                    .align(Alignment.CenterHorizontally)
            ) {
                if (uiState.isProcessing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Encoding…")
                } else {
                    Text(
                        if (uiState.selectedUris.size > 1) {
                            "Process ${uiState.selectedUris.size} Images"
                        } else {
                            "Process & Verify Output"
                        }
                    )
                }
            }

            uiState.batchProgress?.let { progress ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Batch progress: ${progress.completedCount} / ${progress.totalCount}",
                        style = MaterialTheme.typography.labelMedium
                    )
                    LinearProgressIndicator(
                        progress = {
                            if (progress.totalCount == 0) 0f
                            else progress.completedCount.toFloat() / progress.totalCount.toFloat()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            uiState.processingError?.let { error ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = ExamSaathiColors.ErrorRedContainer,
                    contentColor = ExamSaathiColors.ErrorRed
                ) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    )
                }
            }

            uiState.exportMessage?.let { msg ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = ExamSaathiColors.VerifiedGreenContainer,
                    contentColor = ExamSaathiColors.VerifiedGreen
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    )
                }
            }

            uiState.latestOutput?.let { output ->
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Output Preview", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${output.widthPx} × ${output.heightPx} px • ${FileSizeConverter.formatBytes(output.sizeBytes)} • ${output.format.label}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        DownsampledImagePreview(
                            modelUri = Uri.fromFile(output.outputFile),
                            contentDescription = "Processed output image",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                        )
                        output.warnings.forEach { warning ->
                            Text(
                                text = warning,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ExamSaathiColors.WarningAmber
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onSaveClick,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save")
                            }
                            OutlinedButton(
                                onClick = { onShareClick(output) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share")
                            }
                        }
                        OutlinedButton(
                            onClick = { onSaveToDriveClick(output) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Save to Google Drive (Folder & Rename)")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DownsampledImagePreview(
    modelUri: Uri,
    contentDescription: String,
    cropRect: NormalizedCropRect = NormalizedCropRect(),
    rotationDegrees: Int = 0,
    enhancePreset: PhotoEnhancePreset = PhotoEnhancePreset.NONE,
    sharpness: Float = 0f,
    saturation: Float = 1f,
    brightness: Float = 0f,
    contrast: Float = 1f,
    grayscale: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bitmapState by produceState<ImageBitmap?>(
        initialValue = null,
        modelUri,
        cropRect,
        rotationDegrees,
        enhancePreset,
        sharpness,
        saturation,
        brightness,
        contrast,
        grayscale
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val decoded = ImageCropUtils.decodePreviewWithExif(
                    context = context,
                    uri = modelUri,
                    rotationDegrees = rotationDegrees
                )?.bitmap ?: run {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(modelUri)?.use {
                        BitmapFactory.decodeStream(it, null, bounds)
                    }
                    val maxDim = max(bounds.outWidth, bounds.outHeight)
                    var sample = 1
                    while (maxDim / sample > 900) {
                        sample *= 2
                    }
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    context.contentResolver.openInputStream(modelUri)?.use {
                        BitmapFactory.decodeStream(it, null, opts)
                    }
                } ?: return@runCatching null

                val x = (cropRect.left * decoded.width).roundToInt().coerceIn(0, decoded.width - 1)
                val y = (cropRect.top * decoded.height).roundToInt().coerceIn(0, decoded.height - 1)
                val w = ((cropRect.right - cropRect.left) * decoded.width).roundToInt().coerceIn(1, decoded.width - x)
                val h = ((cropRect.bottom - cropRect.top) * decoded.height).roundToInt().coerceIn(1, decoded.height - y)
                var working = if (x == 0 && y == 0 && w == decoded.width && h == decoded.height) {
                    decoded
                } else {
                    Bitmap.createBitmap(decoded, x, y, w, h)
                }

                if (enhancePreset != PhotoEnhancePreset.NONE ||
                    sharpness > 0.01f ||
                    kotlin.math.abs(saturation - 1f) > 0.01f
                ) {
                    working = PhotoEnhancer.enhanceBitmap(
                        source = working,
                        preset = enhancePreset,
                        extraSharpness = sharpness,
                        saturation = saturation,
                        recycleSource = false
                    )
                }

                if (brightness != 0f || contrast != 1f || grayscale) {
                    val toned = Bitmap.createBitmap(working.width, working.height, Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(toned)
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                    val cm = android.graphics.ColorMatrix()
                    if (grayscale) cm.setSaturation(0f)
                    val c = contrast.coerceIn(0.2f, 3f)
                    val t = (-0.5f * c + 0.5f) * 255f + brightness.coerceIn(-1f, 1f) * 255f
                    cm.postConcat(
                        android.graphics.ColorMatrix(
                            floatArrayOf(
                                c, 0f, 0f, 0f, t,
                                0f, c, 0f, 0f, t,
                                0f, 0f, c, 0f, t,
                                0f, 0f, 0f, 1f, 0f
                            )
                        )
                    )
                    paint.colorFilter = android.graphics.ColorMatrixColorFilter(cm)
                    canvas.drawBitmap(working, 0f, 0f, paint)
                    working = toned
                }

                working.asImageBitmap()
            }.getOrNull()
        }
    }

    val bmp = bitmapState
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Fit
        )
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PhotoStudioPreview() {
    ExamSaathiTheme {
        PhotoStudioScreen(
            uiState = PhotoStudioUiState(),
            onBack = {},
            onModeSelected = {},
            onCaptureCamera = {},
            onPickSingleGallery = {},
            onPickFromFolder = {},
            onPickBatchGallery = {},
            onCropSelectedImage = {},
            onSelectRecruitment = {},
            onSelectPresetSpec = {},
            onWidthChanged = {},
            onHeightChanged = {},
            onMinKbChanged = {},
            onMaxKbChanged = {},
            onSizeUnitChanged = {},
            onOutputFileNameChanged = {},
            onToggleLockExact = {},
            onRotateClockwise = {},
            onAspectRatioSelected = {},
            onCropInsetsChanged = { _, _ -> },
            onFormatSelected = {},
            onBackgroundModeSelected = {},
            onEnhancePresetSelected = {},
            onToggleQuickAutoEnhance = {},
            onSharpnessChanged = {},
            onSaturationChanged = {},
            onBrightnessChanged = {},
            onContrastChanged = {},
            onGrayscaleChanged = {},
            onSignatureCleanupChanged = {},
            onSignatureThresholdChanged = {},
            onProcessClick = {},
            onSaveClick = {},
            onSaveToDriveClick = {},
            onShareClick = {}
        )
    }
}
