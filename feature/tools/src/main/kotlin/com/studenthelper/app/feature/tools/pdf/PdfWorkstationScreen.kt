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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.model.FileSizeConverter
import com.studenthelper.app.core.model.FileSizeUnit
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.core.ui.components.CropAspectOption
import com.studenthelper.app.core.ui.components.FileSizeTargetRow
import com.studenthelper.app.core.ui.components.ImageCropDialog
import com.studenthelper.app.core.ui.components.ImageCropUtils
import com.studenthelper.app.core.ui.components.SmartCameraCaptureDialog
import com.studenthelper.app.core.ui.theme.ExamSaathiColors
import com.studenthelper.app.core.ui.theme.ExamSaathiTheme
import com.studenthelper.app.feature.tools.labelRes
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
    viewModel: PdfWorkstationViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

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
            title = stringResource(CoreUiR.string.pdf_camera_title),
            onPhotoCaptured = { capturedUri ->
                showSmartCamera = false
                pendingCrop = PendingPdfImageCrop.NewSingleImage(capturedUri)
            },
            onDismiss = { showSmartCamera = false }
        )
    }

    pendingCrop?.let { target ->
        ImageCropDialog(
            imageUri = target.uri,
            initialAspectOption = CropAspectOption.FREE,
            title = stringResource(CoreUiR.string.pdf_crop_title),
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
            context.startActivity(
                Intent.createChooser(intent, context.getString(CoreUiR.string.msg_share_doc_chooser))
            )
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
    onShareFile: (File) -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(CoreUiR.string.pdf_workstation_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(CoreUiR.string.action_back)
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
                        label = { Text(stringResource(mode.labelRes())) }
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
                    Text(uiState.activePdf?.displayName ?: stringResource(CoreUiR.string.pdf_select_doc))
                }

                uiState.activePdf?.let { info ->
                    Text(
                        text = "${info.pageCount} • ${String.format(java.util.Locale.US, "%.1f", info.sizeBytes / 1024.0)} KB",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (uiState.previewBitmaps.isNotEmpty()) {
                Text(stringResource(CoreUiR.string.pdf_preview_title), style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(uiState.previewBitmaps) { idx, bmp ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = stringResource(CoreUiR.string.pdf_page_n, (idx + 1).toString()),
                                modifier = Modifier
                                    .size(width = 110.dp, height = 150.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outline),
                                contentScale = ContentScale.Fit
                            )
                            Text(
                                stringResource(CoreUiR.string.pdf_page_n, (idx + 1).toString()),
                                style = MaterialTheme.typography.labelMedium
                            )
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
                            Text(stringResource(CoreUiR.string.pdf_images_section), style = MaterialTheme.typography.titleMedium)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(onClick = onCaptureCameraImage, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(CoreUiR.string.action_camera))
                                }
                                OutlinedButton(onClick = onPickImages, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(CoreUiR.string.action_gallery))
                                }
                                OutlinedButton(onClick = onPickFolderImage, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(CoreUiR.string.action_folder))
                                }
                            }
                            if (uiState.selectedImageUris.isNotEmpty()) {
                                Text(
                                    text = "${uiState.selectedImageUris.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    itemsIndexed(uiState.selectedImageUris) { idx, uri ->
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            PdfQueuedImageThumbnail(
                                                uri = uri,
                                                contentDescription = stringResource(
                                                    CoreUiR.string.pdf_cd_queued_image,
                                                    (idx + 1).toString()
                                                ),
                                                modifier = Modifier
                                                    .size(width = 96.dp, height = 112.dp)
                                                    .border(1.dp, MaterialTheme.colorScheme.outline)
                                            )
                                            TextButton(onClick = { onCropSelectedImageAt(idx, uri) }) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Crop,
                                                    contentDescription = stringResource(
                                                        CoreUiR.string.pdf_cd_crop_image,
                                                        (idx + 1).toString()
                                                    ),
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(stringResource(CoreUiR.string.action_crop))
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
                                label = { Text(stringResource(CoreUiR.string.pdf_output_name_optional)) },
                                placeholder = { Text(stringResource(CoreUiR.string.pdf_placeholder_certificate)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            FileSizeTargetRow(
                                sizeInput = uiState.targetSizeInput,
                                unit = uiState.targetSizeUnit,
                                onSizeInputChanged = onTargetSizeInputChanged,
                                onUnitChanged = onTargetSizeUnitChanged,
                                label = stringResource(CoreUiR.string.pdf_target_max_size)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onConvertImagesToPdf(false) },
                                    enabled = uiState.selectedImageUris.isNotEmpty() && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(CoreUiR.string.pdf_combined_btn))
                                }
                                OutlinedButton(
                                    onClick = { onConvertImagesToPdf(true) },
                                    enabled = uiState.selectedImageUris.isNotEmpty() && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(CoreUiR.string.pdf_batch_single_btn))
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
                            Text(stringResource(CoreUiR.string.pdf_to_images_section), style = MaterialTheme.typography.titleMedium)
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
                                Text(stringResource(CoreUiR.string.pdf_export_pages_as, uiState.imageExportFormat.label))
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
                            Text(stringResource(CoreUiR.string.pdf_merge_title), style = MaterialTheme.typography.titleMedium)
                            OutlinedButton(onClick = onPickMultiplePdfs, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    if (uiState.selectedMergePdfUris.isEmpty()) stringResource(CoreUiR.string.pdf_select_doc)
                                    else "${uiState.selectedMergePdfUris.size} PDF"
                                )
                            }
                            Button(
                                onClick = onMergePdfs,
                                enabled = uiState.selectedMergePdfUris.size >= 2 && !uiState.isBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(stringResource(CoreUiR.string.pdf_merge_btn))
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
                            Text(stringResource(CoreUiR.string.pdf_split_title), style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = uiState.splitRangeExpression,
                                onValueChange = onSplitRangeChanged,
                                label = { Text(stringResource(CoreUiR.string.pdf_split_range_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { onSplitPdf(false) },
                                    enabled = uiState.activePdf != null && uiState.splitRangeExpression.isNotBlank() && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(CoreUiR.string.pdf_split_range))
                                }
                                OutlinedButton(
                                    onClick = { onSplitPdf(true) },
                                    enabled = uiState.activePdf != null && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(CoreUiR.string.pdf_split_all))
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
                                text = "${stringResource(CoreUiR.string.pdf_compress_btn)} (${(uiState.compressionQuality * 100).roundToInt()}%)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            OutlinedTextField(
                                value = uiState.outputFileName,
                                onValueChange = onOutputFileNameChanged,
                                label = { Text(stringResource(CoreUiR.string.pdf_output_name_optional)) },
                                placeholder = { Text(stringResource(CoreUiR.string.pdf_placeholder_compressed)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            FileSizeTargetRow(
                                sizeInput = uiState.targetSizeInput,
                                unit = uiState.targetSizeUnit,
                                onSizeInputChanged = onTargetSizeInputChanged,
                                onUnitChanged = onTargetSizeUnitChanged,
                                label = stringResource(CoreUiR.string.editor_target_max_size)
                            )
                            Text(
                                text = "${(uiState.compressionQuality * 100).roundToInt()}%",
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
                                Text(stringResource(CoreUiR.string.pdf_compress_btn))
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
                            Text(stringResource(CoreUiR.string.pdf_pages_section), style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = uiState.pageListInput,
                                onValueChange = onPageListChanged,
                                label = { Text(stringResource(CoreUiR.string.pdf_pages_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onExtractPages,
                                    enabled = uiState.activePdf != null && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) { Text(stringResource(CoreUiR.string.pdf_extract_btn)) }
                                OutlinedButton(
                                    onClick = onDeletePages,
                                    enabled = uiState.activePdf != null && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) { Text(stringResource(CoreUiR.string.action_delete)) }
                                OutlinedButton(
                                    onClick = onReorderPages,
                                    enabled = uiState.activePdf != null && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) { Text(stringResource(CoreUiR.string.pdf_reorder_btn)) }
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
                            Text(stringResource(CoreUiR.string.pdf_rotate_size_section), style = MaterialTheme.typography.titleMedium)
                            Button(
                                onClick = { onRotatePages(90) },
                                enabled = uiState.activePdf != null && !uiState.isBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(CoreUiR.string.pdf_rotate_all_90))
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
                                label = { Text(stringResource(CoreUiR.string.pdf_output_name_optional)) },
                                placeholder = { Text(stringResource(CoreUiR.string.pdf_placeholder_certificate)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            FileSizeTargetRow(
                                sizeInput = uiState.targetSizeInput,
                                unit = uiState.targetSizeUnit,
                                onSizeInputChanged = onTargetSizeInputChanged,
                                onUnitChanged = onTargetSizeUnitChanged,
                                label = stringResource(CoreUiR.string.pdf_target_max_size)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onAdjustPageSize,
                                    enabled = uiState.activePdf != null && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(CoreUiR.string.pdf_resize_to, uiState.pageSizePreset.name))
                                }
                                OutlinedButton(
                                    onClick = onAddPageNumbers,
                                    enabled = uiState.activePdf != null && !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(CoreUiR.string.pdf_add_page_numbers))
                                }
                            }
                        }
                    }
                }
            }

            uiState.batchProgress?.let { batch ->
                Text(
                    stringResource(
                        CoreUiR.string.pdf_batch_progress,
                        batch.completedCount.toString(),
                        batch.totalCount.toString()
                    ),
                    style = MaterialTheme.typography.labelMedium
                )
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
                                Text(stringResource(CoreUiR.string.action_save))
                            }
                            result.outputFiles.firstOrNull()?.let { first ->
                                OutlinedButton(
                                    onClick = { onShareFile(first) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(CoreUiR.string.action_share))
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
            onShareFile = {}
        )
    }
}
