package com.studenthelper.app.feature.tools.printstudio.presentation

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AlignHorizontalCenter
import androidx.compose.material.icons.outlined.AutoAwesomeMosaic
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PhotoSizeSelectLarge
import androidx.compose.material.icons.outlined.Preview
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SpaceBar
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.feature.tools.labelRes
import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import com.studenthelper.app.feature.tools.photoeditor.dpi.DpiDimensionCalculator
import com.studenthelper.app.feature.tools.photoeditor.export.FileSizeOptimizer
import com.studenthelper.app.feature.tools.printstudio.domain.PaperOrientation
import com.studenthelper.app.feature.tools.printstudio.domain.PaperSizePreset
import com.studenthelper.app.feature.tools.printstudio.domain.PrintColorMode
import com.studenthelper.app.feature.tools.printstudio.domain.PrintExportFormat
import com.studenthelper.app.feature.tools.printstudio.domain.PrintQualityOption
import com.studenthelper.app.feature.tools.printstudio.domain.PrintStudioPresets
import com.studenthelper.app.feature.tools.printstudio.domain.PrintStudioToolTab
import com.studenthelper.app.feature.tools.printstudio.engine.PhotoAlignAction
import com.studenthelper.app.feature.tools.printstudio.engine.PhotoDistributeAction
import com.studenthelper.app.feature.tools.printstudio.engine.PrintResolutionCalculator
import com.studenthelper.app.feature.tools.printstudio.print.AndroidPrintJobManager
import kotlin.math.roundToInt

private val PrintDarkBg = Color(0xFF0B1120)
private val PrintSurface = Color(0xFF151E32)
private val PrintAccent = Color(0xFF38BDF8)
private val PrintText = Color(0xFFF8FAFC)
private val PrintSubtle = Color(0xFF94A3B8)

@Composable
fun PrintStudioRoute(
    onBack: () -> Unit,
    initialImageUri: String? = null,
    initialWidthMm: Double? = null,
    initialHeightMm: Double? = null,
    initialDpi: Int? = null,
    viewModel: PrintStudioViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current

    LaunchedEffect(initialImageUri, initialWidthMm, initialHeightMm, initialDpi) {
        viewModel.initializeFromIncomingUri(
            imageUriString = initialImageUri,
            initialWidthMm = initialWidthMm,
            initialHeightMm = initialHeightMm,
            initialDpi = initialDpi
        )
    }

    // Launch Android Print Framework dialog whenever a print PDF finishes generating
    LaunchedEffect(state.pendingPrintPdfFile) {
        val pdfFile = state.pendingPrintPdfFile ?: return@LaunchedEffect
        val launched = AndroidPrintJobManager.launchSystemPrint(context, state.project, pdfFile)
        if (!launched) {
            Toast.makeText(
                context,
                resources.getString(CoreUiR.string.print_service_unavailable),
                Toast.LENGTH_LONG
            ).show()
        }
        viewModel.consumePendingPrintPdf()
    }

    val multiPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addPhotosFromUris(uris)
        }
    }

    PrintStudioScreen(
        state = state,
        onBack = onBack,
        onPickPhotos = { multiPhotoPicker.launch(arrayOf("image/*")) },
        onShareExport = {
            val file = state.lastExportResult?.outputFile ?: return@PrintStudioScreen
            val mime = state.lastExportResult?.format?.mimeType ?: "application/pdf"
            runCatching {
                val shareUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, shareUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(
                    Intent.createChooser(intent, resources.getString(CoreUiR.string.msg_share_doc_chooser))
                )
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    err.localizedMessage ?: resources.getString(CoreUiR.string.msg_share_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        },
        viewModel = viewModel
    )
}

@Composable
fun PrintStudioScreen(
    state: PrintStudioUiState,
    onBack: () -> Unit,
    onPickPhotos: () -> Unit,
    onShareExport: () -> Unit,
    viewModel: PrintStudioViewModel
) {
    var showRenameDialog by remember { mutableStateOf(false) }
    var showSavedProjectsDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PrintDarkBg)
            .statusBarsPadding()
    ) {
        // 1. TOP TOOLBAR: Back | Project Name | Undo | Redo | Save | Export
        Surface(color = PrintSurface, tonalElevation = 4.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(CoreUiR.string.action_back),
                        tint = PrintText
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { showRenameDialog = true }
                        .padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = stringResource(CoreUiR.string.print_studio_title),
                        style = MaterialTheme.typography.labelSmall,
                        color = PrintAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.project.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = PrintText,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { viewModel.undo() }, enabled = state.canUndo) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Undo,
                        contentDescription = stringResource(CoreUiR.string.action_undo),
                        tint = if (state.canUndo) PrintText else PrintSubtle.copy(alpha = 0.35f)
                    )
                }
                IconButton(onClick = { viewModel.redo() }, enabled = state.canRedo) {
                    Icon(
                        Icons.AutoMirrored.Outlined.Redo,
                        contentDescription = stringResource(CoreUiR.string.action_redo),
                        tint = if (state.canRedo) PrintText else PrintSubtle.copy(alpha = 0.35f)
                    )
                }
                IconButton(onClick = { viewModel.saveCurrentProject() }) {
                    Icon(
                        Icons.Outlined.Save,
                        contentDescription = stringResource(CoreUiR.string.print_cd_save_project),
                        tint = PrintText
                    )
                }
                IconButton(onClick = { showSavedProjectsDialog = true }) {
                    Icon(
                        Icons.Outlined.FolderOpen,
                        contentDescription = stringResource(CoreUiR.string.print_cd_saved_projects),
                        tint = PrintSubtle
                    )
                }
                FilledTonalButton(
                    onClick = { viewModel.selectTab(PrintStudioToolTab.PRINT) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    Text(stringResource(CoreUiR.string.action_export), style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Quick Status & Print Preview Toggle Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF10182B))
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = state.isPrintPreviewMode,
                    onClick = { viewModel.setPrintPreviewMode(!state.isPrintPreviewMode) },
                    label = {
                        Text(
                            stringResource(
                                if (state.isPrintPreviewMode) CoreUiR.string.print_preview_on else CoreUiR.string.print_preview
                            )
                        )
                    },
                    leadingIcon = { Icon(Icons.Outlined.Preview, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    colors = darkChipColors()
                )
                if (!state.isPrintPreviewMode) {
                    FilterChip(
                        selected = state.multiSelectMode,
                        onClick = { viewModel.toggleMultiSelectMode() },
                        label = {
                            Text(
                                if (state.multiSelectMode) {
                                    "${stringResource(CoreUiR.string.print_multi_select)} (${state.selectedPhotoIds.size})"
                                } else {
                                    stringResource(CoreUiR.string.print_multi_select)
                                }
                            )
                        },
                        colors = darkChipColors()
                    )
                }
            }
            Text(
                text = "${state.resolutionReport.sheetWidthPx}×${state.resolutionReport.sheetHeightPx} px",
                style = MaterialTheme.typography.labelSmall,
                color = PrintSubtle
            )
        }

        // Progress / Warning / Status banners
        if (state.isExporting) {
            LinearProgressIndicator(
                progress = { state.exportProgress },
                modifier = Modifier.fillMaxWidth(),
                color = PrintAccent
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PrintSurface)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(state.exportStatusText, style = MaterialTheme.typography.labelSmall, color = PrintText)
                TextButton(onClick = { viewModel.cancelExport() }) {
                    Text(stringResource(CoreUiR.string.action_cancel))
                }
            }
        }

        state.errorMessage?.let { err ->
            BannerStrip(text = err, isError = true, onDismiss = { viewModel.clearMessages() })
        } ?: state.statusMessage?.let { msg ->
            BannerStrip(text = msg, isError = false, onDismiss = { viewModel.clearMessages() })
        }

        if (!state.validationReport.isClean) {
            val issueSummary = buildString {
                if (state.validationReport.overlappingPairs.isNotEmpty()) {
                    append("${state.validationReport.overlappingPairs.size} overlap(s). ")
                }
                if (state.validationReport.outOfPrintableAreaIds.isNotEmpty()) {
                    append("${state.validationReport.outOfPrintableAreaIds.size} photo(s) outside printable margin.")
                }
            }
            Text(
                text = "Layout notice: $issueSummary",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFFBBF24),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF3A2408))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }

        // 2. MAIN PAPER PREVIEW CANVAS
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            PrintStudioCanvas(
                project = state.project,
                thumbnails = state.thumbnails,
                selectedPhotoIds = state.selectedPhotoIds,
                activeSnapGuides = state.activeSnapGuides,
                validationReport = state.validationReport,
                isPrintPreviewMode = state.isPrintPreviewMode,
                onSelectPhoto = { viewModel.selectPhoto(it) },
                onDragPhoto = { id, dx, dy -> viewModel.onPhotoDragged(id, dx, dy) },
                onDragFinished = { viewModel.onPhotoDragFinished() }
            )

            if (state.project.photos.isEmpty()) {
                Surface(
                    color = Color(0xE6151E32),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, tint = PrintAccent, modifier = Modifier.size(36.dp))
                        Text(
                            text = "Add Passport Photos or Signatures",
                            style = MaterialTheme.typography.titleSmall,
                            color = PrintText,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Select one or more photos to auto-arrange on ${state.project.paper.preset.label}, or arrange them manually at exact physical dimensions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = PrintSubtle
                        )
                        Button(onClick = onPickPhotos) {
                            Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(CoreUiR.string.print_select_photos))
                        }
                    }
                }
            }
        }

        // 3. CONTEXTUAL TOOL PANEL (or Print Preview summary sheet)
        Surface(
            color = PrintSurface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 270.dp)
        ) {
            if (state.isPrintPreviewMode) {
                PrintPreviewSummaryPanel(
                    state = state,
                    onPrintNow = { viewModel.preparePdfForSystemPrint() },
                    onExportPdf = { viewModel.exportSheet(PrintExportFormat.PDF) },
                    onExitPreview = { viewModel.setPrintPreviewMode(false) }
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (state.activeTab) {
                        PrintStudioToolTab.ADD_PHOTO -> AddAndClipboardPanel(state, onPickPhotos, viewModel)
                        PrintStudioToolTab.DUPLICATE -> DuplicateClipboardPanel(state, viewModel)
                        PrintStudioToolTab.DELETE -> DeleteLockPanel(state, viewModel)
                        PrintStudioToolTab.RESIZE -> ResizeAndPresetsPanel(state, viewModel)
                        PrintStudioToolTab.ROTATE -> RotatePanel(state, viewModel)
                        PrintStudioToolTab.ALIGN -> AlignAndSnapPanel(state, viewModel)
                        PrintStudioToolTab.DISTRIBUTE -> DistributePanel(state, viewModel)
                        PrintStudioToolTab.AUTO_ARRANGE -> AutoArrangePanel(state, onPickPhotos, viewModel)
                        PrintStudioToolTab.SPACING -> SpacingPanel(state, viewModel)
                        PrintStudioToolTab.CUTTING_GUIDES -> CuttingGuidesPanel(state, viewModel)
                        PrintStudioToolTab.PAPER_SETTINGS -> PaperAndDpiPanel(state, viewModel)
                        PrintStudioToolTab.PRINT -> PrintAndExportPanel(state, onShareExport, viewModel)
                    }
                }
            }
        }

        HorizontalDivider(color = Color(0xFF243049))

        // 4. BOTTOM TOOLBAR (all 12 required items)
        Surface(color = PrintDarkBg) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PrintStudioToolTab.entries.forEach { tab ->
                    val isSelected = !state.isPrintPreviewMode && state.activeTab == tab
                    PrintToolButton(
                        label = stringResource(tab.labelRes()),
                        icon = iconForPrintTab(tab),
                        selected = isSelected,
                        onClick = {
                            if (state.isPrintPreviewMode) viewModel.setPrintPreviewMode(false)
                            when (tab) {
                                PrintStudioToolTab.ADD_PHOTO -> {
                                    viewModel.selectTab(tab)
                                    onPickPhotos()
                                }
                                PrintStudioToolTab.DUPLICATE -> {
                                    viewModel.selectTab(tab)
                                    viewModel.duplicateSelected()
                                }
                                PrintStudioToolTab.DELETE -> {
                                    viewModel.selectTab(tab)
                                    viewModel.deleteSelected()
                                }
                                else -> viewModel.selectTab(tab)
                            }
                        }
                    )
                }
            }
        }
    }

    if (showRenameDialog) {
        var nameDraft by remember(state.project.name) { mutableStateOf(state.project.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text(stringResource(CoreUiR.string.print_rename_project)) },
            text = {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text(stringResource(CoreUiR.string.print_project_name)) },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.renameProject(nameDraft)
                    showRenameDialog = false
                }) { Text(stringResource(CoreUiR.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text(stringResource(CoreUiR.string.action_cancel)) }
            }
        )
    }

    if (showSavedProjectsDialog) {
        AlertDialog(
            onDismissRequest = { showSavedProjectsDialog = false },
            title = { Text(stringResource(CoreUiR.string.print_saved_projects)) },
            text = {
                if (state.savedProjects.isEmpty()) {
                    Text(stringResource(CoreUiR.string.print_no_saved_projects))
                } else {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.savedProjects.forEach { item ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.reopenSavedProject(item.projectId)
                                        showSavedProjectsDialog = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.name, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${item.paperLabel} • ${item.photoCount} • ${item.dpi} DPI",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    IconButton(onClick = { viewModel.deleteSavedProject(item.projectId) }) {
                                        Icon(
                                            Icons.Outlined.Delete,
                                            contentDescription = stringResource(CoreUiR.string.print_cd_delete_project)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSavedProjectsDialog = false }) {
                    Text(stringResource(CoreUiR.string.action_close))
                }
            }
        )
    }
}

@Composable
private fun PrintPreviewSummaryPanel(
    state: PrintStudioUiState,
    onPrintNow: () -> Unit,
    onExportPdf: () -> Unit,
    onExitPreview: () -> Unit
) {
    val p = state.project
    val unit = p.paper.unit
    val wText = PrintResolutionCalculator.formatPhysicalDimension(p.paper.effectiveWidthMm, unit)
    val hText = PrintResolutionCalculator.formatPhysicalDimension(p.paper.effectiveHeightMm, unit)
    val printable = p.paper.printableRectMm

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            stringResource(CoreUiR.string.print_preview_banner),
            style = MaterialTheme.typography.titleSmall,
            color = PrintAccent,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "${p.paper.preset.label} (${p.paper.orientation.label}) • $wText × $hText • ${p.dpi} DPI (${state.resolutionReport.sheetWidthPx}×${state.resolutionReport.sheetHeightPx} px)",
            style = MaterialTheme.typography.bodySmall,
            color = PrintText
        )
        Text(
            text = "${p.photos.size} • ${"%.1f".format(printable.widthMm)} × ${"%.1f".format(printable.heightMm)} mm • ${"%.1f".format(p.horizontalSpacingMm)} / ${"%.1f".format(p.verticalSpacingMm)} mm",
            style = MaterialTheme.typography.bodySmall,
            color = PrintSubtle
        )
        Text(
            text = AndroidPrintJobManager.ACTUAL_SIZE_INSTRUCTION,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFFDE68A)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = onPrintNow, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(CoreUiR.string.print_sheet_btn))
            }
            FilledTonalButton(onClick = onExportPdf, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(CoreUiR.string.id_export_pdf))
            }
            OutlinedButton(onClick = onExitPreview) { Text(stringResource(CoreUiR.string.print_edit_btn)) }
        }
    }
}

@Composable
private fun AddAndClipboardPanel(
    state: PrintStudioUiState,
    onPickPhotos: () -> Unit,
    viewModel: PrintStudioViewModel
) {
    Text(
        stringResource(CoreUiR.string.print_photos_mgmt),
        style = MaterialTheme.typography.labelLarge,
        color = PrintText,
        fontWeight = FontWeight.SemiBold
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(onClick = onPickPhotos, modifier = Modifier.weight(1f)) {
            Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(CoreUiR.string.print_add_photos_btn))
        }
        FilledTonalButton(onClick = { viewModel.selectAllPhotos() }) {
            Text(stringResource(CoreUiR.string.print_select_all, state.project.photos.size.toString()))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { viewModel.copySelectedToClipboard() }) {
            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(CoreUiR.string.action_copy))
        }
        OutlinedButton(onClick = { viewModel.pasteFromClipboard() }, enabled = state.clipboard.isNotEmpty()) {
            Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(stringResource(CoreUiR.string.print_paste_n, state.clipboard.size.toString()))
        }
        OutlinedButton(onClick = { viewModel.toggleLockSelected() }, enabled = state.selectedPhotoIds.isNotEmpty()) {
            val isLocked = state.primarySelectedPhoto?.locked == true
            Icon(if (isLocked) Icons.Outlined.LockOpen else Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                stringResource(
                    if (isLocked) CoreUiR.string.print_unlock_pos else CoreUiR.string.print_lock_pos
                )
            )
        }
    }
}

@Composable
private fun DuplicateClipboardPanel(state: PrintStudioUiState, viewModel: PrintStudioViewModel) {
    Text(
        stringResource(CoreUiR.string.print_duplicate_copy_paste),
        style = MaterialTheme.typography.labelLarge,
        color = PrintText,
        fontWeight = FontWeight.SemiBold
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { viewModel.duplicateSelected() }, enabled = state.project.photos.isNotEmpty()) {
            Text(stringResource(CoreUiR.string.print_duplicate_selected))
        }
        OutlinedButton(onClick = { viewModel.copySelectedToClipboard() }) { Text(stringResource(CoreUiR.string.action_copy)) }
        OutlinedButton(onClick = { viewModel.pasteFromClipboard() }, enabled = state.clipboard.isNotEmpty()) {
            Text(stringResource(CoreUiR.string.action_paste))
        }
    }
}

@Composable
private fun DeleteLockPanel(state: PrintStudioUiState, viewModel: PrintStudioViewModel) {
    Text(
        stringResource(CoreUiR.string.print_delete_lock_section),
        style = MaterialTheme.typography.labelLarge,
        color = PrintText,
        fontWeight = FontWeight.SemiBold
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { viewModel.deleteSelected() },
            enabled = state.selectedPhotoIds.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
        ) {
            Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(CoreUiR.string.print_delete_selected, state.selectedPhotoIds.size.toString()))
        }
        OutlinedButton(onClick = { viewModel.toggleLockSelected() }, enabled = state.selectedPhotoIds.isNotEmpty()) {
            Text(
                stringResource(
                    if (state.primarySelectedPhoto?.locked == true) CoreUiR.string.print_unlock_pos else CoreUiR.string.print_lock_pos
                )
            )
        }
    }
}

@Composable
private fun ResizeAndPresetsPanel(state: PrintStudioUiState, viewModel: PrintStudioViewModel) {
    val unit = state.project.photoUnit
    val activeW = state.primarySelectedPhoto?.widthMm ?: state.project.defaultPhotoWidthMm
    val activeH = state.primarySelectedPhoto?.heightMm ?: state.project.defaultPhotoHeightMm
    var widthInput by remember(activeW, unit) {
        mutableStateOf("%.1f".format(DpiDimensionCalculator.convertUnit(activeW, PhysicalUnit.MILLIMETRES, unit)))
    }
    var heightInput by remember(activeH, unit) {
        mutableStateOf("%.1f".format(DpiDimensionCalculator.convertUnit(activeH, PhysicalUnit.MILLIMETRES, unit)))
    }

    Text(
        stringResource(CoreUiR.string.print_example_sizes),
        style = MaterialTheme.typography.labelLarge,
        color = PrintText,
        fontWeight = FontWeight.SemiBold
    )
    Text(stringResource(CoreUiR.string.editor_preset_disclaimer), style = MaterialTheme.typography.labelSmall, color = PrintSubtle)

    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PrintStudioPresets.examplePhotoSizes.forEach { preset ->
            FilterChip(
                selected = kotlin.math.abs(activeW - preset.widthMm) < 0.3 && kotlin.math.abs(activeH - preset.heightMm) < 0.3,
                onClick = { viewModel.applyPhotoSizePreset(preset, applyToSelectedOrAll = true) },
                label = { Text(preset.name) },
                colors = darkChipColors()
            )
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        PhysicalUnit.entries.forEach { u ->
            FilterChip(
                selected = unit == u,
                onClick = { viewModel.setPhotoUnit(u) },
                label = { Text(u.symbol) },
                colors = darkChipColors()
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        IconButton(onClick = { viewModel.toggleSelectedAspectLock() }) {
            val locked = state.primarySelectedPhoto?.aspectRatioLocked ?: true
            Icon(
                if (locked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                contentDescription = stringResource(CoreUiR.string.editor_cd_lock_aspect),
                tint = if (locked) PrintAccent else PrintSubtle
            )
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = widthInput,
            onValueChange = { widthInput = it },
            label = { Text(stringResource(CoreUiR.string.print_width_unit, unit.symbol)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            colors = darkTextFieldColors(),
            modifier = Modifier.weight(1f)
        )
        OutlinedTextField(
            value = heightInput,
            onValueChange = { heightInput = it },
            label = { Text(stringResource(CoreUiR.string.print_height_unit, unit.symbol)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            colors = darkTextFieldColors(),
            modifier = Modifier.weight(1f)
        )
        Button(onClick = {
            viewModel.updateSelectedPhotoDimensions(
                widthValue = widthInput.toDoubleOrNull(),
                heightValue = heightInput.toDoubleOrNull(),
                unit = unit,
                applyToAll = state.selectedPhotoIds.isEmpty()
            )
        }) { Text(stringResource(CoreUiR.string.action_apply)) }
    }
    val wPx = PrintResolutionCalculator.mmToPixels(activeW, state.project.dpi)
    val hPx = PrintResolutionCalculator.mmToPixels(activeH, state.project.dpi)
    Text(
        text = "${state.project.dpi} DPI: ${wPx}×${hPx} px",
        style = MaterialTheme.typography.labelSmall,
        color = PrintAccent
    )
}

@Composable
private fun RotatePanel(state: PrintStudioUiState, viewModel: PrintStudioViewModel) {
    val currentAngle = state.primarySelectedPhoto?.rotationDegrees ?: 0f
    Text(
        stringResource(CoreUiR.string.print_rotate_selected, currentAngle.roundToInt().toString()),
        style = MaterialTheme.typography.labelLarge,
        color = PrintText,
        fontWeight = FontWeight.SemiBold
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = { viewModel.rotateSelected(-90f) }) {
            Icon(Icons.AutoMirrored.Outlined.RotateLeft, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("-90°")
        }
        FilledTonalButton(onClick = { viewModel.rotateSelected(90f) }) {
            Icon(Icons.AutoMirrored.Outlined.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("+90°")
        }
        OutlinedButton(onClick = { viewModel.rotateSelected(180f) }) { Text("180°") }
        OutlinedButton(onClick = { viewModel.setSelectedRotation(0f) }) { Text("0°") }
    }
    Slider(
        value = currentAngle,
        onValueChange = { viewModel.setSelectedRotation(it) },
        valueRange = 0f..359f,
        colors = SliderDefaults.colors(thumbColor = PrintAccent, activeTrackColor = PrintAccent)
    )
}

@Composable
private fun AlignAndSnapPanel(state: PrintStudioUiState, viewModel: PrintStudioViewModel) {
    Text(
        stringResource(CoreUiR.string.print_align_snap),
        style = MaterialTheme.typography.labelLarge,
        color = PrintText,
        fontWeight = FontWeight.SemiBold
    )
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PhotoAlignAction.entries.forEach { action ->
            FilledTonalButton(onClick = { viewModel.alignSelected(action) }) {
                Text(action.label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        ToggleRowCompact(
            label = stringResource(CoreUiR.string.print_snap_grid, "%.0f".format(state.project.snapSettings.gridStepMm)),
            checked = state.project.snapSettings.snapToGrid,
            onCheckedChange = { viewModel.updateSnapSettings(snapToGrid = it) }
        )
        ToggleRowCompact(
            label = stringResource(CoreUiR.string.print_snap_guides),
            checked = state.project.snapSettings.snapToGuides,
            onCheckedChange = { viewModel.updateSnapSettings(snapToGuides = it) }
        )
    }
}

@Composable
private fun DistributePanel(state: PrintStudioUiState, viewModel: PrintStudioViewModel) {
    Text(
        stringResource(CoreUiR.string.print_distribute_title),
        style = MaterialTheme.typography.labelLarge,
        color = PrintText,
        fontWeight = FontWeight.SemiBold
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { viewModel.distributeSelected(PhotoDistributeAction.HORIZONTAL) }) {
            Text(stringResource(CoreUiR.string.print_distribute_h))
        }
        Button(onClick = { viewModel.distributeSelected(PhotoDistributeAction.VERTICAL) }) {
            Text(stringResource(CoreUiR.string.print_distribute_v))
        }
    }
}

@Composable
private fun AutoArrangePanel(
    state: PrintStudioUiState,
    onPickPhotos: () -> Unit,
    viewModel: PrintStudioViewModel
) {
    val cap = state.autoArrangeCapacity
    var countText by remember(cap.maxCount) { mutableStateOf(cap.maxCount.coerceAtLeast(1).toString()) }
    var allowRotate by remember { mutableStateOf(true) }

    Text(
        text = "${stringResource(CoreUiR.string.print_tab_auto)} • ${cap.maxCount} (${cap.columns}×${cap.rows})",
        style = MaterialTheme.typography.labelLarge,
        color = PrintAccent,
        fontWeight = FontWeight.SemiBold
    )
    Text(
        text = "${state.project.paper.preset.label} (${state.project.paper.orientation.label}) • ${"%.1f".format(state.project.defaultPhotoWidthMm)}×${"%.1f".format(state.project.defaultPhotoHeightMm)} mm",
        style = MaterialTheme.typography.bodySmall,
        color = PrintSubtle
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = countText,
            onValueChange = { countText = it.filter(Char::isDigit) },
            label = { Text(stringResource(CoreUiR.string.print_copies_label)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            colors = darkTextFieldColors(),
            modifier = Modifier.width(92.dp)
        )
        Button(
            onClick = {
                if (state.project.photos.isEmpty()) {
                    onPickPhotos()
                } else {
                    viewModel.runAutoArrangeCopies(countText.toIntOrNull(), allowRotateForBestFit = allowRotate)
                }
            },
            modifier = Modifier.weight(1f)
        ) {
            Text(
                stringResource(
                    if (state.project.photos.isEmpty()) CoreUiR.string.print_add_photo else CoreUiR.string.print_arrange_copies
                )
            )
        }
        FilledTonalButton(
            onClick = { viewModel.runAutoArrangeCopies(null, allowRotateForBestFit = allowRotate) },
            enabled = state.project.photos.isNotEmpty()
        ) {
            Text(stringResource(CoreUiR.string.print_fill_max, cap.maxCount.toString()))
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        ToggleRowCompact(
            label = stringResource(CoreUiR.string.print_auto_rotate_fit),
            checked = allowRotate,
            onCheckedChange = { allowRotate = it }
        )
        OutlinedButton(
            onClick = { viewModel.autoArrangeExistingCollection() },
            enabled = state.project.photos.size > 1
        ) {
            Text(stringResource(CoreUiR.string.print_tidy_mixed))
        }
    }
}

@Composable
private fun SpacingPanel(state: PrintStudioUiState, viewModel: PrintStudioViewModel) {
    Text(
        stringResource(CoreUiR.string.print_spacing_margin_section),
        style = MaterialTheme.typography.labelLarge,
        color = PrintText,
        fontWeight = FontWeight.SemiBold
    )
    LabeledMmSlider(
        label = stringResource(CoreUiR.string.print_h_gap),
        valueMm = state.project.horizontalSpacingMm,
        range = 0f..20f,
        onChange = { viewModel.updateSpacing(horizontalMm = it.toDouble()) }
    )
    LabeledMmSlider(
        label = stringResource(CoreUiR.string.print_v_gap),
        valueMm = state.project.verticalSpacingMm,
        range = 0f..20f,
        onChange = { viewModel.updateSpacing(verticalMm = it.toDouble()) }
    )
    LabeledMmSlider(
        label = stringResource(CoreUiR.string.print_extra_cut_margin),
        valueMm = state.project.cuttingGuides.cuttingMarginMm,
        range = 0f..10f,
        onChange = { mm -> viewModel.updateCuttingGuides { it.copy(cuttingMarginMm = mm.toDouble()) } }
    )
}

@Composable
private fun CuttingGuidesPanel(state: PrintStudioUiState, viewModel: PrintStudioViewModel) {
    val g = state.project.cuttingGuides
    Text(
        stringResource(CoreUiR.string.print_cutting_guides),
        style = MaterialTheme.typography.labelLarge,
        color = PrintText,
        fontWeight = FontWeight.SemiBold
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        FilterChip(
            selected = g.enabled,
            onClick = { viewModel.updateCuttingGuides { it.copy(enabled = !it.enabled) } },
            label = {
                Text(stringResource(if (g.enabled) CoreUiR.string.print_guides_on else CoreUiR.string.print_guides_hidden))
            },
            colors = darkChipColors()
        )
        FilterChip(
            selected = g.showCropMarks,
            onClick = { viewModel.updateCuttingGuides { it.copy(showCropMarks = !it.showCropMarks) } },
            label = { Text(stringResource(CoreUiR.string.print_crop_marks)) },
            colors = darkChipColors()
        )
        FilterChip(
            selected = g.showThinBorder,
            onClick = { viewModel.updateCuttingGuides { it.copy(showThinBorder = !it.showThinBorder) } },
            label = { Text(stringResource(CoreUiR.string.print_thin_border)) },
            colors = darkChipColors()
        )
        FilterChip(
            selected = g.showDashedCuttingLines,
            onClick = { viewModel.updateCuttingGuides { it.copy(showDashedCuttingLines = !it.showDashedCuttingLines) } },
            label = { Text(stringResource(CoreUiR.string.print_dashed_cut)) },
            colors = darkChipColors()
        )
        FilterChip(
            selected = g.showCenterAlignmentGuides,
            onClick = { viewModel.updateCuttingGuides { it.copy(showCenterAlignmentGuides = !it.showCenterAlignmentGuides) } },
            label = { Text(stringResource(CoreUiR.string.print_center_guides)) },
            colors = darkChipColors()
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        ToggleRowCompact(
            label = stringResource(CoreUiR.string.print_borderless_layout),
            checked = g.borderlessPhotoLayout,
            onCheckedChange = { checked -> viewModel.updateCuttingGuides { it.copy(borderlessPhotoLayout = checked) } }
        )
        ToggleRowCompact(
            label = stringResource(CoreUiR.string.print_preview_only),
            checked = g.showOnlyInPrintPreview,
            onCheckedChange = { checked -> viewModel.updateCuttingGuides { it.copy(showOnlyInPrintPreview = checked) } }
        )
    }
}

@Composable
private fun PaperAndDpiPanel(state: PrintStudioUiState, viewModel: PrintStudioViewModel) {
    val paper = state.project.paper
    var customW by remember(paper.widthMm, paper.unit) {
        mutableStateOf("%.1f".format(DpiDimensionCalculator.convertUnit(paper.widthMm, PhysicalUnit.MILLIMETRES, paper.unit)))
    }
    var customH by remember(paper.heightMm, paper.unit) {
        mutableStateOf("%.1f".format(DpiDimensionCalculator.convertUnit(paper.heightMm, PhysicalUnit.MILLIMETRES, paper.unit)))
    }
    var customDpiText by remember(state.project.dpi) { mutableStateOf(state.project.dpi.toString()) }

    Text(
        stringResource(CoreUiR.string.print_paper_section),
        style = MaterialTheme.typography.labelLarge,
        color = PrintText,
        fontWeight = FontWeight.SemiBold
    )
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PaperSizePreset.entries.forEach { preset ->
            FilterChip(
                selected = paper.preset == preset,
                onClick = { viewModel.selectPaperPreset(preset) },
                label = { Text(preset.label) },
                colors = darkChipColors()
            )
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        PaperOrientation.entries.forEach { orient ->
            FilterChip(
                selected = paper.orientation == orient,
                onClick = { viewModel.setPaperOrientation(orient) },
                label = { Text(orient.label) },
                colors = darkChipColors()
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        PhysicalUnit.entries.forEach { unit ->
            FilterChip(
                selected = paper.unit == unit,
                onClick = { viewModel.setPaperUnit(unit) },
                label = { Text(unit.symbol) },
                colors = darkChipColors()
            )
        }
    }

    if (paper.preset == PaperSizePreset.CUSTOM) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = customW,
                onValueChange = { customW = it },
                label = { Text(stringResource(CoreUiR.string.print_paper_w, paper.unit.symbol)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                colors = darkTextFieldColors(),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = customH,
                onValueChange = { customH = it },
                label = { Text(stringResource(CoreUiR.string.print_paper_h, paper.unit.symbol)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                colors = darkTextFieldColors(),
                modifier = Modifier.weight(1f)
            )
            Button(onClick = {
                val w = customW.toDoubleOrNull() ?: return@Button
                val h = customH.toDoubleOrNull() ?: return@Button
                viewModel.updateCustomPaperSize(w, h, paper.unit)
            }) { Text(stringResource(CoreUiR.string.action_set)) }
        }
    }

    // Margins & Borderless option
    ToggleRowCompact(
        label = stringResource(CoreUiR.string.print_borderless_printing),
        checked = paper.borderlessEnabled,
        onCheckedChange = { viewModel.setBorderlessPrinting(it) }
    )
    LabeledMmSlider(
        label = stringResource(CoreUiR.string.print_tb_margin),
        valueMm = paper.margins.topMm,
        range = 0f..30f,
        onChange = { mm -> viewModel.updateMargins { it.copy(topMm = mm.toDouble(), bottomMm = mm.toDouble()) } }
    )
    LabeledMmSlider(
        label = stringResource(CoreUiR.string.print_lr_margin),
        valueMm = paper.margins.leftMm,
        range = 0f..30f,
        onChange = { mm -> viewModel.updateMargins { it.copy(leftMm = mm.toDouble(), rightMm = mm.toDouble()) } }
    )

    // Sheet background swatches
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(CoreUiR.string.print_sheet_bg), style = MaterialTheme.typography.labelSmall, color = PrintSubtle)
        listOf(0xFFFFFFFFL, 0xFFF8FAACL, 0xFFE3F2FDL, 0xFFF1F5F9L).forEach { colorHex ->
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(colorHex.toInt()))
                    .border(
                        width = if (paper.backgroundArgb == colorHex) 2.dp else 1.dp,
                        color = if (paper.backgroundArgb == colorHex) PrintAccent else PrintSubtle,
                        shape = CircleShape
                    )
                    .clickable { viewModel.setSheetBackground(colorHex) }
            )
        }
    }

    // DPI & Resolution section
    Text(
        stringResource(CoreUiR.string.print_dpi_section),
        style = MaterialTheme.typography.labelLarge,
        color = PrintText,
        fontWeight = FontWeight.SemiBold
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        PrintStudioPresets.dpiPresets.forEach { presetDpi ->
            FilterChip(
                selected = state.project.dpi == presetDpi,
                onClick = { viewModel.setDpi(presetDpi) },
                label = { Text("$presetDpi") },
                colors = darkChipColors()
            )
        }
        OutlinedTextField(
            value = customDpiText,
            onValueChange = {
                customDpiText = it.filter(Char::isDigit)
                customDpiText.toIntOrNull()?.takeIf { d -> d in 72..1200 }?.let(viewModel::setDpi)
            },
            label = { Text(stringResource(CoreUiR.string.editor_dpi_label)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            colors = darkTextFieldColors(),
            modifier = Modifier.width(80.dp)
        )
    }

    val report = state.resolutionReport
    Text(
        text = "${report.sheetWidthPx}×${report.sheetHeightPx} px @ ${report.targetDpi} DPI",
        style = MaterialTheme.typography.labelSmall,
        color = PrintAccent
    )
    report.warnings.forEach { warn ->
        Text(
            text = "⚠ $warn",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFFBBF24)
        )
    }
}

@Composable
private fun PrintAndExportPanel(
    state: PrintStudioUiState,
    onShareExport: () -> Unit,
    viewModel: PrintStudioViewModel
) {
    val cfg = state.project.exportConfig
    Text(
        stringResource(CoreUiR.string.print_export_section),
        style = MaterialTheme.typography.labelLarge,
        color = PrintText,
        fontWeight = FontWeight.SemiBold
    )
    Text(
        text = AndroidPrintJobManager.ACTUAL_SIZE_INSTRUCTION,
        style = MaterialTheme.typography.labelSmall,
        color = Color(0xFFFDE68A)
    )

    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PrintExportFormat.entries.forEach { fmt ->
            FilterChip(
                selected = cfg.format == fmt,
                onClick = { viewModel.setExportFormat(fmt) },
                label = { Text(fmt.label) },
                colors = darkChipColors()
            )
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        PrintColorMode.entries.forEach { mode ->
            FilterChip(
                selected = cfg.colorMode == mode,
                onClick = { viewModel.setColorMode(mode) },
                label = { Text(mode.label) },
                colors = darkChipColors()
            )
        }
        PrintQualityOption.entries.forEach { q ->
            FilterChip(
                selected = cfg.printQuality == q,
                onClick = { viewModel.setPrintQuality(q) },
                label = { Text(q.label) },
                colors = darkChipColors()
            )
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = { viewModel.preparePdfForSystemPrint() },
            enabled = !state.isExporting && state.project.photos.isNotEmpty(),
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(CoreUiR.string.print_now))
        }
        FilledTonalButton(
            onClick = { viewModel.exportSheet() },
            enabled = !state.isExporting && state.project.photos.isNotEmpty(),
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(CoreUiR.string.print_export_fmt_btn, cfg.format.extension.uppercase()))
        }
    }

    state.lastExportResult?.let { last ->
        Surface(
            color = Color(0xFF0F2942),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "${last.outputFile.name} (${FileSizeOptimizer.formatSize(last.sizeBytes)})",
                    style = MaterialTheme.typography.labelMedium,
                    color = PrintText,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${"%.1f".format(last.widthMm)}×${"%.1f".format(last.heightMm)} mm • ${last.pixelWidth}×${last.pixelHeight} px @ ${last.dpi} DPI",
                    style = MaterialTheme.typography.labelSmall,
                    color = PrintAccent
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { viewModel.saveLastExportToDevice() }) {
                        Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(CoreUiR.string.action_save_to_device))
                    }
                    OutlinedButton(onClick = onShareExport) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(CoreUiR.string.action_share))
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledMmSlider(
    label: String,
    valueMm: Double,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "$label: ${"%.1f".format(valueMm)} mm",
            style = MaterialTheme.typography.labelSmall,
            color = PrintText,
            modifier = Modifier.width(136.dp)
        )
        Slider(
            value = valueMm.toFloat().coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = PrintAccent, activeTrackColor = PrintAccent),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ToggleRowCompact(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Switch(checked = checked, onCheckedChange = onCheckedChange)
        Text(label, style = MaterialTheme.typography.labelSmall, color = PrintText)
    }
}

@Composable
private fun BannerStrip(text: String, isError: Boolean, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isError) Color(0xFF450A0A) else Color(0xFF0C2D48))
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (isError) Color(0xFFFCA5A5) else Color(0xFFBAE6FD),
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onDismiss) { Text(stringResource(CoreUiR.string.action_ok)) }
    }
}

@Composable
private fun PrintToolButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) Color(0xFF1E3A5F) else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) PrintAccent else PrintSubtle,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) PrintAccent else PrintSubtle,
                maxLines = 1
            )
        }
    }
}

private fun iconForPrintTab(tab: PrintStudioToolTab): ImageVector = when (tab) {
    PrintStudioToolTab.ADD_PHOTO -> Icons.Outlined.AddPhotoAlternate
    PrintStudioToolTab.DUPLICATE -> Icons.Outlined.ContentCopy
    PrintStudioToolTab.DELETE -> Icons.Outlined.Delete
    PrintStudioToolTab.RESIZE -> Icons.Outlined.PhotoSizeSelectLarge
    PrintStudioToolTab.ROTATE -> Icons.AutoMirrored.Outlined.RotateRight
    PrintStudioToolTab.ALIGN -> Icons.Outlined.AlignHorizontalCenter
    PrintStudioToolTab.DISTRIBUTE -> Icons.Outlined.ViewColumn
    PrintStudioToolTab.AUTO_ARRANGE -> Icons.Outlined.AutoAwesomeMosaic
    PrintStudioToolTab.SPACING -> Icons.Outlined.SpaceBar
    PrintStudioToolTab.CUTTING_GUIDES -> Icons.Outlined.ContentCut
    PrintStudioToolTab.PAPER_SETTINGS -> Icons.Outlined.Description
    PrintStudioToolTab.PRINT -> Icons.Outlined.Print
}

@Composable
private fun darkChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = Color(0xFF1E293B),
    labelColor = PrintText,
    selectedContainerColor = Color(0xFF0369A1),
    selectedLabelColor = Color.White,
    iconColor = PrintSubtle,
    selectedLeadingIconColor = Color.White
)

@Composable
private fun darkTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = PrintText,
    unfocusedTextColor = PrintText,
    focusedBorderColor = PrintAccent,
    unfocusedBorderColor = Color(0xFF334155),
    focusedLabelColor = PrintAccent,
    unfocusedLabelColor = PrintSubtle
)
