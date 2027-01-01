package com.studenthelper.app.feature.tools.scanner

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview as CameraPreviewUseCase
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.studenthelper.app.core.ui.R as CoreUiR
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.studenthelper.app.core.model.FileSizeConverter
import com.studenthelper.app.core.model.FileSizeUnit
import com.studenthelper.app.core.ui.components.CameraFrameQualityEngine
import com.studenthelper.app.core.ui.components.CameraQualityHudOverlay
import com.studenthelper.app.core.ui.components.CameraQualityState
import com.studenthelper.app.core.ui.components.CropAspectOption
import com.studenthelper.app.core.ui.components.CropPoint
import com.studenthelper.app.core.ui.components.FileSizeTargetRow
import com.studenthelper.app.core.ui.components.ImageCropDialog
import com.studenthelper.app.core.ui.components.ImageCropGeometry
import com.studenthelper.app.core.ui.components.ImageCropUtils
import com.studenthelper.app.core.ui.components.drawCropCornerMagnifier
import com.studenthelper.app.core.ui.i18n.findActivity
import com.studenthelper.app.core.ui.theme.ExamSaathiColors
import com.studenthelper.app.core.ui.theme.ExamSaathiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.hypot
import kotlin.math.max

private sealed interface PendingScannerCrop {
    val uri: Uri

    data class FromCamera(val file: File, val quad: DocumentQuad?) : PendingScannerCrop {
        override val uri: Uri get() = Uri.fromFile(file)
    }

    data class FromPicker(override val uri: Uri) : PendingScannerCrop
}

@Composable
fun DocumentScannerRoute(
    onBack: () -> Unit,
    initialImageUri: String? = null,
    onOpenPrintStudio: (initialImageUri: String) -> Unit = {},
    viewModel: DocumentScannerViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(initialImageUri) {
        if (!initialImageUri.isNullOrBlank()) {
            viewModel.importGalleryImages(listOf(Uri.parse(initialImageUri)))
        }
    }

    var pendingCrop by remember { mutableStateOf<PendingScannerCrop?>(null) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        when {
            uris.size == 1 -> pendingCrop = PendingScannerCrop.FromPicker(uris.first())
            uris.size > 1 -> viewModel.importGalleryImages(uris)
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingCrop = PendingScannerCrop.FromPicker(uri)
        }
    }

    val mlkitScannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pageUris = scanResult?.pages?.mapNotNull { it.imageUri }.orEmpty()
            if (pageUris.isNotEmpty()) {
                viewModel.importGalleryImages(pageUris)
            }
        }
    }

    pendingCrop?.let { target ->
        ImageCropDialog(
            imageUri = target.uri,
            initialAspectOption = CropAspectOption.FREE,
            title = stringResource(CoreUiR.string.scanner_crop_title),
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
                            prefix = "scan_crop"
                        )
                    }.onSuccess { croppedFile ->
                        when (target) {
                            is PendingScannerCrop.FromCamera -> viewModel.addCapturedFile(croppedFile, DocumentQuad.FULL)
                            is PendingScannerCrop.FromPicker -> viewModel.importGalleryImages(listOf(Uri.fromFile(croppedFile)))
                        }
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.localizedMessage ?: context.getString(CoreUiR.string.tools_crop_failed),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onUseOriginal = {
                pendingCrop = null
                when (target) {
                    is PendingScannerCrop.FromCamera -> viewModel.addCapturedFile(target.file, target.quad)
                    is PendingScannerCrop.FromPicker -> viewModel.importGalleryImages(listOf(target.uri))
                }
            },
            onDismiss = { pendingCrop = null }
        )
    }

    DocumentScannerScreen(
        uiState = uiState,
        hasCameraPermission = hasCameraPermission,
        onBack = onBack,
        onRequestCameraPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
        onAutoCaptureToggle = viewModel::setAutoCapture,
        onLiveQuadDetected = viewModel::onLiveQuadDetected,
        onCapturedFile = { file, quad ->
            pendingCrop = PendingScannerCrop.FromCamera(file, quad)
        },
        onImportGallery = {
            galleryLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        },
        onImportFolder = {
            folderLauncher.launch(arrayOf("image/*"))
        },
        onLaunchSmartScanner = {
            if (activity != null) {
                val options = GmsDocumentScannerOptions.Builder()
                    .setGalleryImportAllowed(true)
                    .setPageLimit(20)
                    .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                    .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                    .build()
                GmsDocumentScanning.getClient(options)
                    .getStartScanIntent(activity)
                    .addOnSuccessListener { intentSender ->
                        mlkitScannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                    }
                    .addOnFailureListener { err ->
                        Toast.makeText(
                            context,
                            err.localizedMessage ?: "Smart scanner unavailable; use built-in CameraX mode.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
            } else {
                Toast.makeText(
                    context,
                    "Smart scanner unavailable; use built-in CameraX mode.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        },
        onSelectPage = viewModel::selectActivePage,
        onAdjustCorners = viewModel::updateActivePageCorners,
        onRotatePage = viewModel::rotateActivePage,
        onFilterSelected = viewModel::setActivePageFilter,
        onDeletePage = viewModel::deleteActivePage,
        onMovePage = viewModel::moveActivePage,
        onSelectOcrScript = viewModel::setOcrScript,
        onRunOcr = viewModel::runOcrOnActivePage,
        onExportFileNameChanged = viewModel::onExportFileNameChanged,
        onTargetSizeInputChanged = viewModel::onTargetSizeInputChanged,
        onTargetSizeUnitChanged = viewModel::onTargetSizeUnitChanged,
        onExportPdf = viewModel::exportAllAsPdf,
        onExportJpg = viewModel::exportActivePageAsJpg,
        onOpenInPrintStudio = { file ->
            onOpenPrintStudio(Uri.fromFile(file).toString())
        },
        onShareExported = { file, mime ->
            val shareUri = viewModel.getShareUri(file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, shareUri)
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
fun DocumentScannerScreen(
    uiState: DocumentScannerUiState,
    hasCameraPermission: Boolean,
    onBack: () -> Unit,
    onRequestCameraPermission: () -> Unit,
    onAutoCaptureToggle: (Boolean) -> Unit,
    onLiveQuadDetected: (DocumentQuad?) -> Unit,
    onCapturedFile: (File, DocumentQuad?) -> Unit,
    onImportGallery: () -> Unit,
    onImportFolder: () -> Unit,
    onLaunchSmartScanner: () -> Unit,
    onSelectPage: (Int) -> Unit,
    onAdjustCorners: (DocumentQuad) -> Unit,
    onRotatePage: () -> Unit,
    onFilterSelected: (ScanFilterMode) -> Unit,
    onDeletePage: () -> Unit,
    onMovePage: (Int) -> Unit,
    onSelectOcrScript: (OcrScriptOption) -> Unit,
    onRunOcr: () -> Unit,
    onExportFileNameChanged: (String) -> Unit,
    onTargetSizeInputChanged: (String) -> Unit,
    onTargetSizeUnitChanged: (FileSizeUnit) -> Unit,
    onExportPdf: () -> Unit,
    onExportJpg: () -> Unit,
    onOpenInPrintStudio: (File) -> Unit = {},
    onShareExported: (File, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var showCamera by remember { mutableStateOf(uiState.pages.isEmpty()) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var lastAutoCaptureMs by remember { mutableStateOf(0L) }

    LaunchedEffect(uiState.pages.size) {
        if (uiState.pages.isNotEmpty()) {
            showCamera = false
        }
    }

    fun triggerCapture(quadSnapshot: DocumentQuad?) {
        val capture = imageCaptureRef ?: return
        val dir = File(context.filesDir, "scanner_pages").apply { mkdirs() }
        val file = File(dir, "raw_cam_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(file).build()
        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    onCapturedFile(file, quadSnapshot)
                    showCamera = false
                }

                override fun onError(exception: ImageCaptureException) {
                    Toast.makeText(
                        context,
                        resources.getString(
                            CoreUiR.string.camera_capture_failed,
                            exception.localizedMessage ?: ""
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(CoreUiR.string.scanner_screen_title)) },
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
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showCamera = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(CoreUiR.string.scanner_camerax_btn))
                    }
                    OutlinedButton(
                        onClick = onImportGallery,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(CoreUiR.string.action_gallery))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onImportFolder,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(CoreUiR.string.action_folder))
                    }
                    OutlinedButton(
                        onClick = onLaunchSmartScanner,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(CoreUiR.string.scanner_auto_edge_btn))
                    }
                }
            }

            if (uiState.isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (showCamera) {
                if (!hasCameraPermission) {
                    Card(shape = MaterialTheme.shapes.medium) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                "Camera permission is required for live document edge detection.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(onClick = onRequestCameraPermission) {
                                Text(stringResource(CoreUiR.string.scanner_grant_camera))
                            }
                        }
                    }
                } else {
                    Card(shape = MaterialTheme.shapes.medium) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    stringResource(CoreUiR.string.scanner_auto_capture),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Switch(
                                    checked = uiState.autoCaptureEnabled,
                                    onCheckedChange = onAutoCaptureToggle
                                )
                            }

                            CameraXPreviewWithQuadOverlay(
                                detectedQuad = uiState.detectedQuad,
                                onImageCaptureReady = { imageCaptureRef = it },
                                onQuadFrame = { quad, isStable ->
                                    onLiveQuadDetected(quad)
                                    val now = System.currentTimeMillis()
                                    if (uiState.autoCaptureEnabled && isStable && now - lastAutoCaptureMs > 2500L) {
                                        lastAutoCaptureMs = now
                                        triggerCapture(quad)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(300.dp)
                            )

                            Button(
                                onClick = { triggerCapture(uiState.detectedQuad) },
                                enabled = imageCaptureRef != null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.CameraAlt, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(CoreUiR.string.scanner_capture_page))
                            }
                        }
                    }
                }
            }

            if (uiState.pages.isNotEmpty()) {
                Text(
                    text = "${stringResource(CoreUiR.string.scanner_title)} (${uiState.pages.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(uiState.pages, key = { _, p -> p.id }) { index, page ->
                        val selected = index == uiState.activePageIndex
                        Surface(
                            modifier = Modifier
                                .size(width = 76.dp, height = 98.dp)
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    shape = MaterialTheme.shapes.small
                                )
                                .clickable {
                                    onSelectPage(index)
                                    showCamera = false
                                },
                            shape = MaterialTheme.shapes.small
                        ) {
                            Box(contentAlignment = Alignment.BottomCenter) {
                                LocalFileThumbnail(
                                    file = page.processedImageFile,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)) {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                uiState.activePage?.let { activePage ->
                    Card(shape = MaterialTheme.shapes.medium) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(CoreUiR.string.pdf_page_n, (uiState.activePageIndex + 1).toString()),
                                style = MaterialTheme.typography.titleMedium
                            )
                            EditableCornerPagePreview(
                                rawFile = activePage.rawImageFile,
                                processedFile = activePage.processedImageFile,
                                quad = activePage.quad,
                                onApplyCorners = onAdjustCorners
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ScanFilterMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = activePage.filterMode == mode,
                                        onClick = { onFilterSelected(mode) },
                                        label = { Text(mode.label) }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(onClick = onRotatePage, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.AutoMirrored.Outlined.RotateRight, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(CoreUiR.string.scanner_rotate_btn))
                                }
                                OutlinedButton(
                                    onClick = { onMovePage(-1) },
                                    enabled = uiState.activePageIndex > 0,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(CoreUiR.string.scanner_move_left_btn))
                                }
                                OutlinedButton(
                                    onClick = onDeletePage,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(CoreUiR.string.action_delete))
                                }
                            }
                        }
                    }

                    Card(shape = MaterialTheme.shapes.medium) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                stringResource(CoreUiR.string.scanner_ocr_section),
                                style = MaterialTheme.typography.titleMedium
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OcrScriptOption.entries.forEach { script ->
                                    FilterChip(
                                        selected = uiState.selectedOcrScript == script,
                                        onClick = { onSelectOcrScript(script) },
                                        label = { Text(script.label) }
                                    )
                                }
                            }
                            Button(
                                onClick = onRunOcr,
                                enabled = !uiState.isBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.TextFields, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(CoreUiR.string.scanner_extract_ocr_btn))
                            }

                            activePage.recognizedText?.let { ocrText ->
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                stringResource(CoreUiR.string.scanner_extracted_text),
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                            IconButton(
                                                onClick = {
                                                    clipboard.setText(AnnotatedString(ocrText))
                                                    Toast.makeText(
                                                        context,
                                                        resources.getString(CoreUiR.string.scanner_copied_ocr),
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            ) {
                                                Icon(
                                                    Icons.Outlined.ContentCopy,
                                                    contentDescription = stringResource(CoreUiR.string.scanner_cd_copy_text)
                                                )
                                            }
                                        }
                                        Text(text = ocrText, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }

                    Card(shape = MaterialTheme.shapes.medium) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                stringResource(CoreUiR.string.scanner_export_rename_section),
                                style = MaterialTheme.typography.titleSmall
                            )
                            OutlinedTextField(
                                value = uiState.exportFileName,
                                onValueChange = onExportFileNameChanged,
                                label = { Text(stringResource(CoreUiR.string.scanner_doc_name_label)) },
                                placeholder = { Text(stringResource(CoreUiR.string.scanner_doc_name_hint)) },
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onExportPdf,
                                    enabled = !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(CoreUiR.string.scanner_export_pdf_n, uiState.pages.size.toString()))
                                }
                                OutlinedButton(
                                    onClick = onExportJpg,
                                    enabled = !uiState.isBusy,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(CoreUiR.string.scanner_export_jpg_btn))
                                }
                            }
                            OutlinedButton(
                                onClick = { onOpenInPrintStudio(activePage.processedImageFile) },
                                enabled = !uiState.isBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(CoreUiR.string.scanner_open_in_print))
                            }
                        }
                    }
                }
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

            uiState.statusMessage?.let { msg ->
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

            uiState.exportedFile?.let { file ->
                Button(
                    onClick = { onShareExported(file, uiState.exportedMimeType) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(CoreUiR.string.scanner_share_exported))
                }
            }
        }
    }
}

@Composable
private fun CameraXPreviewWithQuadOverlay(
    detectedQuad: DocumentQuad?,
    onImageCaptureReady: (ImageCapture) -> Unit,
    onQuadFrame: (DocumentQuad?, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember {
        PreviewView(context).apply {
            // Use TextureView (COMPATIBLE) so CameraX preview respects Compose clipping inside verticalScroll
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val currentOnQuadFrame by rememberUpdatedState(onQuadFrame)
    val currentOnImageCaptureReady by rememberUpdatedState(onImageCaptureReady)

    var qualityState by remember { mutableStateOf(CameraQualityState()) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var boundUseCases by remember { mutableStateOf<List<UseCase>>(emptyList()) }
    var isDisposed by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var isAssistingFocus by remember { mutableStateOf(false) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    var focusIndicator by remember { mutableStateOf<Offset?>(null) }
    var lastAutoFocusMs by remember { mutableStateOf(0L) }

    fun triggerFocusAt(xPx: Float, yPx: Float) {
        val cam = cameraRef ?: return
        if (previewSize.width <= 0 || previewSize.height <= 0) return
        val point = previewView.meteringPointFactory.createPoint(xPx, yPx)
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        )
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        focusIndicator = Offset(xPx, yPx)
        isAssistingFocus = true
        cam.cameraControl.startFocusAndMetering(action).addListener(
            { mainHandler.post { isAssistingFocus = false } },
            ContextCompat.getMainExecutor(context)
        )
    }

    LaunchedEffect(focusIndicator) {
        if (focusIndicator != null) {
            delay(1400L)
            focusIndicator = null
        }
    }

    LaunchedEffect(qualityState) {
        if (qualityState.needsFocusAssist && !isAssistingFocus) {
            val now = System.currentTimeMillis()
            if (now - lastAutoFocusMs >= 2500L && previewSize.width > 0 && previewSize.height > 0) {
                lastAutoFocusMs = now
                triggerFocusAt(
                    qualityState.subjectFocusPoint.x * previewSize.width,
                    qualityState.subjectFocusPoint.y * previewSize.height
                )
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            isDisposed = true
            val ownUseCases = boundUseCases
            if (ownUseCases.isNotEmpty()) {
                runCatching { cameraProviderRef?.unbind(*ownUseCases.toTypedArray()) }
            }
            boundUseCases = emptyList()
            analyzerExecutor.shutdown()
        }
    }

    LaunchedEffect(lifecycleOwner) {
        val qualityEngine = CameraFrameQualityEngine()
        val edgeAnalyzer = DocumentEdgeAnalyzer { quad, isStable ->
            mainHandler.post { currentOnQuadFrame(quad, isStable) }
        }
        var lastQualityMs = 0L

        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener(
            {
                if (isDisposed) return@addListener
                runCatching {
                    val cameraProvider = providerFuture.get()
                    cameraProviderRef = cameraProvider
                    val preview = CameraPreviewUseCase.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val imageCapture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .build()
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also {
                            it.setAnalyzer(analyzerExecutor) { image ->
                                try {
                                    val now = System.currentTimeMillis()
                                    if (now - lastQualityMs >= 180L) {
                                        lastQualityMs = now
                                        val plane = image.planes.firstOrNull()
                                        if (plane != null) {
                                            val buffer = plane.buffer
                                            val rowStride = plane.rowStride
                                            val pixelStride = plane.pixelStride
                                            val limit = buffer.limit()
                                            val q = qualityEngine.analyzeLumaGrid(
                                                width = image.width,
                                                height = image.height,
                                                rotationDegrees = image.imageInfo.rotationDegrees,
                                                isFrontCamera = false
                                            ) { x, y ->
                                                val offset = y * rowStride + x * pixelStride
                                                if (offset in 0 until limit) buffer.get(offset).toInt() and 0xFF else 0
                                            }
                                            mainHandler.post { qualityState = q }
                                        }
                                    }
                                } catch (_: Throwable) {
                                    // Keep edge analyzer resilient
                                }
                                edgeAnalyzer.analyze(image)
                            }
                        }

                    currentOnImageCaptureReady(imageCapture)
                    cameraProvider.unbindAll()
                    val bound = cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageCapture,
                        analysis
                    )
                    boundUseCases = listOf(preview, imageCapture, analysis)
                    cameraRef = bound
                    hasFlashUnit = bound.cameraInfo.hasFlashUnit()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        resources.getString(CoreUiR.string.camera_unavailable, err.localizedMessage ?: ""),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CameraQualityHudOverlay(
            qualityState = qualityState,
            isAssistingFocus = isAssistingFocus,
            torchEnabled = torchEnabled,
            hasFlashUnit = hasFlashUnit,
            onToggleTorch = {
                val cam = cameraRef ?: return@CameraQualityHudOverlay
                if (hasFlashUnit) {
                    val next = !torchEnabled
                    cam.cameraControl.enableTorch(next)
                    torchEnabled = next
                }
            },
            onTriggerFocusAssist = {
                if (previewSize.width > 0 && previewSize.height > 0) {
                    triggerFocusAt(
                        qualityState.subjectFocusPoint.x * previewSize.width,
                        qualityState.subjectFocusPoint.y * previewSize.height
                    )
                }
            }
        )

        Box(
            modifier = modifier
                .clip(MaterialTheme.shapes.small)
                .onSizeChanged { previewSize = it }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        triggerFocusAt(offset.x, offset.y)
                    }
                }
        ) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                val quad = detectedQuad
                if (quad != null) {
                    val pts = quad.asList().map { Offset(it.x * size.width, it.y * size.height) }
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        lineTo(pts[1].x, pts[1].y)
                        lineTo(pts[2].x, pts[2].y)
                        lineTo(pts[3].x, pts[3].y)
                        close()
                    }
                    drawPath(path = path, color = Color(0xFF155EEF), style = Stroke(width = 5f))
                    pts.forEach { drawCircle(color = Color(0xFF155EEF), radius = 10f, center = it) }
                }
                focusIndicator?.let { center ->
                    drawCircle(
                        color = if (isAssistingFocus) Color(0xFF38BDF8) else Color(0xFF22C55E),
                        radius = 30.dp.toPx(),
                        center = center,
                        style = Stroke(width = 3.dp.toPx())
                    )
                }
            }
        }
    }
}

@Composable
private fun EditableCornerPagePreview(
    rawFile: File,
    processedFile: File,
    quad: DocumentQuad,
    onApplyCorners: (DocumentQuad) -> Unit
) {
    var editingCorners by remember(rawFile) { mutableStateOf(false) }
    var workingQuad by remember(quad) { mutableStateOf(quad) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var activeHandleIndex by remember { mutableStateOf(-1) }
    val activeFile = if (editingCorners) rawFile else processedFile
    val loadedBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        activeFile.absolutePath,
        activeFile.lastModified()
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(activeFile.absolutePath, bounds)
                var sample = 1
                val maxDim = max(bounds.outWidth, bounds.outHeight)
                while (maxDim / sample > 1200) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeFile(activeFile.absolutePath, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }

    val imageRect = remember(canvasSize, loadedBitmap) {
        val bmp = loadedBitmap
        if (bmp != null && canvasSize.width > 0 && canvasSize.height > 0) {
            ImageCropGeometry.fitImageRect(
                containerWidth = canvasSize.width.toFloat(),
                containerHeight = canvasSize.height.toFloat(),
                imageWidth = bmp.width,
                imageHeight = bmp.height
            )
        } else {
            androidx.compose.ui.geometry.Rect(
                0f,
                0f,
                max(1, canvasSize.width).toFloat(),
                max(1, canvasSize.height).toFloat()
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .onSizeChanged { canvasSize = it }
        ) {
            loadedBitmap?.let { bmp ->
                Image(
                    bitmap = bmp,
                    contentDescription = activeFile.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            }
            if (editingCorners) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(imageRect) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    if (imageRect.width <= 0f || imageRect.height <= 0f) return@detectDragGestures
                                    val corners = workingQuad.asList()
                                    activeHandleIndex = corners.indices.minByOrNull { idx ->
                                        val cx = imageRect.left + corners[idx].x * imageRect.width
                                        val cy = imageRect.top + corners[idx].y * imageRect.height
                                        hypot(cx - start.x, cy - start.y)
                                    } ?: -1
                                },
                                onDrag = { change, dragAmount ->
                                    if (activeHandleIndex !in 0..3) return@detectDragGestures
                                    if (imageRect.width <= 0f || imageRect.height <= 0f) return@detectDragGestures
                                    change.consume()
                                    val dx = dragAmount.x / imageRect.width
                                    val dy = dragAmount.y / imageRect.height
                                    workingQuad = when (activeHandleIndex) {
                                        0 -> workingQuad.copy(
                                            topLeft = NormalizedPoint(workingQuad.topLeft.x + dx, workingQuad.topLeft.y + dy).clamped()
                                        )
                                        1 -> workingQuad.copy(
                                            topRight = NormalizedPoint(workingQuad.topRight.x + dx, workingQuad.topRight.y + dy).clamped()
                                        )
                                        2 -> workingQuad.copy(
                                            bottomRight = NormalizedPoint(workingQuad.bottomRight.x + dx, workingQuad.bottomRight.y + dy).clamped()
                                        )
                                        3 -> workingQuad.copy(
                                            bottomLeft = NormalizedPoint(workingQuad.bottomLeft.x + dx, workingQuad.bottomLeft.y + dy).clamped()
                                        )
                                        else -> workingQuad
                                    }
                                },
                                onDragEnd = { activeHandleIndex = -1 },
                                onDragCancel = { activeHandleIndex = -1 }
                            )
                        }
                ) {
                    val pts = workingQuad.asList().map {
                        Offset(
                            imageRect.left + it.x * imageRect.width,
                            imageRect.top + it.y * imageRect.height
                        )
                    }
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        lineTo(pts[1].x, pts[1].y)
                        lineTo(pts[2].x, pts[2].y)
                        lineTo(pts[3].x, pts[3].y)
                        close()
                    }
                    drawPath(path = path, color = Color(0xFF155EEF), style = Stroke(width = 4f))
                    pts.forEach { pt ->
                        drawCircle(color = Color.White, radius = 16f, center = pt)
                        drawCircle(color = Color(0xFF155EEF), radius = 12f, center = pt)
                    }

                    val bmp = loadedBitmap
                    if (bmp != null && activeHandleIndex in 0..3 && imageRect.width > 0f) {
                        val corners = workingQuad.asList()
                        val focusNorm = corners[activeHandleIndex]
                        val prevNorm = corners[(activeHandleIndex + 3) % 4]
                        val nextNorm = corners[(activeHandleIndex + 1) % 4]
                        drawCropCornerMagnifier(
                            imageBitmap = bmp,
                            focusNormalized = CropPoint(focusNorm.x, focusNorm.y),
                            focusCanvasPos = pts[activeHandleIndex],
                            renderedImageWidthPx = imageRect.width,
                            adjacentNormalizedPoints = listOf(
                                CropPoint(prevNorm.x, prevNorm.y),
                                CropPoint(nextNorm.x, nextNorm.y)
                            ),
                            loupeRadiusDp = 46.dp,
                            accentColor = Color(0xFF38BDF8)
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { editingCorners = !editingCorners },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (editingCorners) "Cancel Corners" else "Adjust Corners")
            }
            if (editingCorners) {
                Button(
                    onClick = {
                        onApplyCorners(workingQuad)
                        editingCorners = false
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(CoreUiR.string.scanner_apply_perspective))
                }
            }
        }
    }
}

@Composable
private fun LocalFileThumbnail(
    file: File,
    modifier: Modifier = Modifier
) {
    val bmp by produceState<ImageBitmap?>(initialValue = null, file.absolutePath, file.lastModified()) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                var sample = 1
                val maxDim = max(bounds.outWidth, bounds.outHeight)
                while (maxDim / sample > 900) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }

    val loaded = bmp
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = file.name,
            modifier = modifier,
            contentScale = ContentScale.Fit
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DocumentScannerPreview() {
    ExamSaathiTheme {
        DocumentScannerScreen(
            uiState = DocumentScannerUiState(),
            hasCameraPermission = false,
            onBack = {},
            onRequestCameraPermission = {},
            onAutoCaptureToggle = {},
            onLiveQuadDetected = {},
            onCapturedFile = { _, _ -> },
            onImportGallery = {},
            onImportFolder = {},
            onLaunchSmartScanner = {},
            onSelectPage = {},
            onAdjustCorners = {},
            onRotatePage = {},
            onFilterSelected = {},
            onDeletePage = {},
            onMovePage = {},
            onSelectOcrScript = {},
            onRunOcr = {},
            onExportFileNameChanged = {},
            onTargetSizeInputChanged = {},
            onTargetSizeUnitChanged = {},
            onExportPdf = {},
            onExportJpg = {},
            onShareExported = { _, _ -> }
        )
    }
}
