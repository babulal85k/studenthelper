package com.studenthelper.app.feature.tools.photoeditor.presentation

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.RotateLeft
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FilterVintage
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PhotoSizeSelectLarge
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.core.ui.components.SmartCameraView
import com.studenthelper.app.feature.tools.adjustmentControlChipRes
import com.studenthelper.app.feature.tools.labelRes
import com.studenthelper.app.feature.tools.labelResOrNull
import com.studenthelper.app.feature.tools.photoeditor.domain.BrushStrokeMode
import com.studenthelper.app.feature.tools.photoeditor.domain.CropAspectPreset
import com.studenthelper.app.feature.tools.photoeditor.domain.DpiOperationMode
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorBackgroundMode
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorExportFormat
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorFilterPreset
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorTextFont
import com.studenthelper.app.feature.tools.photoeditor.domain.EditorToolTab
import com.studenthelper.app.feature.tools.photoeditor.domain.PdfImageAlignment
import com.studenthelper.app.feature.tools.photoeditor.domain.PdfPageSizeOption
import com.studenthelper.app.feature.tools.photoeditor.domain.PhotoAdjustments
import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import com.studenthelper.app.feature.tools.photoeditor.domain.TargetSizeUnit
import com.studenthelper.app.feature.tools.photoeditor.domain.TextAnnotationLayer
import com.studenthelper.app.feature.tools.photoeditor.dpi.DpiDimensionCalculator
import com.studenthelper.app.feature.tools.photoeditor.export.FileSizeOptimizer
import com.studenthelper.app.feature.tools.photoeditor.presets.ExamDocumentPreset
import com.studenthelper.app.feature.tools.photoeditor.presets.ExamPhotoPresetDefaults
import kotlinx.coroutines.flow.StateFlow
import java.io.File

private val DarkSurface = Color(0xFF111827)
private val DarkPanel = Color(0xFF1A2234)
private val AccentBlue = Color(0xFF38BDF8)

private val ADJUSTMENT_CONTROLS = listOf(
    "Brightness", "Contrast", "Saturation", "Exposure",
    "Highlights", "Shadows", "Temperature", "Tint",
    "Sharpness", "Noise"
)
private val BG_CUSTOM_PALETTE = listOf(
    0xFFFFFFFFL, 0xFFD6EAF8L, 0xFFBBDEFBL, 0xFFE8F5E9L, 0xFFFFF8E1L, 0xFFF3E5F5L, 0xFFE0E0E0L
)
private val TEXT_COLOR_PALETTE = listOf(
    0xFF000000L, 0xFFFFFFFFL, 0xFF1565C0L, 0xFFB91C1CL, 0xFF166534L
)

@Composable
fun PhotoEditorRoute(
    initialImageUri: String?,
    onBack: () -> Unit,
    onOpenInPrintStudio: (uri: String, widthMm: Double, heightMm: Double, dpi: Int) -> Unit = { _, _, _, _ -> },
    viewModel: PhotoEditorViewModel = hiltViewModel()
) {
    LaunchedEffect(initialImageUri) {
        viewModel.loadInitialImageIfNeeded(initialImageUri)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    PhotoEditorScreen(
        uiState = uiState,
        onBack = onBack,
        onOpenInPrintStudio = onOpenInPrintStudio,
        viewModel = viewModel
    )
}

@Composable
fun PhotoEditorScreen(
    uiState: PhotoEditorUiState,
    onBack: () -> Unit,
    viewModel: PhotoEditorViewModel,
    modifier: Modifier = Modifier,
    onOpenInPrintStudio: (uri: String, widthMm: Double, heightMm: Double, dpi: Int) -> Unit = { _, _, _, _ -> }
) {
    val context = LocalContext.current
    var showCustomPresetDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showExportHistoryDialog by remember { mutableStateOf(false) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (granted) viewModel.openCameraRetake()
    }

    val documentImagePicker = rememberLauncherForActivityResult(
        contract = OpenImageDocumentContract()
    ) { result ->
        if (result != null) {
            OpenImageDocumentContract.retainPersistableReadPermissionIfGranted(context, result)
            viewModel.loadImage(result.uri, autoDetectBoundary = true)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.loadImage(uri, autoDetectBoundary = true)
        }
    }

    val extraPdfImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.addExtraPdfImage(uri)
    }

    val safExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(uiState.project.exportSettings.format.mimeType)
    ) { destUri ->
        if (destUri != null) viewModel.copyLastExportToSaf(destUri)
    }

    fun shareFile(file: File, mimeType: String) {
        runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share ${file.name}"))
        }.onFailure { err ->
            Toast.makeText(context, err.localizedMessage ?: "Share failed", Toast.LENGTH_SHORT).show()
        }
    }

    // Inline CameraX capture for Retake / Capture
    if (uiState.showCameraRetake) {
        if (hasCameraPermission) {
            SmartCameraView(
                title = stringResource(CoreUiR.string.editor_pick_camera),
                applySystemBarsPadding = true,
                onDismiss = viewModel::dismissCameraRetake,
                onOpenGallery = {
                    viewModel.dismissCameraRetake()
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onPhotoCaptured = { uri ->
                    viewModel.loadImage(uri, autoDetectBoundary = true)
                },
                modifier = Modifier.fillMaxSize()
            )
            return
        } else {
            LaunchedEffect(Unit) {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
    }

    if (showCustomPresetDialog) {
        CreateCustomPresetDialog(
            onDismiss = { showCustomPresetDialog = false },
            onSave = { preset ->
                showCustomPresetDialog = false
                viewModel.saveCustomPreset(preset)
            }
        )
    }

    if (showRenameDialog) {
        RenameImageDialog(
            currentName = uiState.project.displayName,
            onDismiss = { showRenameDialog = false },
            onConfirm = { newName ->
                showRenameDialog = false
                viewModel.updateImageName(newName)
            }
        )
    }

    if (showExportHistoryDialog) {
        ExportHistoryDialog(
            records = uiState.exportHistory,
            onShare = { rec -> shareFile(File(rec.filePath), rec.format.mimeType) },
            onDismiss = { showExportHistoryDialog = false }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkSurface)
    ) {
        // 1. TOP TOOLBAR (Back, Image Name, Undo, Redo, Reset, Save/Export)
        Surface(color = DarkPanel, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(CoreUiR.string.action_back),
                        tint = Color.White
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showRenameDialog = true }
                        .padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = uiState.project.displayName,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val summary = uiState.dpiSummary
                    Text(
                        text = if (uiState.hasImage) {
                            "${summary.finalWidthPx}×${summary.finalHeightPx} px • ${summary.dpi} DPI • ${"%.1f".format(summary.printWidthMm)}×${"%.1f".format(summary.printHeightMm)} mm"
                        } else {
                            stringResource(CoreUiR.string.editor_subtitle_empty)
                        },
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = viewModel::undo, enabled = uiState.canUndo) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Undo,
                        contentDescription = stringResource(CoreUiR.string.action_undo),
                        tint = if (uiState.canUndo) Color.White else Color(0xFF475569)
                    )
                }
                IconButton(onClick = viewModel::redo, enabled = uiState.canRedo) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Redo,
                        contentDescription = stringResource(CoreUiR.string.action_redo),
                        tint = if (uiState.canRedo) Color.White else Color(0xFF475569)
                    )
                }
                IconButton(onClick = viewModel::resetAllEdits, enabled = uiState.hasImage) {
                    Icon(
                        imageVector = Icons.Outlined.RestartAlt,
                        contentDescription = stringResource(CoreUiR.string.action_reset),
                        tint = if (uiState.hasImage) Color.White else Color(0xFF475569)
                    )
                }
                Button(
                    onClick = { viewModel.selectTool(EditorToolTab.EXPORT) },
                    enabled = uiState.hasImage,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color(0xFF0F172A)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Text(stringResource(CoreUiR.string.action_export), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Status / Error Banner with Retry & Choose Another Image actions
        val bannerText = uiState.errorMessage ?: uiState.statusMessage
        if (bannerText != null) {
            val isError = uiState.errorMessage != null
            Surface(
                color = if (isError) Color(0xFF7F1D1D) else Color(0xFF064E3B),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = bannerText,
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (isError && uiState.canRetryImport) {
                        TextButton(onClick = viewModel::retryLastImport) {
                            Text(
                                stringResource(CoreUiR.string.action_retry),
                                color = Color(0xFFFDE68A),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    if (isError) {
                        TextButton(
                            onClick = {
                                documentImagePicker.launch(OpenImageDocumentContract.SUPPORTED_IMAGE_MIMES)
                            }
                        ) {
                            Text(
                                stringResource(CoreUiR.string.action_choose_another),
                                color = AccentBlue,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        TextButton(onClick = viewModel::clearStatusBanner) {
                            Text(stringResource(CoreUiR.string.action_ok), color = Color.White, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // 2. MAIN DARK CANVAS (or Empty Import State)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (!uiState.hasImage) {
                EmptyEditorStarter(
                    errorMessage = uiState.errorMessage,
                    canRetry = uiState.canRetryImport,
                    onRetry = viewModel::retryLastImport,
                    onCaptureCamera = {
                        if (hasCameraPermission) viewModel.openCameraRetake()
                        else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onPickPhotoPicker = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onPickDocument = {
                        documentImagePicker.launch(OpenImageDocumentContract.SUPPORTED_IMAGE_MIMES)
                    }
                )
            } else {
                PhotoEditorCanvas(
                    previewFrame = uiState.previewFrame,
                    committedAdjustments = uiState.project.adjustments,
                    committedStraightenDegrees = uiState.project.crop.straightenDegrees,
                    committedQuad = uiState.project.crop.quad,
                    committedTextLayers = uiState.project.textLayers,
                    liveQuadFlow = viewModel.liveQuad,
                    liveStraightenFlow = viewModel.liveStraightenDegrees,
                    liveAdjustmentsFlow = viewModel.liveAdjustments,
                    liveTextLayersFlow = viewModel.liveTextLayers,
                    activeTool = uiState.activeTool,
                    selectedTextLayerId = uiState.selectedTextLayerId,
                    isRendering = uiState.isRenderingPreview,
                    isDetectingBoundary = uiState.isDetectingBoundary,
                    activeBrushColor = Color(uiState.activeBrushColorArgb),
                    onCornerDragged = viewModel::updateCropCornerLive,
                    onCornerDragFinished = viewModel::commitCropCornerGesture,
                    onBrushStrokeFinished = viewModel::addBrushStroke,
                    onTextLayerMovedLive = viewModel::moveTextLayerLive,
                    onTextLayerMoveFinished = viewModel::commitTextLayerGesture,
                    onTextLayerSelected = viewModel::selectTextLayer,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // 3. CONTEXTUAL TOOL CONTROLS PANEL
        if (uiState.hasImage) {
            Surface(
                color = DarkPanel,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    when (uiState.activeTool) {
                        EditorToolTab.CROP -> CropControlsPanel(uiState, viewModel)
                        EditorToolTab.ROTATE -> RotateControlsPanel(uiState, viewModel)
                        EditorToolTab.ADJUST -> AdjustControlsPanel(uiState, viewModel)
                        EditorToolTab.FILTERS -> FiltersControlsPanel(uiState, viewModel)
                        EditorToolTab.BACKGROUND -> BackgroundControlsPanel(uiState, viewModel)
                        EditorToolTab.TEXT -> TextControlsPanel(uiState, viewModel)
                        EditorToolTab.ERASER -> EraserControlsPanel(uiState, viewModel)
                        EditorToolTab.DPI_AND_SIZE -> DpiAndSizePanel(
                            uiState = uiState,
                            viewModel = viewModel,
                            onCreateCustomPreset = { showCustomPresetDialog = true },
                            onOpenInPrintStudio = {
                                viewModel.preparePrintStudioHandoff(onOpenInPrintStudio)
                            }
                        )
                        EditorToolTab.EXPORT -> ExportControlsPanel(
                            uiState = uiState,
                            viewModel = viewModel,
                            onAddPdfImage = { extraPdfImagePicker.launch(arrayOf("image/*")) },
                            onSaveViaSaf = {
                                val name = uiState.lastExportResult?.outputFile?.name
                                    ?: "${uiState.project.displayName}.${uiState.project.exportSettings.format.extension}"
                                safExportLauncher.launch(name)
                            },
                            onShareExport = {
                                uiState.lastExportResult?.let { res ->
                                    shareFile(res.outputFile, res.historyRecord.format.mimeType)
                                }
                            },
                            onShowHistory = { showExportHistoryDialog = true },
                            onOpenInPrintStudio = {
                                viewModel.preparePrintStudioHandoff(onOpenInPrintStudio)
                            }
                        )
                        EditorToolTab.RETAKE -> Unit
                    }
                }
            }
        }

        // 4. BOTTOM TOOLBAR (Retake, Crop, Rotate, Adjust, Text, Filters, Background, Eraser, DPI & Size, Export)
        Surface(color = Color(0xFF0B1120), modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                EditorToolTab.entries.forEach { tab ->
                    val selected = uiState.activeTool == tab && tab != EditorToolTab.RETAKE
                    BottomToolItem(
                        tab = tab,
                        selected = selected,
                        onClick = {
                            if (tab == EditorToolTab.RETAKE) {
                                if (hasCameraPermission) viewModel.openCameraRetake()
                                else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            } else {
                                viewModel.selectTool(tab)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyEditorStarter(
    errorMessage: String?,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onCaptureCamera: () -> Unit,
    onPickPhotoPicker: () -> Unit,
    onPickDocument: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.PhotoSizeSelectLarge,
            contentDescription = null,
            tint = AccentBlue,
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = stringResource(CoreUiR.string.editor_empty_title),
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(CoreUiR.string.editor_empty_desc),
            color = Color(0xFF94A3B8),
            fontSize = 13.sp
        )
        if (errorMessage != null) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                color = Color(0xFF450A0A),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(text = errorMessage, color = Color(0xFFFCA5A5), fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (canRetry) {
                            Button(
                                onClick = onRetry,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFFF59E0B),
                                    contentColor = Color(0xFF0F172A)
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(CoreUiR.string.action_retry), fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedButton(
                            onClick = onPickDocument,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(CoreUiR.string.action_choose_another), color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onCaptureCamera,
            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color(0xFF0F172A)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(CoreUiR.string.editor_pick_camera), fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onPickPhotoPicker,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.PhotoSizeSelectLarge, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(CoreUiR.string.editor_pick_gallery), color = Color.White)
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onPickDocument,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(CoreUiR.string.editor_pick_files), color = Color.White)
        }
    }
}

@Composable
private fun CropControlsPanel(uiState: PhotoEditorUiState, viewModel: PhotoEditorViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = viewModel::detectDocumentBoundary,
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color(0xFF0F172A)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(CoreUiR.string.editor_auto_detect), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            DarkChip(
                label = stringResource(
                    if (uiState.project.crop.perspectiveEnabled) {
                        CoreUiR.string.editor_perspective_on
                    } else {
                        CoreUiR.string.editor_perspective_off
                    }
                ),
                selected = uiState.project.crop.perspectiveEnabled,
                onClick = { viewModel.setPerspectiveEnabled(!uiState.project.crop.perspectiveEnabled) }
            )
            DarkChip(
                label = stringResource(CoreUiR.string.editor_reset_crop),
                selected = false,
                onClick = viewModel::resetCrop
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CropAspectPreset.entries.forEach { preset ->
                val labelRes = preset.labelResOrNull()
                DarkChip(
                    label = if (labelRes != null) stringResource(labelRes) else preset.label,
                    selected = uiState.project.crop.aspectPreset == preset,
                    onClick = { viewModel.selectAspectPreset(preset) }
                )
            }
        }

        StraightenSliderLeaf(
            committedDegrees = uiState.project.crop.straightenDegrees,
            liveDegreesFlow = viewModel.liveStraightenDegrees,
            onValueChange = viewModel::updateStraightenLive,
            onValueChangeFinished = viewModel::commitStraightenGesture
        )
    }
}

@Composable
private fun StraightenSliderLeaf(
    committedDegrees: Float,
    liveDegreesFlow: StateFlow<Float?>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit
) {
    val liveDegrees by liveDegreesFlow.collectAsStateWithLifecycle()
    val displayed = liveDegrees ?: committedDegrees
    DarkSliderRow(
        label = stringResource(CoreUiR.string.editor_straighten),
        valueText = "${"%.1f".format(displayed)}°",
        value = displayed,
        valueRange = -45f..45f,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished
    )
}

@Composable
private fun RotateControlsPanel(uiState: PhotoEditorUiState, viewModel: PhotoEditorViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DarkActionChip(
                label = stringResource(CoreUiR.string.editor_rotate_left),
                icon = Icons.AutoMirrored.Outlined.RotateLeft,
                onClick = { viewModel.rotate90(clockwise = false) },
                modifier = Modifier.weight(1f)
            )
            DarkActionChip(
                label = stringResource(CoreUiR.string.editor_rotate_right),
                icon = Icons.AutoMirrored.Outlined.RotateRight,
                onClick = { viewModel.rotate90(clockwise = true) },
                modifier = Modifier.weight(1f)
            )
            DarkActionChip(
                label = stringResource(CoreUiR.string.editor_flip_h),
                icon = Icons.Outlined.Flip,
                onClick = viewModel::toggleFlipHorizontal,
                modifier = Modifier.weight(1f)
            )
            DarkActionChip(
                label = stringResource(CoreUiR.string.editor_flip_v),
                icon = Icons.Outlined.Flip,
                onClick = viewModel::toggleFlipVertical,
                modifier = Modifier.weight(1f)
            )
        }
        StraightenSliderLeaf(
            committedDegrees = uiState.project.crop.straightenDegrees,
            liveDegreesFlow = viewModel.liveStraightenDegrees,
            onValueChange = viewModel::updateStraightenLive,
            onValueChangeFinished = viewModel::commitStraightenGesture
        )
    }
}

@Composable
private fun AdjustControlsPanel(uiState: PhotoEditorUiState, viewModel: PhotoEditorViewModel) {
    val adj = uiState.project.adjustments
    var selectedControl by remember { mutableStateOf("Brightness") }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DarkChip(stringResource(CoreUiR.string.editor_doc_enhance), adj.documentEnhancement) {
                viewModel.updateAdjustments { it.copy(documentEnhancement = !it.documentEnhancement) }
            }
            DarkChip(stringResource(CoreUiR.string.editor_grayscale), adj.grayscale) {
                viewModel.updateAdjustments { it.copy(grayscale = !it.grayscale) }
            }
            DarkChip(stringResource(CoreUiR.string.editor_bw), adj.blackAndWhite) {
                viewModel.updateAdjustments { it.copy(blackAndWhite = !it.blackAndWhite) }
            }
            DarkChip(stringResource(CoreUiR.string.action_reset), false) { viewModel.resetAdjustments() }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ADJUSTMENT_CONTROLS.forEach { name ->
                DarkChip(
                    label = stringResource(adjustmentControlChipRes(name)),
                    selected = selectedControl == name
                ) {
                    selectedControl = name
                }
            }
        }

        AdjustActiveSliderLeaf(
            selectedControl = selectedControl,
            committedAdjustments = adj,
            liveAdjustmentsFlow = viewModel.liveAdjustments,
            onUpdateLive = viewModel::updateAdjustmentsLive,
            onCommit = viewModel::commitAdjustmentGesture
        )
    }
}

@Composable
private fun AdjustActiveSliderLeaf(
    selectedControl: String,
    committedAdjustments: PhotoAdjustments,
    liveAdjustmentsFlow: StateFlow<PhotoAdjustments?>,
    onUpdateLive: ((PhotoAdjustments) -> PhotoAdjustments) -> Unit,
    onCommit: () -> Unit
) {
    val liveAdj by liveAdjustmentsFlow.collectAsStateWithLifecycle()
    val adj = liveAdj ?: committedAdjustments

    when (selectedControl) {
        "Brightness" -> DarkSliderRow(
            label = stringResource(CoreUiR.string.adj_brightness),
            valueText = "${(adj.brightness * 100).toInt()}",
            value = adj.brightness,
            valueRange = -1f..1f,
            onValueChange = { v -> onUpdateLive { it.copy(brightness = v) } },
            onValueChangeFinished = onCommit
        )
        "Contrast" -> DarkSliderRow(
            label = stringResource(CoreUiR.string.adj_contrast),
            valueText = "${(adj.contrast * 100).toInt()}%",
            value = adj.contrast,
            valueRange = 0.4f..2.2f,
            onValueChange = { v -> onUpdateLive { it.copy(contrast = v) } },
            onValueChangeFinished = onCommit
        )
        "Saturation" -> DarkSliderRow(
            label = stringResource(CoreUiR.string.adj_saturation),
            valueText = "${(adj.saturation * 100).toInt()}%",
            value = adj.saturation,
            valueRange = 0f..2f,
            onValueChange = { v -> onUpdateLive { it.copy(saturation = v) } },
            onValueChangeFinished = onCommit
        )
        "Exposure" -> DarkSliderRow(
            label = stringResource(CoreUiR.string.adj_exposure),
            valueText = "${"%.1f".format(adj.exposure)} EV",
            value = adj.exposure,
            valueRange = -2f..2f,
            onValueChange = { v -> onUpdateLive { it.copy(exposure = v) } },
            onValueChangeFinished = onCommit
        )
        "Highlights" -> DarkSliderRow(
            label = stringResource(CoreUiR.string.adj_highlights),
            valueText = "${(adj.highlights * 100).toInt()}",
            value = adj.highlights,
            valueRange = -1f..1f,
            onValueChange = { v -> onUpdateLive { it.copy(highlights = v) } },
            onValueChangeFinished = onCommit
        )
        "Shadows" -> DarkSliderRow(
            label = stringResource(CoreUiR.string.adj_shadows),
            valueText = "${(adj.shadows * 100).toInt()}",
            value = adj.shadows,
            valueRange = -1f..1f,
            onValueChange = { v -> onUpdateLive { it.copy(shadows = v) } },
            onValueChangeFinished = onCommit
        )
        "Temperature" -> DarkSliderRow(
            label = stringResource(CoreUiR.string.adj_temperature),
            valueText = "${(adj.temperature * 100).toInt()}",
            value = adj.temperature,
            valueRange = -1f..1f,
            onValueChange = { v -> onUpdateLive { it.copy(temperature = v) } },
            onValueChangeFinished = onCommit
        )
        "Tint" -> DarkSliderRow(
            label = stringResource(CoreUiR.string.adj_tint),
            valueText = "${(adj.tint * 100).toInt()}",
            value = adj.tint,
            valueRange = -1f..1f,
            onValueChange = { v -> onUpdateLive { it.copy(tint = v) } },
            onValueChangeFinished = onCommit
        )
        "Sharpness" -> DarkSliderRow(
            label = stringResource(CoreUiR.string.adj_sharpness),
            valueText = "${(adj.sharpness * 100).toInt()}%",
            value = adj.sharpness,
            valueRange = 0f..1f,
            onValueChange = { v -> onUpdateLive { it.copy(sharpness = v) } },
            onValueChangeFinished = onCommit
        )
        "Noise" -> DarkSliderRow(
            label = stringResource(CoreUiR.string.adj_noise),
            valueText = "${(adj.noiseReduction * 100).toInt()}%",
            value = adj.noiseReduction,
            valueRange = 0f..1f,
            onValueChange = { v -> onUpdateLive { it.copy(noiseReduction = v) } },
            onValueChangeFinished = onCommit
        )
    }
}

@Composable
private fun FiltersControlsPanel(uiState: PhotoEditorUiState, viewModel: PhotoEditorViewModel) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        EditorFilterPreset.entries.forEach { preset ->
            DarkChip(
                label = stringResource(preset.labelRes()),
                selected = uiState.project.adjustments.filterPreset == preset,
                onClick = { viewModel.selectFilterPreset(preset) }
            )
        }
    }
}

@Composable
private fun BackgroundControlsPanel(uiState: PhotoEditorUiState, viewModel: PhotoEditorViewModel) {
    val bg = uiState.project.background

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            EditorBackgroundMode.entries.forEach { mode ->
                DarkChip(
                    label = stringResource(mode.labelRes()),
                    selected = bg.mode == mode,
                    onClick = { viewModel.updateBackground { it.copy(mode = mode) } }
                )
            }
        }

        if (bg.mode == EditorBackgroundMode.CUSTOM_SOLID) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BG_CUSTOM_PALETTE.forEach { argb ->
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                width = if (bg.customColorArgb == argb) 2.5.dp else 1.dp,
                                color = if (bg.customColorArgb == argb) AccentBlue else Color(0xFF64748B),
                                shape = CircleShape
                            )
                            .clickable {
                                viewModel.updateBackground { it.copy(customColorArgb = argb) }
                            }
                    )
                }
            }
        }

        if (bg.mode != EditorBackgroundMode.ORIGINAL) {
            DarkSliderRow(
                label = stringResource(CoreUiR.string.editor_bg_edge),
                valueText = "${(bg.edgeFeather * 100).toInt()}%",
                value = bg.edgeFeather,
                valueRange = 0f..1f,
                onValueChange = { v -> viewModel.updateBackgroundLive { it.copy(edgeFeather = v) } },
                onValueChangeFinished = viewModel::commitBackgroundGesture
            )

            Text(
                text = stringResource(CoreUiR.string.editor_bg_hint),
                color = Color(0xFF94A3B8),
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun TextControlsPanel(uiState: PhotoEditorUiState, viewModel: PhotoEditorViewModel) {
    var draftText by remember { mutableStateOf("") }
    val selected = uiState.project.textLayers.firstOrNull { it.id == uiState.selectedTextLayerId }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draftText,
                onValueChange = { draftText = it },
                placeholder = { Text(stringResource(CoreUiR.string.editor_text_placeholder), fontSize = 12.sp) },
                singleLine = true,
                colors = darkTextFieldColors(),
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    if (draftText.isNotBlank()) {
                        viewModel.addTextLayer(draftText)
                        draftText = ""
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color(0xFF0F172A))
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(stringResource(CoreUiR.string.action_add), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (selected != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EditorTextFont.entries.forEach { font ->
                    DarkChip(font.label, selected.font == font) {
                        viewModel.updateTextLayer(selected.id) { it.copy(font = font) }
                    }
                }
                TEXT_COLOR_PALETTE.forEach { argb ->
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                width = if (selected.colorArgb == argb) 2.dp else 1.dp,
                                color = if (selected.colorArgb == argb) AccentBlue else Color(0xFF64748B),
                                shape = CircleShape
                            )
                            .clickable {
                                viewModel.updateTextLayer(selected.id) { it.copy(colorArgb = argb) }
                            }
                    )
                }
                IconButton(onClick = { viewModel.removeTextLayer(selected.id) }) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = stringResource(CoreUiR.string.editor_cd_delete_text),
                        tint = Color(0xFFF87171)
                    )
                }
            }
            TextActiveSlidersLeaf(
                selectedId = selected.id,
                committedLayers = uiState.project.textLayers,
                liveLayersFlow = viewModel.liveTextLayers,
                onUpdateLive = viewModel::updateTextLayerLive,
                onCommit = viewModel::commitTextLayerGesture
            )
        } else if (uiState.project.textLayers.isNotEmpty()) {
            Text(
                text = stringResource(CoreUiR.string.editor_text_drag_hint),
                color = Color(0xFF94A3B8),
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun TextActiveSlidersLeaf(
    selectedId: String,
    committedLayers: List<TextAnnotationLayer>,
    liveLayersFlow: StateFlow<List<TextAnnotationLayer>?>,
    onUpdateLive: (String, (TextAnnotationLayer) -> TextAnnotationLayer) -> Unit,
    onCommit: () -> Unit
) {
    val liveLayers by liveLayersFlow.collectAsStateWithLifecycle()
    val layer = (liveLayers ?: committedLayers).firstOrNull { it.id == selectedId } ?: return

    DarkSliderRow(
        label = stringResource(CoreUiR.string.editor_font_size),
        valueText = "${layer.fontSizeSp.toInt()} sp",
        value = layer.fontSizeSp,
        valueRange = 10f..48f,
        onValueChange = { v -> onUpdateLive(selectedId) { it.copy(fontSizeSp = v) } },
        onValueChangeFinished = onCommit
    )

    DarkSliderRow(
        label = stringResource(CoreUiR.string.editor_rotate_text),
        valueText = "${layer.rotationDegrees.toInt()}°",
        value = layer.rotationDegrees,
        valueRange = -180f..180f,
        onValueChange = { v -> onUpdateLive(selectedId) { it.copy(rotationDegrees = v) } },
        onValueChangeFinished = onCommit
    )
}

@Composable
private fun EraserControlsPanel(uiState: PhotoEditorUiState, viewModel: PhotoEditorViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DarkChip(stringResource(CoreUiR.string.editor_erase_to_bg), uiState.activeBrushMode == BrushStrokeMode.ERASE_TO_BACKGROUND) {
                viewModel.setBrushMode(BrushStrokeMode.ERASE_TO_BACKGROUND)
            }
            DarkChip(stringResource(CoreUiR.string.editor_restore_subject), uiState.activeBrushMode == BrushStrokeMode.RESTORE_ORIGINAL) {
                viewModel.setBrushMode(BrushStrokeMode.RESTORE_ORIGINAL)
            }
            DarkChip(stringResource(CoreUiR.string.editor_draw_mark), uiState.activeBrushMode == BrushStrokeMode.DRAW_ANNOTATION) {
                viewModel.setBrushMode(BrushStrokeMode.DRAW_ANNOTATION)
            }
            if (uiState.project.brushStrokes.isNotEmpty()) {
                DarkChip(stringResource(CoreUiR.string.editor_clear_strokes), false) { viewModel.clearBrushStrokes() }
            }
        }
        DarkSliderRow(
            label = stringResource(CoreUiR.string.editor_brush_size),
            valueText = "${(uiState.activeBrushRadius * 1000).toInt()}",
            value = uiState.activeBrushRadius,
            valueRange = 0.01f..0.12f,
            onValueChange = viewModel::setBrushRadius
        )
        Text(
            text = stringResource(CoreUiR.string.editor_brush_hint),
            color = Color(0xFF94A3B8),
            fontSize = 11.sp
        )
    }
}

@Composable
private fun DpiAndSizePanel(
    uiState: PhotoEditorUiState,
    viewModel: PhotoEditorViewModel,
    onCreateCustomPreset: () -> Unit,
    onOpenInPrintStudio: () -> Unit
) {
    val dpi = uiState.project.dpiSettings
    val summary = uiState.dpiSummary

    var customDpiInput by remember(dpi.dpi) { mutableStateOf(dpi.dpi.toString()) }
    var physWInput by remember(dpi.physicalWidth, dpi.unit) { mutableStateOf("%.1f".format(dpi.physicalWidth)) }
    var physHInput by remember(dpi.physicalHeight, dpi.unit) { mutableStateOf("%.1f".format(dpi.physicalHeight)) }
    var pxWInput by remember(dpi.outputWidthPx) { mutableStateOf(dpi.outputWidthPx.toString()) }
    var pxHInput by remember(dpi.outputHeightPx) { mutableStateOf(dpi.outputHeightPx.toString()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Configurable Exam Presets Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                stringResource(CoreUiR.string.editor_dpi_presets_title),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            TextButton(onClick = onCreateCustomPreset) {
                Text(stringResource(CoreUiR.string.editor_custom_preset), color = AccentBlue, fontSize = 11.sp)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            uiState.presets.forEach { preset ->
                DarkChip(
                    label = preset.name,
                    selected = uiState.project.activePresetId == preset.id,
                    onClick = { viewModel.applyExamPreset(preset) }
                )
            }
        }
        Text(
            text = stringResource(CoreUiR.string.editor_preset_disclaimer),
            color = Color(0xFFFBBF24),
            fontSize = 10.sp
        )

        // Operation A vs Operation B selector
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DarkChip(
                label = stringResource(CoreUiR.string.editor_dpi_metadata_only),
                selected = dpi.operationMode == DpiOperationMode.METADATA_ONLY,
                onClick = { viewModel.setDpiOperationMode(DpiOperationMode.METADATA_ONLY) }
            )
            DarkChip(
                label = stringResource(CoreUiR.string.editor_dpi_resample),
                selected = dpi.operationMode == DpiOperationMode.RESAMPLE_PIXELS,
                onClick = { viewModel.setDpiOperationMode(DpiOperationMode.RESAMPLE_PIXELS) }
            )
        }

        // DPI Presets (72, 96, 150, 200, 300, 600 + Custom)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DpiDimensionCalculator.DPI_PRESETS.forEach { presetDpi ->
                DarkChip(
                    label = stringResource(CoreUiR.string.editor_dpi_badge, presetDpi.toString()),
                    selected = dpi.dpi == presetDpi,
                    onClick = { viewModel.setDpiValue(presetDpi) }
                )
            }
            OutlinedTextField(
                value = customDpiInput,
                onValueChange = { raw ->
                    customDpiInput = raw.filter(Char::isDigit).take(4)
                    customDpiInput.toIntOrNull()?.let { if (it >= 36) viewModel.setDpiValue(it) }
                },
                label = { Text(stringResource(CoreUiR.string.editor_custom_dpi), fontSize = 10.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = darkTextFieldColors(),
                modifier = Modifier.width(100.dp)
            )
        }

        // Physical Unit + Aspect Lock
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PhysicalUnit.entries.forEach { unit ->
                DarkChip(unit.symbol.uppercase(), dpi.unit == unit) {
                    viewModel.setPhysicalUnit(unit)
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            IconButton(onClick = viewModel::toggleAspectLock) {
                Icon(
                    imageVector = if (dpi.lockAspectRatio) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    contentDescription = stringResource(CoreUiR.string.editor_cd_lock_aspect),
                    tint = if (dpi.lockAspectRatio) AccentBlue else Color(0xFF94A3B8)
                )
            }
        }

        // Physical Width & Height inputs
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = physWInput,
                onValueChange = { raw ->
                    physWInput = raw
                    raw.toDoubleOrNull()?.let { if (it > 0) viewModel.setPhysicalWidth(it) }
                },
                label = { Text(stringResource(CoreUiR.string.editor_width_unit, dpi.unit.symbol), fontSize = 10.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                colors = darkTextFieldColors(),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = physHInput,
                onValueChange = { raw ->
                    physHInput = raw
                    raw.toDoubleOrNull()?.let { if (it > 0) viewModel.setPhysicalHeight(it) }
                },
                label = { Text(stringResource(CoreUiR.string.editor_height_unit, dpi.unit.symbol), fontSize = 10.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                colors = darkTextFieldColors(),
                modifier = Modifier.weight(1f)
            )
        }

        // Output Pixel Width & Height inputs
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = pxWInput,
                onValueChange = { raw ->
                    pxWInput = raw.filter(Char::isDigit).take(4)
                    pxWInput.toIntOrNull()?.let { if (it >= 16) viewModel.setOutputPixels(it, null) }
                },
                label = { Text(stringResource(CoreUiR.string.editor_output_w_px), fontSize = 10.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = darkTextFieldColors(),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = pxHInput,
                onValueChange = { raw ->
                    pxHInput = raw.filter(Char::isDigit).take(4)
                    pxHInput.toIntOrNull()?.let { if (it >= 16) viewModel.setOutputPixels(null, it) }
                },
                label = { Text(stringResource(CoreUiR.string.editor_output_h_px), fontSize = 10.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = darkTextFieldColors(),
                modifier = Modifier.weight(1f)
            )
        }

        // Live Pixel & Print Summary + Honest Upscaling / Metadata notes
        Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "${summary.finalWidthPx}×${summary.finalHeightPx} px @ ${summary.dpi} DPI  |  ${"%.1f".format(summary.printWidthMm)}×${"%.1f".format(summary.printHeightMm)} mm (${"%.2f".format(summary.printWidthInches)}×${"%.2f".format(summary.printHeightInches)} in)",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                summary.metadataNote?.let {
                    Text(text = it, color = AccentBlue, fontSize = 11.sp)
                }
                summary.upscaleWarning?.let {
                    Text(text = it, color = Color(0xFFFBBF24), fontSize = 11.sp)
                }
            }
        }

        OutlinedButton(
            onClick = onOpenInPrintStudio,
            enabled = !uiState.isExporting,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.Print, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(CoreUiR.string.editor_arrange_print), color = Color.White, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ExportControlsPanel(
    uiState: PhotoEditorUiState,
    viewModel: PhotoEditorViewModel,
    onAddPdfImage: () -> Unit,
    onSaveViaSaf: () -> Unit,
    onShareExport: () -> Unit,
    onShowHistory: () -> Unit,
    onOpenInPrintStudio: () -> Unit
) {
    val exp = uiState.project.exportSettings
    var targetValueText by remember(exp.targetSizeValue) { mutableStateOf("%.0f".format(exp.targetSizeValue)) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Format chooser
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EditorExportFormat.entries.forEach { fmt ->
                DarkChip(fmt.label, exp.format == fmt) { viewModel.setExportFormat(fmt) }
            }
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = onShowHistory) {
                Text(
                    stringResource(CoreUiR.string.editor_history_btn, uiState.exportHistory.size.toString()),
                    color = AccentBlue,
                    fontSize = 11.sp
                )
            }
        }

        // Quality slider for JPEG / WebP / PDF
        if (exp.format != EditorExportFormat.PNG) {
            DarkSliderRow(
                label = stringResource(CoreUiR.string.editor_export_quality),
                valueText = "${exp.jpegQuality}%",
                value = exp.jpegQuality.toFloat(),
                valueRange = 20f..100f
            ) { v -> viewModel.updateExportSettings { it.copy(jpegQuality = v.toInt()) } }
        }

        // Target File Size Optimizer (KB / MB)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(CoreUiR.string.editor_target_max_size), color = Color.White, fontSize = 12.sp)
            Switch(
                checked = exp.targetFileSizeEnabled,
                onCheckedChange = { enabled ->
                    viewModel.updateExportSettings { it.copy(targetFileSizeEnabled = enabled) }
                }
            )
            if (exp.targetFileSizeEnabled) {
                OutlinedTextField(
                    value = targetValueText,
                    onValueChange = { raw ->
                        targetValueText = raw
                        raw.toDoubleOrNull()?.let { v ->
                            if (v > 0) viewModel.updateExportSettings { it.copy(targetSizeValue = v) }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    colors = darkTextFieldColors(),
                    modifier = Modifier.width(84.dp)
                )
                TargetSizeUnit.entries.forEach { u ->
                    DarkChip(u.label, exp.targetSizeUnit == u) {
                        viewModel.updateExportSettings { it.copy(targetSizeUnit = u) }
                    }
                }
            }
        }

        // PDF-specific controls (Page size, Alignment, Margin, Multi-image)
        if (exp.format == EditorExportFormat.PDF) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PdfPageSizeOption.entries.forEach { pg ->
                    DarkChip(pg.label, exp.pdfPageSize == pg) {
                        viewModel.updateExportSettings { it.copy(pdfPageSize = pg) }
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PdfImageAlignment.entries.forEach { align ->
                    DarkChip(align.label, exp.pdfAlignment == align) {
                        viewModel.updateExportSettings { it.copy(pdfAlignment = align) }
                    }
                }
                DarkChip("+ ${exp.additionalPdfImageUris.size + 1}", false) {
                    onAddPdfImage()
                }
            }
            DarkSliderRow(
                label = stringResource(CoreUiR.string.editor_pdf_margins),
                valueText = "${exp.pdfMarginMm.toInt()} mm",
                value = exp.pdfMarginMm,
                valueRange = 0f..30f
            ) { v -> viewModel.updateExportSettings { it.copy(pdfMarginMm = v) } }
        }

        // Export action + Progress / Cancellation
        if (uiState.isExporting) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    progress = { uiState.exportProgress },
                    modifier = Modifier.fillMaxWidth(),
                    color = AccentBlue
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(uiState.exportStatusText, color = Color.White, fontSize = 11.sp)
                    TextButton(onClick = viewModel::cancelExport) {
                        Text(stringResource(CoreUiR.string.action_cancel), color = Color(0xFFF87171), fontSize = 12.sp)
                    }
                }
            }
        } else {
            Button(
                onClick = viewModel::startExport,
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = Color(0xFF0F172A)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    stringResource(CoreUiR.string.editor_generate_export, exp.format.label),
                    fontWeight = FontWeight.Bold
                )
            }
            OutlinedButton(
                onClick = onOpenInPrintStudio,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.Print, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(CoreUiR.string.editor_open_print_full), color = Color.White, fontSize = 12.sp)
            }
        }

        // Actual Export Result Card (File size, validation, Save to Device, SAF, Share)
        uiState.lastExportResult?.let { res ->
            val rec = res.historyRecord
            Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${rec.fileName} • ${FileSizeOptimizer.formatSize(rec.sizeBytes)} • ${rec.widthPx}×${rec.heightPx} px @ ${rec.dpi} DPI",
                        color = Color(0xFF34D399),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    res.warnings.forEach { w ->
                        Text(text = "• $w", color = Color(0xFFFBBF24), fontSize = 11.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = viewModel::saveLastExportToDevice, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(CoreUiR.string.action_save), color = Color.White, fontSize = 11.sp)
                        }
                        OutlinedButton(onClick = onSaveViaSaf, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(CoreUiR.string.action_save_as), color = Color.White, fontSize = 11.sp)
                        }
                        OutlinedButton(onClick = onShareExport, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Share, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(CoreUiR.string.action_share), color = Color.White, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomToolItem(
    tab: EditorToolTab,
    selected: Boolean,
    onClick: () -> Unit
) {
    val icon: ImageVector = when (tab) {
        EditorToolTab.RETAKE -> Icons.Outlined.CameraAlt
        EditorToolTab.CROP -> Icons.Outlined.Crop
        EditorToolTab.ROTATE -> Icons.AutoMirrored.Outlined.RotateRight
        EditorToolTab.ADJUST -> Icons.Outlined.Tune
        EditorToolTab.TEXT -> Icons.Outlined.TextFields
        EditorToolTab.FILTERS -> Icons.Outlined.FilterVintage
        EditorToolTab.BACKGROUND -> Icons.Outlined.Layers
        EditorToolTab.ERASER -> Icons.Outlined.CleaningServices
        EditorToolTab.DPI_AND_SIZE -> Icons.Outlined.PhotoSizeSelectLarge
        EditorToolTab.EXPORT -> Icons.Outlined.Download
    }
    val tabLabel = stringResource(tab.labelRes())

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color(0xFF1E3A5F) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = tabLabel,
            tint = if (selected) AccentBlue else Color(0xFFCBD5E1),
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = tabLabel,
            color = if (selected) AccentBlue else Color(0xFFCBD5E1),
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun DarkChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontSize = 11.sp, maxLines = 1) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color(0xFF0F172A),
            labelColor = Color(0xFFCBD5E1),
            selectedContainerColor = Color(0xFF0369A1),
            selectedLabelColor = Color.White
        )
    )
}

@Composable
private fun DarkActionChip(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = Color(0xFF0F172A),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.height(2.dp))
            Text(label, color = Color(0xFFCBD5E1), fontSize = 10.sp, maxLines = 1)
        }
    }
}

@Composable
private fun DarkSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChangeFinished: () -> Unit = {},
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color(0xFFCBD5E1),
            fontSize = 11.sp,
            modifier = Modifier.width(86.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = AccentBlue,
                activeTrackColor = AccentBlue,
                inactiveTrackColor = Color(0xFF334155)
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = valueText,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(48.dp)
        )
    }
}

@Composable
private fun darkTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedBorderColor = AccentBlue,
    unfocusedBorderColor = Color(0xFF475569),
    focusedLabelColor = AccentBlue,
    unfocusedLabelColor = Color(0xFF94A3B8),
    focusedPlaceholderColor = Color(0xFF64748B),
    unfocusedPlaceholderColor = Color(0xFF64748B)
)

@Composable
private fun CreateCustomPresetDialog(
    onDismiss: () -> Unit,
    onSave: (ExamDocumentPreset) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var widthMm by remember { mutableStateOf("35") }
    var heightMm by remember { mutableStateOf("45") }
    var dpi by remember { mutableStateOf("300") }
    var maxKb by remember { mutableStateOf("50") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(CoreUiR.string.editor_custom_preset_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(CoreUiR.string.editor_custom_preset_dialog_hint),
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(CoreUiR.string.editor_preset_name)) },
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = widthMm,
                        onValueChange = { widthMm = it },
                        label = { Text(stringResource(CoreUiR.string.editor_width_mm)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = heightMm,
                        onValueChange = { heightMm = it },
                        label = { Text(stringResource(CoreUiR.string.editor_height_mm)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dpi,
                        onValueChange = { dpi = it.filter(Char::isDigit) },
                        label = { Text(stringResource(CoreUiR.string.editor_dpi_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = maxKb,
                        onValueChange = { maxKb = it.filter(Char::isDigit) },
                        label = { Text(stringResource(CoreUiR.string.editor_max_kb)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val w = widthMm.toDoubleOrNull()?.coerceAtLeast(5.0) ?: 35.0
                    val h = heightMm.toDoubleOrNull()?.coerceAtLeast(5.0) ?: 45.0
                    val d = dpi.toIntOrNull()?.coerceIn(72, 1200) ?: 300
                    val kb = maxKb.toIntOrNull()?.coerceAtLeast(5) ?: 50
                    onSave(
                        ExamDocumentPreset(
                            id = "custom_${System.currentTimeMillis()}",
                            name = name.trim().ifBlank { "Custom ${w.toInt()}×${h.toInt()}mm" },
                            description = "User preset from official notification",
                            widthPhysical = w,
                            heightPhysical = h,
                            unit = PhysicalUnit.MILLIMETRES,
                            dpi = d,
                            maxFileSizeKb = kb,
                            acceptedFormats = listOf(EditorExportFormat.JPEG),
                            aspectPreset = CropAspectPreset.FREE,
                            backgroundRequirement = EditorBackgroundMode.ORIGINAL,
                            isCustomUserPreset = true
                        )
                    )
                }
            ) { Text(stringResource(CoreUiR.string.editor_save_preset)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(CoreUiR.string.action_cancel)) }
        }
    )
}

@Composable
private fun RenameImageDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember(currentName) { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(CoreUiR.string.editor_rename_doc)) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it.take(48) },
                singleLine = true,
                label = { Text(stringResource(CoreUiR.string.editor_file_prefix)) }
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(value.trim().ifBlank { currentName }) }) {
                Text(stringResource(CoreUiR.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(CoreUiR.string.action_cancel)) }
        }
    )
}

@Composable
private fun ExportHistoryDialog(
    records: List<com.studenthelper.app.feature.tools.photoeditor.domain.ExportHistoryRecord>,
    onShare: (com.studenthelper.app.feature.tools.photoeditor.domain.ExportHistoryRecord) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(CoreUiR.string.editor_recent_exports, records.size.toString())) },
        text = {
            if (records.isEmpty()) {
                Text(stringResource(CoreUiR.string.editor_no_exports))
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    records.forEach { rec ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rec.fileName, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${rec.widthPx}×${rec.heightPx} px • ${rec.dpi} DPI • ${FileSizeOptimizer.formatSize(rec.sizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                IconButton(onClick = { onShare(rec) }) {
                                    Icon(Icons.Outlined.Share, contentDescription = stringResource(CoreUiR.string.action_share))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(CoreUiR.string.action_close)) }
        }
    )
}
