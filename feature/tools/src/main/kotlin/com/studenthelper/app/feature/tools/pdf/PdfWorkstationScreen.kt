package com.studenthelper.app.feature.tools.pdf

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.model.FileSizeConverter
import com.studenthelper.app.core.model.FileSizeUnit
import com.studenthelper.app.core.ui.components.CropAspectOption
import com.studenthelper.app.core.ui.components.DriveUploadCandidate
import com.studenthelper.app.core.ui.components.FileSizeTargetRow
import com.studenthelper.app.core.ui.components.GoogleDriveStorageDialog
import com.studenthelper.app.core.ui.components.ImageCropDialog
import com.studenthelper.app.core.ui.components.ImageCropUtils
import com.studenthelper.app.core.ui.components.SmartCameraCaptureDialog
import com.studenthelper.app.core.ui.theme.ExamSaathiColors
import com.studenthelper.app.core.ui.theme.ExamSaathiTheme
import com.studenthelper.app.feature.tools.drive.GoogleDriveViewModel
import java.io.File
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private sealed interface PendingPdfImageCrop {
    val uri: Uri

    data class NewSingleImage(override val uri: Uri) : PendingPdfImageCrop
    data class ExistingImage(val index: Int, override val uri: Uri) : PendingPdfImageCrop
}

@Composable
fun PdfWorkstationRoute(
    onBack: () -> Unit,
    initialImageUri: String? = null,
    viewModel: PdfWorkstationViewModel = hiltViewModel(),
    driveViewModel: GoogleDriveViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val driveUiModel by driveViewModel.uiModel.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var driveUploadFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(initialImageUri) {
        if (!initialImageUri.isNullOrBlank()) {
            viewModel.setToolMode(PdfToolMode.IMG_TO_PDF)
            viewModel.onImageAdded(Uri.parse(initialImageUri))
        }
    }

    var showSmartCamera by rememberSaveable { mutableStateOf(false) }
    var pendingCrop by remember { mutableStateOf<PendingPdfImageCrop?>(null) }

    val singlePdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.onPdfPicked(uri)
    }

    val multiPdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.onMergePdfsPicked(uris)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showSmartCamera = true
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 30)
    ) { uris ->
        when {
            uris.size == 1 -> pendingCrop = PendingPdfImageCrop.NewSingleImage(uris.first())
            uris.size > 1 -> viewModel.onImagesPicked(uris)
        }
    }

    val folderImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingCrop = PendingPdfImageCrop.NewSingleImage(uri)
        }
    }

    if (showSmartCamera) {
        SmartCameraCaptureDialog(
            title = "PDF Document Camera",
            onPhotoCaptured = { capturedUri ->
                showSmartCamera = false
                pendingCrop = PendingPdfImageCrop.NewSingleImage(capturedUri)
            },
            onDismiss = { showSmartCamera = false }
        )
    }

    driveUploadFile?.let { file ->
        val mime = when {
            file.extension.equals("jpg", true) -> "image/jpeg"
            file.extension.equals("png", true) -> "image/png"
            else -> "application/pdf"
        }
        val ext = file.extension.ifBlank { "pdf" }
        GoogleDriveStorageDialog(
            uiModel = driveUiModel,
            uploadCandidate = DriveUploadCandidate(
                defaultFileName = FileSizeConverter.normalizeFileName(
                    rawName = uiState.outputFileName.ifBlank { file.nameWithoutExtension },
                    defaultExtension = ext
                ),
                mimeType = mime,
                sizeBytes = file.length()
            ),
            onAccessTokenGranted = driveViewModel::onAccessTokenGranted,
            onAuthError = driveViewModel::onAuthError,
            onDisconnect = driveViewModel::disconnect,
            onRefresh = driveViewModel::refresh,
            onOpenFolder = driveViewModel::openFolder,
            onNavigateUp = driveViewModel::navigateUp,
            onCreateFolder = driveViewModel::createFolder,
            onUploadToCurrentFolder = { desiredName ->
                val finalName = FileSizeConverter.normalizeFileName(desiredName, ext)
                driveViewModel.uploadFile(file, finalName, mime)
            },
            onRenameItem = driveViewModel::renameItem,
            onDeleteItem = driveViewModel::deleteItem,
            onDownloadItem = { item, onReady -> driveViewModel.downloadFile(context, item, onReady) },
            onDismiss = { driveUploadFile = null }
        )
    }

    pendingCrop?.let { target ->
        ImageCropDialog(
            imageUri = target.uri,
            initialAspectOption = CropAspectOption.FREE,
            title = "Crop Image for PDF",
            onApplyCrop = { result ->
                pendingCrop = null
                scope.launch {
                    runCatching {
                        ImageCropUtils.cropImageUriToFile(
                            context = context,
                            sourceUri = result.sourceUri,
                            cropBounds = result.cropBounds,
                            rotationDegrees = result.rotationDegrees,
                            quad = result.quad,
                            prefix = "pdf_img"
                        )
                    }.onSuccess { croppedFile ->
                        val croppedUri = Uri.fromFile(croppedFile)
                        when (target) {
                            is PendingPdfImageCrop.NewSingleImage -> viewModel.onImageAdded(croppedUri)
                            is PendingPdfImageCrop.ExistingImage -> viewModel.onReplaceImageAt(target.index, croppedUri)
                        }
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
                pendingCrop = null
                if (target is PendingPdfImageCrop.NewSingleImage) {
                    viewModel.onImageAdded(originalUri)
                }
            },
            onDismiss = { pendingCrop = null }
        )
    }

    PdfWorkstationScreen(
        uiState = uiState,
        onBack = onBack,
        onModeSelected = viewModel::setToolMode,
        onPickPdf = { singlePdfPicker.launch(arrayOf("application/pdf")) },
        onPickMultiplePdfs = { multiPdfPicker.launch(arrayOf("application/pdf")) },
        onCaptureCameraImage = {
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
        onPickImages = {
            imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onPickFolderImage = {
            folderImagePicker.launch(arrayOf("image/*"))
        },
        onCropSelectedImageAt = { index, uri ->
            pendingCrop = PendingPdfImageCrop.ExistingImage(index, uri)
        },
        onPageSizeSelected = viewModel::setPageSizePreset,
        onImageFormatSelected = viewModel::setImageExportFormat,
        onSplitRangeChanged = viewModel::onSplitRangeChanged,
        onPageListChanged = viewModel::onPageListInputChanged,
        onCompressionQualityChanged = viewModel::onCompressionQualityChanged,
        onTargetSizeInputChanged = viewModel::onTargetSizeInputChanged,
        onTargetSizeUnitChanged = viewModel::onTargetSizeUnitChanged,
        onOutputFileNameChanged = viewModel::onOutputFileNameChanged,
        onConvertImagesToPdf = viewModel::convertImagesToPdf,
        onConvertPdfToImages = viewModel::convertPdfToImages,
        onMergePdfs = viewModel::mergeSelectedPdfs,
        onSplitPdf = viewModel::splitActivePdf,
        onCompressPdf = viewModel::compressActivePdf,
        onExtractPages = viewModel::extractPages,
        onDeletePages = viewModel::deletePages,
        onReorderPages = viewModel::reorderPages,
        onRotatePages = viewModel::rotateAllPages,
        onAdjustPageSize = viewModel::adjustPageSize,
        onAddPageNumbers = viewModel::addPageNumbers,
        onSaveDownloads = viewModel::saveLastResultToDownloads,
        onSaveToDrive = { file -> driveUploadFile = file },
        onShareFile = { file ->
            val mime = when {
                file.extension.equals("jpg", true) -> "image/jpeg"
                file.extension.equals("png", true) -> "image/png"
                else -> "application/pdf"
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, viewModel.getShareUri(file))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share PDF output"))
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PdfWorkstationScreen(
    uiState: PdfWorkstationUiState,
    onBack: () -> Unit,
    onModeSelected: (PdfToolMode) -> Unit,
    onPickPdf: () -> Unit,
    onPickMultiplePdfs: () -> Unit,
    onCaptureCameraImage: () -> Unit,
    onPickImages: () -> Unit,
    onPickFolderImage: () -> Unit,
    onCropSelectedImageAt: (Int, Uri) -> Unit,
    onPageSizeSelected: (PdfPageSizePreset) -> Unit,
    onImageFormatSelected: (PdfExportImageFormat) -> Unit,
    onSplitRangeChanged: (String) -> Unit,
    onPageListChanged: (String) -> Unit,
    onCompressionQualityChanged: (Float) -> Unit,
    onTargetSizeInputChanged: (String) -> Unit,
    onTargetSizeUnitChanged: (FileSizeUnit) -> Unit,
    onOutputFileNameChanged: (String) -> Unit,
    onConvertImagesToPdf: (Boolean) -> Unit,
    onConvertPdfToImages: () -> Unit,
    onMergePdfs: () -> Unit,
    onSplitPdf: (Boolean) -> Unit,
    onCompressPdf: () -> Unit,
    onExtractPages: () -> Unit,
    onDeletePages: () -> Unit,
    onReorderPages: () -> Unit,
    onRotatePages: (Int) -> Unit,
    onAdjustPageSize: () -> Unit,
    onAddPageNumbers: () -> Unit,
    onSaveDownloads: () -> Unit,
    onSaveToDrive: (File) -> Unit,
    onShareFile: (File) -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("PDF Workstation") },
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PdfToolMode.entries.forEach { mode ->
                    FilterChip(
                        selected = uiState.toolMode == mode,
                        onClick = { onModeSelected(mode) },
                        label = { Text(mode.label) }
                    )
                }
            }

            if (uiState.isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (uiState.toolMode != PdfToolMode.IMG_TO_PDF && uiState.toolMode != PdfToolMode.MERGE) {
                OutlinedButton(
                    onClick = onPickPdf,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(uiState.activePdf?.displayName ?: "Select PDF Document")
                }

                uiState.activePdf?.let { info ->
                    Text(
                        text = "${info.pageCount} page(s) • ${String.format(java.util.Locale.US, "%.1f", info.sizeBytes / 1024.0)} KB (source file remains untouched)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (uiState.previewBitmaps.isNotEmpty()) {
                Text("PDF Preview", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(uiState.previewBitmaps) { idx, bmp ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Page ${idx + 1}",
                                modifier = Modifier
                                    .size(width = 110.dp, height = 150.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outline),
                                contentScale = ContentScale.Fit
                            )
                            Text("Page ${idx + 1}", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            when (uiState.toolMode) {
                PdfToolMode.IMG_TO_PDF -> {
                    Card(shape = MaterialTheme.shapes.medium) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("JPG / PNG to PDF", style = MaterialTheme.typography.titleMedium)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(onClick = onCaptureCameraImage, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Camera")
                                }
                                OutlinedButton(onClick = onPickImages, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Gallery")
                                }
                                OutlinedButton(onClick = onPickFolderImage, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Folder")
                                }
                            }
                            if (uiState.selectedImageUris.isNotEmpty()) {
                                Text(
                                    text = "${uiState.selectedImageUris.size} image(s) queued — tap Crop on any image to adjust",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    itemsIndexed(uiState.selectedImageUris) { idx, uri ->
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            PdfQueuedImageThumbnail(
                                                uri = uri,
                                                contentDescription = "Queued image ${idx + 1}",
                                                modifier = Modifier
                                                    .size(width = 96.dp, height = 112.dp)
                                                    .border(1.dp, MaterialTheme.colorScheme.outline)
                                            )
                                            TextButton(onClick = { onCropSelectedImageAt(idx, uri) }) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Crop,
                                                    contentDescription = "Crop image ${idx + 1}",
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Crop")
                                            }
                                        }
                                    }
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PdfPageSizePreset.entries.forEach { preset ->
                                    FilterChip(
                                        selected = uiState.pageSizePreset == preset,
                                        onClick = { onPageSizeSelected(preset) },
                                        label = { Text(preset.label) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = uiState.outputFileName,
                                onValueChange = onOutputFileNameChanged,
                                label = { Text("Output File Name (optional)") },
                                placeholder = { Text("e.g. Caste_Certificate") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            FileSizeTargetRow(
                                sizeInput = uiState.targetSizeInput,
                                unit = uiState.targetSizeUnit,
                                onSizeInputChanged = onTargetSizeInputChanged,
                                onUnitChanged = onTargetSizeUnitChanged,
                                label = "Target Max PDF Size"
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onConvertImagesToPdf(false) },
                                    enabled = uiState.selectedImageUris.isNotEmpty() && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Combined PDF")
                                }
                                OutlinedButton(
                                    onClick = { onConvertImagesToPdf(true) },
                                    enabled = uiState.selectedImageUris.isNotEmpty() && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Batch 1-per-Image")
                                }
                            }
                        }
                    }
                }

                PdfToolMode.PDF_TO_IMG -> {
                    Card(shape = MaterialTheme.shapes.medium) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("PDF to JPG / PNG", style = MaterialTheme.typography.titleMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PdfExportImageFormat.entries.forEach { fmt ->
                                    FilterChip(
                                        selected = uiState.imageExportFormat == fmt,
                                        onClick = { onImageFormatSelected(fmt) },
                                        label = { Text(fmt.label) }
                                    )
                                }
                            }
                            Button(
                                onClick = onConvertPdfToImages,
                                enabled = uiState.activePdf != null && !uiState.isBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Export Pages as ${uiState.imageExportFormat.label}")
                            }
                        }
                    }
                }

                PdfToolMode.MERGE -> {
                    Card(shape = MaterialTheme.shapes.medium) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Merge Multiple PDFs", style = MaterialTheme.typography.titleMedium)
                            OutlinedButton(onClick = onPickMultiplePdfs, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (uiState.selectedMergePdfUris.isEmpty()) "Select 2+ PDFs"
                                    else "${uiState.selectedMergePdfUris.size} PDF(s) selected"
                                )
                            }
                            Button(
                                onClick = onMergePdfs,
                                enabled = uiState.selectedMergePdfUris.size >= 2 && !uiState.isBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Merge PDFs")
                            }
                        }
                    }
                }

                PdfToolMode.SPLIT -> {
                    Card(shape = MaterialTheme.shapes.medium) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Split PDF", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = uiState.splitRangeExpression,
                                onValueChange = onSplitRangeChanged,
                                label = { Text("Optional page range (e.g. 1-3, 5)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onSplitPdf(false) },
                                    enabled = uiState.activePdf != null && uiState.splitRangeExpression.isNotBlank() && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Split Range")
                                }
                                OutlinedButton(
                                    onClick = { onSplitPdf(true) },
                                    enabled = uiState.activePdf != null && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Split All Pages")
                                }
                            }
                        }
                    }
                }

                PdfToolMode.COMPRESS -> {
                    Card(shape = MaterialTheme.shapes.medium) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Compress PDF (Target Size KB / MB or Quality ${(uiState.compressionQuality * 100).roundToInt()}%)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            OutlinedTextField(
                                value = uiState.outputFileName,
                                onValueChange = onOutputFileNameChanged,
                                label = { Text("Output File Name (optional)") },
                                placeholder = { Text("e.g. Admit_Card_Compressed") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            FileSizeTargetRow(
                                sizeInput = uiState.targetSizeInput,
                                unit = uiState.targetSizeUnit,
                                onSizeInputChanged = onTargetSizeInputChanged,
                                onUnitChanged = onTargetSizeUnitChanged,
                                label = "Target Max Size"
                            )
                            Text(
                                text = "Fallback JPEG quality when target size is empty: ${(uiState.compressionQuality * 100).roundToInt()}%",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Slider(
                                value = uiState.compressionQuality,
                                onValueChange = onCompressionQualityChanged,
                                valueRange = 0.25f..0.85f
                            )
                            Button(
                                onClick = onCompressPdf,
                                enabled = uiState.activePdf != null && !uiState.isBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Compress PDF")
                            }
                        }
                    }
                }

                PdfToolMode.PAGES -> {
                    Card(shape = MaterialTheme.shapes.medium) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Extract, Delete, or Reorder Pages", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = uiState.pageListInput,
                                onValueChange = onPageListChanged,
                                label = { Text("Pages (e.g. 1, 3-4 or reorder 3,1,2)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onExtractPages,
                                    enabled = uiState.activePdf != null && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) { Text("Extract") }
                                OutlinedButton(
                                    onClick = onDeletePages,
                                    enabled = uiState.activePdf != null && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) { Text("Delete") }
                                OutlinedButton(
                                    onClick = onReorderPages,
                                    enabled = uiState.activePdf != null && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) { Text("Reorder") }
                            }
                        }
                    }
                }

                PdfToolMode.ROTATE_SIZE_NUM -> {
                    Card(shape = MaterialTheme.shapes.medium) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Rotate, Adjust Page Size & Add Page Numbers", style = MaterialTheme.typography.titleMedium)
                            Button(
                                onClick = { onRotatePages(90) },
                                enabled = uiState.activePdf != null && !uiState.isBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Rotate All Pages 90°")
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PdfPageSizePreset.entries.forEach { preset ->
                                    FilterChip(
                                        selected = uiState.pageSizePreset == preset,
                                        onClick = { onPageSizeSelected(preset) },
                                        label = { Text(preset.label) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = uiState.outputFileName,
                                onValueChange = onOutputFileNameChanged,
                                label = { Text("Output File Name (optional)") },
                                placeholder = { Text("e.g. Caste_Certificate") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            FileSizeTargetRow(
                                sizeInput = uiState.targetSizeInput,
                                unit = uiState.targetSizeUnit,
                                onSizeInputChanged = onTargetSizeInputChanged,
                                onUnitChanged = onTargetSizeUnitChanged,
                                label = "Target Max PDF Size"
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onAdjustPageSize,
                                    enabled = uiState.activePdf != null && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Resize to ${uiState.pageSizePreset.name}")
                                }
                                OutlinedButton(
                                    onClick = onAddPageNumbers,
                                    enabled = uiState.activePdf != null && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Add Page Numbers")
                                }
                            }
                        }
                    }
                }
            }

            uiState.batchProgress?.let { batch ->
                Text("Batch: ${batch.completedCount} / ${batch.totalCount}", style = MaterialTheme.typography.labelMedium)
                LinearProgressIndicator(
                    progress = {
                        if (batch.totalCount == 0) 0f
                        else batch.completedCount.toFloat() / batch.totalCount.toFloat()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            uiState.errorMessage?.let { error ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = ExamSaathiColors.ErrorRedContainer,
                    contentColor = ExamSaathiColors.ErrorRed
                ) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                    )
                }
            }

            uiState.savedMessage?.let { msg ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = ExamSaathiColors.VerifiedGreenContainer,
                    contentColor = ExamSaathiColors.VerifiedGreen
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                    )
                }
            }

            uiState.lastResult?.let { result ->
                Card(shape = MaterialTheme.shapes.medium) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(result.operationLabel, style = MaterialTheme.typography.titleMedium)
                        Text(result.summary, style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onSaveDownloads, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save")
                            }
                            result.outputFiles.firstOrNull()?.let { first ->
                                OutlinedButton(
                                    onClick = { onShareFile(first) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Share")
                                }
                            }
                            result.outputFiles.firstOrNull()?.let { firstFile ->
                                OutlinedButton(
                                    onClick = { onSaveToDrive(firstFile) },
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
    }
}

@Composable
private fun PdfQueuedImageThumbnail(
    uri: Uri,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, uri) {
        value = ImageCropUtils.decodePreviewWithExif(context, uri)?.bitmap?.asImageBitmap()
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PdfWorkstationPreview() {
    ExamSaathiTheme {
        PdfWorkstationScreen(
            uiState = PdfWorkstationUiState(),
            onBack = {},
            onModeSelected = {},
            onPickPdf = {},
            onPickMultiplePdfs = {},
            onCaptureCameraImage = {},
            onPickImages = {},
            onPickFolderImage = {},
            onCropSelectedImageAt = { _, _ -> },
            onPageSizeSelected = {},
            onImageFormatSelected = {},
            onSplitRangeChanged = {},
            onPageListChanged = {},
            onCompressionQualityChanged = {},
            onTargetSizeInputChanged = {},
            onTargetSizeUnitChanged = {},
            onOutputFileNameChanged = {},
            onConvertImagesToPdf = {},
            onConvertPdfToImages = {},
            onMergePdfs = {},
            onSplitPdf = {},
            onCompressPdf = {},
            onExtractPages = {},
            onDeletePages = {},
            onReorderPages = {},
            onRotatePages = {},
            onAdjustPageSize = {},
            onAddPageNumbers = {},
            onSaveDownloads = {},
            onSaveToDrive = {},
            onShareFile = {}
        )
    }
}
