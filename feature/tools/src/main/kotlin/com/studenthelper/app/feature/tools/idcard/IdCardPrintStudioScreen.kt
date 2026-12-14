package com.studenthelper.app.feature.tools.idcard

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.feature.tools.ToolsStrings
import com.studenthelper.app.feature.tools.photoeditor.domain.PhysicalUnit
import com.studenthelper.app.feature.tools.photoeditor.export.FileSizeOptimizer
import com.studenthelper.app.feature.tools.photoeditor.presentation.OpenImageDocumentContract
import com.studenthelper.app.feature.tools.printstudio.domain.CuttingGuideSettings
import com.studenthelper.app.feature.tools.printstudio.domain.PageMarginsMm
import com.studenthelper.app.feature.tools.printstudio.domain.PaperConfig
import com.studenthelper.app.feature.tools.printstudio.domain.PaperOrientation
import com.studenthelper.app.feature.tools.printstudio.domain.PaperSizePreset
import com.studenthelper.app.feature.tools.printstudio.domain.PrintExportConfig
import com.studenthelper.app.feature.tools.printstudio.domain.PrintExportFormat
import com.studenthelper.app.feature.tools.printstudio.domain.PrintPhotoObject
import com.studenthelper.app.feature.tools.printstudio.domain.PrintProject
import com.studenthelper.app.feature.tools.printstudio.engine.LayoutValidationReport
import com.studenthelper.app.feature.tools.printstudio.engine.PrintLayoutEngine
import com.studenthelper.app.feature.tools.printstudio.export.PrintExportResult
import com.studenthelper.app.feature.tools.printstudio.export.PrintSheetExporter
import com.studenthelper.app.feature.tools.printstudio.presentation.PrintStudioCanvas
import com.studenthelper.app.feature.tools.printstudio.print.AndroidPrintJobManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import kotlin.math.max

enum class IdCardType(
    val label: String,
    val widthMm: Double,
    val heightMm: Double
) {
    AADHAAR("Aadhaar Card (85.6×54 mm)", 85.6, 54.0),
    PAN("PAN Card (85.6×54 mm)", 85.6, 54.0),
    VOTER_DL("Voter ID / Driving Licence", 85.6, 54.0)
}

enum class IdCardArrangement(val label: String) {
    SIDE_BY_SIDE("Front & Back Side-by-Side"),
    STACKED_VERTICAL("Front Above Back")
}

data class IdCardPrintUiState(
    val cardType: IdCardType = IdCardType.AADHAAR,
    val arrangement: IdCardArrangement = IdCardArrangement.SIDE_BY_SIDE,
    val frontUri: String? = null,
    val backUri: String? = null,
    val frontSizePx: Pair<Int, Int> = 0 to 0,
    val backSizePx: Pair<Int, Int> = 0 to 0,
    val paperPreset: PaperSizePreset = PaperSizePreset.A4,
    val orientation: PaperOrientation = PaperOrientation.PORTRAIT,
    val dpi: Int = 300,
    val gapMm: Double = 6.0,
    val showCuttingGuides: Boolean = true,
    val project: PrintProject = buildIdCardProject(
        cardType = IdCardType.AADHAAR,
        arrangement = IdCardArrangement.SIDE_BY_SIDE,
        frontUri = null,
        backUri = null,
        frontSizePx = 0 to 0,
        backSizePx = 0 to 0,
        paperPreset = PaperSizePreset.A4,
        orientation = PaperOrientation.PORTRAIT,
        dpi = 300,
        gapMm = 6.0,
        showGuides = true
    ),
    val validationReport: LayoutValidationReport = LayoutValidationReport(emptyList(), emptyList()),
    val thumbnails: Map<String, Bitmap> = emptyMap(),
    val isExporting: Boolean = false,
    val lastExport: PrintExportResult? = null,
    val pendingPrintPdf: File? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

internal fun buildIdCardProject(
    cardType: IdCardType,
    arrangement: IdCardArrangement,
    frontUri: String?,
    backUri: String?,
    frontSizePx: Pair<Int, Int>,
    backSizePx: Pair<Int, Int>,
    paperPreset: PaperSizePreset,
    orientation: PaperOrientation,
    dpi: Int,
    gapMm: Double,
    showGuides: Boolean
): PrintProject {
    val paper = PaperConfig(
        preset = paperPreset,
        widthMm = paperPreset.baseWidthMm,
        heightMm = paperPreset.baseHeightMm,
        unit = PhysicalUnit.MILLIMETRES,
        orientation = orientation,
        margins = PageMarginsMm(topMm = 8.0, bottomMm = 8.0, leftMm = 8.0, rightMm = 8.0)
    )
    val printable = paper.printableRectMm
    val cardW = cardType.widthMm
    val cardH = cardType.heightMm
    val photos = mutableListOf<PrintPhotoObject>()

    when (arrangement) {
        IdCardArrangement.SIDE_BY_SIDE -> {
            val count = listOfNotNull(frontUri, backUri).size.coerceAtLeast(1)
            val totalW = if (frontUri != null && backUri != null) cardW * 2 + gapMm else cardW
            val startX = printable.leftMm + max(0.0, (printable.widthMm - totalW) / 2.0)
            val topY = printable.topMm + max(0.0, (printable.heightMm - cardH) / 4.0)

            frontUri?.let { uri ->
                photos.add(
                    PrintPhotoObject(
                        id = "id_front",
                        sourceUriString = uri,
                        label = "${cardType.name} Front",
                        sourceWidthPx = frontSizePx.first,
                        sourceHeightPx = frontSizePx.second,
                        xMm = startX,
                        yMm = topY,
                        widthMm = cardW,
                        heightMm = cardH,
                        zIndex = 0
                    )
                )
            }
            backUri?.let { uri ->
                val xPos = if (frontUri != null) startX + cardW + gapMm else startX
                photos.add(
                    PrintPhotoObject(
                        id = "id_back",
                        sourceUriString = uri,
                        label = "${cardType.name} Back",
                        sourceWidthPx = backSizePx.first,
                        sourceHeightPx = backSizePx.second,
                        xMm = xPos,
                        yMm = topY,
                        widthMm = cardW,
                        heightMm = cardH,
                        zIndex = count
                    )
                )
            }
        }

        IdCardArrangement.STACKED_VERTICAL -> {
            val totalH = if (frontUri != null && backUri != null) cardH * 2 + gapMm else cardH
            val startX = printable.leftMm + max(0.0, (printable.widthMm - cardW) / 2.0)
            val startY = printable.topMm + max(0.0, (printable.heightMm - totalH) / 2.0)

            frontUri?.let { uri ->
                photos.add(
                    PrintPhotoObject(
                        id = "id_front",
                        sourceUriString = uri,
                        label = "${cardType.name} Front",
                        sourceWidthPx = frontSizePx.first,
                        sourceHeightPx = frontSizePx.second,
                        xMm = startX,
                        yMm = startY,
                        widthMm = cardW,
                        heightMm = cardH,
                        zIndex = 0
                    )
                )
            }
            backUri?.let { uri ->
                val yPos = if (frontUri != null) startY + cardH + gapMm else startY
                photos.add(
                    PrintPhotoObject(
                        id = "id_back",
                        sourceUriString = uri,
                        label = "${cardType.name} Back",
                        sourceWidthPx = backSizePx.first,
                        sourceHeightPx = backSizePx.second,
                        xMm = startX,
                        yMm = yPos,
                        widthMm = cardW,
                        heightMm = cardH,
                        zIndex = 1
                    )
                )
            }
        }
    }

    return PrintProject(
        name = "${cardType.name}_Front_Back",
        paper = paper,
        dpi = dpi,
        horizontalSpacingMm = gapMm,
        verticalSpacingMm = gapMm,
        defaultPhotoWidthMm = cardW,
        defaultPhotoHeightMm = cardH,
        photos = photos,
        cuttingGuides = CuttingGuideSettings(
            enabled = showGuides,
            showCropMarks = showGuides,
            showThinBorder = showGuides
        ),
        exportConfig = PrintExportConfig(format = PrintExportFormat.PDF)
    )
}

@HiltViewModel
class IdCardPrintStudioViewModel @Inject constructor(
    private val exporter: PrintSheetExporter,
    private val strings: ToolsStrings
) : ViewModel() {

    private val _uiState = MutableStateFlow(IdCardPrintUiState())
    val uiState: StateFlow<IdCardPrintUiState> = _uiState.asStateFlow()

    fun setInitialFrontUri(uriString: String?) {
        if (uriString.isNullOrBlank() || _uiState.value.frontUri != null) return
        onPickSide(isFront = true, uri = Uri.parse(uriString))
    }

    fun onPickSide(isFront: Boolean, uri: Uri) {
        viewModelScope.launch {
            runCatching {
                exporter.importSafePhoto(uri)
            }.onSuccess { imported ->
                val internalStr = imported.internalUri.toString()
                val thumbs = exporter.loadThumbnailsForUris(listOf(internalStr), maxEdgePx = 640)
                _uiState.update { state ->
                    val nextFront = if (isFront) internalStr else state.frontUri
                    val nextBack = if (!isFront) internalStr else state.backUri
                    val nextFrontPx = if (isFront) imported.widthPx to imported.heightPx else state.frontSizePx
                    val nextBackPx = if (!isFront) imported.widthPx to imported.heightPx else state.backSizePx
                    val nextProject = buildIdCardProject(
                        cardType = state.cardType,
                        arrangement = state.arrangement,
                        frontUri = nextFront,
                        backUri = nextBack,
                        frontSizePx = nextFrontPx,
                        backSizePx = nextBackPx,
                        paperPreset = state.paperPreset,
                        orientation = state.orientation,
                        dpi = state.dpi,
                        gapMm = state.gapMm,
                        showGuides = state.showCuttingGuides
                    )
                    state.copy(
                        frontUri = nextFront,
                        backUri = nextBack,
                        frontSizePx = nextFrontPx,
                        backSizePx = nextBackPx,
                        project = nextProject,
                        validationReport = PrintLayoutEngine.validateLayout(nextProject),
                        thumbnails = state.thumbnails + thumbs,
                        errorMessage = null,
                        statusMessage = strings.get(
                            if (isFront) CoreUiR.string.status_loaded_card_front else CoreUiR.string.status_loaded_card_back
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.localizedMessage ?: strings.get(CoreUiR.string.error_cannot_access_image))
                }
            }
        }
    }

    fun selectCardType(type: IdCardType) = rebuild { it.copy(cardType = type) }
    fun selectArrangement(arrangement: IdCardArrangement) = rebuild { it.copy(arrangement = arrangement) }
    fun selectPaper(preset: PaperSizePreset) = rebuild {
        // On 4x6 paper, vertical stacking fits both 85.6x54 mm cards cleanly in portrait orientation
        val autoArrangement = if (preset == PaperSizePreset.PHOTO_4X6) {
            IdCardArrangement.STACKED_VERTICAL
        } else {
            it.arrangement
        }
        val autoOrientation = if (preset == PaperSizePreset.PHOTO_4X6) {
            PaperOrientation.PORTRAIT
        } else {
            it.orientation
        }
        it.copy(paperPreset = preset, arrangement = autoArrangement, orientation = autoOrientation)
    }
    fun selectDpi(dpi: Int) = rebuild { it.copy(dpi = dpi) }
    fun toggleGuides() = rebuild { it.copy(showCuttingGuides = !it.showCuttingGuides) }

    fun exportPdf() {
        val project = _uiState.value.project
        if (project.photos.isEmpty()) {
            _uiState.update { it.copy(errorMessage = strings.get(CoreUiR.string.error_select_id_first)) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, errorMessage = null) }
            runCatching {
                exporter.exportSheet(project, PrintExportFormat.PDF)
            }.onSuccess { res ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        lastExport = res,
                        statusMessage = strings.get(
                            CoreUiR.string.id_status_exported_pdf,
                            res.pixelWidth.toString(),
                            res.pixelHeight.toString(),
                            res.dpi.toString()
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        errorMessage = err.localizedMessage ?: strings.get(CoreUiR.string.error_cannot_access_image)
                    )
                }
            }
        }
    }

    fun preparePrint() {
        val project = _uiState.value.project
        if (project.photos.isEmpty()) {
            _uiState.update { it.copy(errorMessage = strings.get(CoreUiR.string.error_select_id_before_print)) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, errorMessage = null) }
            runCatching {
                exporter.generatePrintPdfTempFile(project)
            }.onSuccess { pdf ->
                _uiState.update { it.copy(isExporting = false, pendingPrintPdf = pdf) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        errorMessage = err.localizedMessage ?: strings.get(CoreUiR.string.print_service_unavailable)
                    )
                }
            }
        }
    }

    fun saveLastExportToDevice() {
        val last = _uiState.value.lastExport ?: return
        viewModelScope.launch {
            runCatching {
                exporter.saveToDeviceMediaStore(last.outputFile, last.format)
            }.onSuccess {
                _uiState.update {
                    it.copy(statusMessage = strings.get(CoreUiR.string.status_saved_downloads, last.outputFile.name))
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.localizedMessage ?: strings.get(CoreUiR.string.msg_cannot_access_file))
                }
            }
        }
    }

    fun consumePendingPrint() {
        _uiState.update { it.copy(pendingPrintPdf = null) }
    }

    private fun rebuild(transform: (IdCardPrintUiState) -> IdCardPrintUiState) {
        _uiState.update { old ->
            val next = transform(old)
            val proj = buildIdCardProject(
                cardType = next.cardType,
                arrangement = next.arrangement,
                frontUri = next.frontUri,
                backUri = next.backUri,
                frontSizePx = next.frontSizePx,
                backSizePx = next.backSizePx,
                paperPreset = next.paperPreset,
                orientation = next.orientation,
                dpi = next.dpi,
                gapMm = next.gapMm,
                showGuides = next.showCuttingGuides
            )
            next.copy(
                project = proj,
                validationReport = PrintLayoutEngine.validateLayout(proj)
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        _uiState.value.thumbnails.values.forEach { if (!it.isRecycled) it.recycle() }
    }
}

@Composable
fun IdCardPrintStudioRoute(
    onBack: () -> Unit,
    initialImageUri: String? = null,
    viewModel: IdCardPrintStudioViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current

    LaunchedEffect(initialImageUri) {
        viewModel.setInitialFrontUri(initialImageUri)
    }

    LaunchedEffect(state.pendingPrintPdf) {
        val pdf = state.pendingPrintPdf ?: return@LaunchedEffect
        val ok = AndroidPrintJobManager.launchSystemPrint(context, state.project, pdf)
        if (!ok) {
            Toast.makeText(
                context,
                resources.getString(CoreUiR.string.print_service_unavailable),
                Toast.LENGTH_SHORT
            ).show()
        }
        viewModel.consumePendingPrint()
    }

    val pickFrontGallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.onPickSide(isFront = true, uri = uri)
    }
    val pickBackGallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.onPickSide(isFront = false, uri = uri)
    }
    val pickFrontDoc = rememberLauncherForActivityResult(OpenImageDocumentContract()) { result ->
        if (result != null) {
            OpenImageDocumentContract.retainPersistableReadPermissionIfGranted(context, result)
            viewModel.onPickSide(isFront = true, uri = result.uri)
        }
    }
    val pickBackDoc = rememberLauncherForActivityResult(OpenImageDocumentContract()) { result ->
        if (result != null) {
            OpenImageDocumentContract.retainPersistableReadPermissionIfGranted(context, result)
            viewModel.onPickSide(isFront = false, uri = result.uri)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B1120))
            .statusBarsPadding()
    ) {
        Surface(color = Color(0xFF151E32), tonalElevation = 4.dp) {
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
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(CoreUiR.string.id_studio_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(CoreUiR.string.id_studio_subtitle),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF38BDF8)
                    )
                }
            }
        }

        if (state.isExporting) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Color(0xFF38BDF8))
        }

        state.errorMessage?.let { err ->
            Text(
                text = err,
                color = Color(0xFFFCA5A5),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF450A0A))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        } ?: state.statusMessage?.let { msg ->
            Text(
                text = msg,
                color = Color(0xFFBAE6FD),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0C2D48))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            PrintStudioCanvas(
                project = state.project,
                thumbnails = state.thumbnails,
                selectedPhotoIds = emptySet(),
                activeSnapGuides = emptyList(),
                validationReport = state.validationReport,
                isPrintPreviewMode = true,
                onSelectPhoto = {},
                onDragPhoto = { _, _, _ -> },
                onDragFinished = {}
            )
        }

        Surface(
            color = Color(0xFF151E32),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Card Front / Back pickers
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { pickFrontGallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            stringResource(
                                if (state.frontUri == null) CoreUiR.string.id_add_front else CoreUiR.string.id_change_front
                            )
                        )
                    }
                    Button(
                        onClick = { pickBackGallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            stringResource(
                                if (state.backUri == null) CoreUiR.string.id_add_back else CoreUiR.string.id_change_back
                            )
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { pickFrontDoc.launch(OpenImageDocumentContract.SUPPORTED_IMAGE_MIMES) },
                        modifier = Modifier.weight(1f)
                    ) { Text(stringResource(CoreUiR.string.id_front_files), color = Color.White) }
                    OutlinedButton(
                        onClick = { pickBackDoc.launch(OpenImageDocumentContract.SUPPORTED_IMAGE_MIMES) },
                        modifier = Modifier.weight(1f)
                    ) { Text(stringResource(CoreUiR.string.id_back_files), color = Color.White) }
                }

                // Card Type & Layout
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IdCardType.entries.forEach { t ->
                        FilterChip(
                            selected = state.cardType == t,
                            onClick = { viewModel.selectCardType(t) },
                            label = { Text(t.label) },
                            colors = idChipColors()
                        )
                    }
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IdCardArrangement.entries.forEach { arr ->
                        FilterChip(
                            selected = state.arrangement == arr,
                            onClick = { viewModel.selectArrangement(arr) },
                            label = { Text(arr.label) },
                            colors = idChipColors()
                        )
                    }
                }

                // Paper & DPI
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(PaperSizePreset.A4, PaperSizePreset.PHOTO_4X6, PaperSizePreset.PHOTO_5X7, PaperSizePreset.LETTER).forEach { p ->
                        FilterChip(
                            selected = state.paperPreset == p,
                            onClick = { viewModel.selectPaper(p) },
                            label = { Text(p.label) },
                            colors = idChipColors()
                        )
                    }
                    FilterChip(
                        selected = state.showCuttingGuides,
                        onClick = { viewModel.toggleGuides() },
                        label = {
                            Text(
                                stringResource(
                                    if (state.showCuttingGuides) CoreUiR.string.id_cut_guides_on else CoreUiR.string.id_cut_guides_off
                                )
                            )
                        },
                        colors = idChipColors()
                    )
                    listOf(300, 600).forEach { dpi ->
                        FilterChip(
                            selected = state.dpi == dpi,
                            onClick = { viewModel.selectDpi(dpi) },
                            label = { Text(stringResource(CoreUiR.string.editor_dpi_badge, dpi.toString())) },
                            colors = idChipColors()
                        )
                    }
                }

                // Print & Export actions
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { viewModel.preparePrint() },
                        enabled = !state.isExporting && state.project.photos.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(CoreUiR.string.id_print_100))
                    }
                    FilledTonalButton(
                        onClick = { viewModel.exportPdf() },
                        enabled = !state.isExporting && state.project.photos.isNotEmpty(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(CoreUiR.string.id_export_pdf))
                    }
                }

                state.lastExport?.let { res ->
                    Surface(color = Color(0xFF0F2942), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(res.outputFile.name, color = Color.White, style = MaterialTheme.typography.labelMedium)
                                Text(FileSizeOptimizer.formatSize(res.sizeBytes), color = Color(0xFF38BDF8), style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { viewModel.saveLastExportToDevice() }) {
                                Icon(Icons.Outlined.Save, contentDescription = stringResource(CoreUiR.string.action_save), tint = Color.White)
                            }
                            IconButton(onClick = {
                                runCatching {
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", res.outputFile)
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/pdf"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(intent, resources.getString(CoreUiR.string.msg_share_doc_chooser))
                                    )
                                }
                            }) {
                                Icon(Icons.Outlined.Share, contentDescription = stringResource(CoreUiR.string.action_share), tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun idChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = Color(0xFF1E293B),
    labelColor = Color(0xFFF8FAFC),
    selectedContainerColor = Color(0xFF0369A1),
    selectedLabelColor = Color.White
)
