package com.studenthelper.app.feature.tools

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.core.ui.components.CropAspectOption
import com.studenthelper.app.core.ui.components.DetectedImageType
import com.studenthelper.app.core.ui.components.ImageCropDialog
import com.studenthelper.app.core.ui.components.ImageCropUtils
import com.studenthelper.app.core.ui.components.PhotoEnhancePreset
import com.studenthelper.app.core.ui.components.PhotoEnhancer
import com.studenthelper.app.core.ui.components.SmartCameraView
import com.studenthelper.app.core.ui.i18n.labelRes
import com.studenthelper.app.feature.tools.photoeditor.presentation.OpenImageDocumentContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class CapturedQuickImage(
    val uri: Uri,
    val detectedType: DetectedImageType
)

/**
 * Middle bottom-navigation tab: live Smart Camera with real-time lighting & focus assist,
 * instant Document/Person Smart Crop, 1-tap handoff to Photo Studio / Scanner / PDF,
 * plus an always-accessible Offline Tools dock at the bottom.
 */
@Composable
fun ToolsHubScreen(
    onOpenPhotoStudio: (initialImageUri: String?) -> Unit,
    onOpenScanner: (initialImageUri: String?) -> Unit,
    onOpenPdfWorkstation: (initialImageUri: String?) -> Unit,
    modifier: Modifier = Modifier,
    onOpenPhotoEditor: (initialImageUri: String?) -> Unit = {},
    onOpenPrintStudio: (initialImageUri: String?) -> Unit = {},
    onOpenIdCardStudio: (initialImageUri: String?) -> Unit = {}
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var pendingCropUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var capturedResult by remember { mutableStateOf<CapturedQuickImage?>(null) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val folderImagePicker = rememberLauncherForActivityResult(
        contract = OpenImageDocumentContract()
    ) { result ->
        if (result != null) {
            OpenImageDocumentContract.retainPersistableReadPermissionIfGranted(context, result)
            pendingCropUriString = result.uri.toString()
        }
    }

    // Smart Auto-Detect Crop dialog right after capturing or picking an image
    pendingCropUriString?.let(Uri::parse)?.let { cropUri ->
        ImageCropDialog(
            imageUri = cropUri,
            initialAspectOption = CropAspectOption.FREE,
            autoDetectOnOpen = true,
            title = stringResource(CoreUiR.string.crop_smart_title),
            onApplyCrop = { result ->
                pendingCropUriString = null
                scope.launch {
                    runCatching {
                        ImageCropUtils.cropImageUriToFile(
                            context = context,
                            sourceUri = result.sourceUri,
                            cropBounds = result.cropBounds,
                            rotationDegrees = result.rotationDegrees,
                            quad = result.quad,
                            prefix = "camera_tab"
                        )
                    }.onSuccess { croppedFile ->
                        capturedResult = CapturedQuickImage(
                            uri = Uri.fromFile(croppedFile),
                            detectedType = result.detectedType
                        )
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.localizedMessage ?: resources.getString(CoreUiR.string.tools_crop_failed),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onUseOriginal = { originalUri ->
                pendingCropUriString = null
                capturedResult = CapturedQuickImage(
                    uri = originalUri,
                    detectedType = DetectedImageType.GENERAL
                )
            },
            onDismiss = { pendingCropUriString = null }
        )
    }

    // Post-capture handoff dialog: enhance live, then send to any offline tool or share
    capturedResult?.let { ready ->
        CapturedImageHandoffDialog(
            image = ready,
            onOpenPhotoEditor = { finalUri ->
                capturedResult = null
                onOpenPhotoEditor(finalUri.toString())
            },
            onOpenPrintStudio = { finalUri ->
                capturedResult = null
                onOpenPrintStudio(finalUri.toString())
            },
            onOpenIdCardStudio = { finalUri ->
                capturedResult = null
                onOpenIdCardStudio(finalUri.toString())
            },
            onOpenPhotoStudio = { finalUri ->
                capturedResult = null
                onOpenPhotoStudio(finalUri.toString())
            },
            onOpenScanner = { finalUri ->
                capturedResult = null
                onOpenScanner(finalUri.toString())
            },
            onOpenPdfWorkstation = { finalUri ->
                capturedResult = null
                onOpenPdfWorkstation(finalUri.toString())
            },
            onShare = { finalUri ->
                runCatching {
                    val shareUri = if (finalUri.scheme == "file" && finalUri.path != null) {
                        FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            File(finalUri.path!!)
                        )
                    } else {
                        finalUri
                    }
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/jpeg"
                        putExtra(Intent.EXTRA_STREAM, shareUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(
                        Intent.createChooser(intent, resources.getString(CoreUiR.string.tools_share_captured))
                    )
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        err.localizedMessage ?: resources.getString(CoreUiR.string.msg_share_failed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDismiss = { capturedResult = null }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Live Smart Camera fills the middle tab (pauses cleanly when Crop dialog is open)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (hasCameraPermission) {
                if (pendingCropUriString == null) {
                    SmartCameraView(
                        title = stringResource(CoreUiR.string.camera_smart_title),
                        applySystemBarsPadding = false,
                        onDismiss = null,
                        onOpenGallery = { folderImagePicker.launch(OpenImageDocumentContract.SUPPORTED_IMAGE_MIMES) },
                        onPhotoCaptured = { uri ->
                            pendingCropUriString = uri.toString()
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                CameraPermissionPlaceholder(
                    onRequestPermission = {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onPickFromFolder = {
                        folderImagePicker.launch(OpenImageDocumentContract.SUPPORTED_IMAGE_MIMES)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Compact Offline Tools quick-launch dock right below the live camera
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ToolDockButton(
                    label = stringResource(CoreUiR.string.tools_dock_editor),
                    icon = Icons.Outlined.Tune,
                    onClick = { onOpenPhotoEditor(null) },
                    modifier = Modifier.weight(1f)
                )
                ToolDockButton(
                    label = stringResource(CoreUiR.string.tools_dock_print),
                    icon = Icons.Outlined.Print,
                    onClick = { onOpenPrintStudio(null) },
                    modifier = Modifier.weight(1f)
                )
                ToolDockButton(
                    label = stringResource(CoreUiR.string.tools_dock_photo),
                    icon = Icons.Outlined.PhotoCamera,
                    onClick = { onOpenPhotoStudio(null) },
                    modifier = Modifier.weight(1f)
                )
                ToolDockButton(
                    label = stringResource(CoreUiR.string.tools_dock_scan),
                    icon = Icons.Outlined.DocumentScanner,
                    onClick = { onOpenScanner(null) },
                    modifier = Modifier.weight(1f)
                )
                ToolDockButton(
                    label = stringResource(CoreUiR.string.tools_dock_pdf),
                    icon = Icons.Outlined.PictureAsPdf,
                    onClick = { onOpenPdfWorkstation(null) },
                    modifier = Modifier.weight(1f)
                )
                ToolDockButton(
                    label = stringResource(CoreUiR.string.tools_dock_id_card),
                    icon = Icons.Outlined.Badge,
                    onClick = { onOpenIdCardStudio(null) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CameraPermissionPlaceholder(
    onRequestPermission: () -> Unit,
    onPickFromFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surface)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CameraAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = stringResource(CoreUiR.string.camera_permission_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(CoreUiR.string.camera_permission_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(CoreUiR.string.camera_enable_btn))
                }
                OutlinedButton(
                    onClick = onPickFromFolder,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(CoreUiR.string.camera_import_folder_btn))
                }
            }
        }
    }
}

@Composable
private fun ToolDockButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CapturedImageHandoffDialog(
    image: CapturedQuickImage,
    onOpenPhotoEditor: (Uri) -> Unit,
    onOpenPrintStudio: (Uri) -> Unit,
    onOpenIdCardStudio: (Uri) -> Unit,
    onOpenPhotoStudio: (Uri) -> Unit,
    onOpenScanner: (Uri) -> Unit,
    onOpenPdfWorkstation: (Uri) -> Unit,
    onShare: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedEnhance by remember(image.uri) { mutableStateOf(PhotoEnhancePreset.NONE) }
    var isExportingEnhanced by remember { mutableStateOf(false) }

    val previewBitmap by produceState<ImageBitmap?>(initialValue = null, image.uri, selectedEnhance) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val decoded = ImageCropUtils.decodePreviewWithExif(context, image.uri)?.bitmap
                    ?: return@runCatching null
                val finalBmp = if (selectedEnhance != PhotoEnhancePreset.NONE) {
                    PhotoEnhancer.enhanceBitmap(decoded, selectedEnhance, recycleSource = true)
                } else {
                    decoded
                }
                finalBmp.asImageBitmap()
            }.getOrNull()
        }
    }

    fun resolveUriAndRun(action: (Uri) -> Unit) {
        if (selectedEnhance == PhotoEnhancePreset.NONE) {
            action(image.uri)
            return
        }
        isExportingEnhanced = true
        scope.launch {
            runCatching {
                PhotoEnhancer.enhanceUriToFile(
                    context = context,
                    sourceUri = image.uri,
                    preset = selectedEnhance,
                    prefix = "cam_enhanced"
                )
            }.onSuccess { file ->
                isExportingEnhanced = false
                action(Uri.fromFile(file))
            }.onFailure { err ->
                isExportingEnhanced = false
                Toast.makeText(
                    context,
                    err.localizedMessage ?: "Failed to enhance photo",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    CoreUiR.string.camera_handoff_ready,
                    stringResource(image.detectedType.labelRes())
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(175.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = previewBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = stringResource(CoreUiR.string.tools_cd_preview),
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }

                // 1-tap offline Photo Enhance selector
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoFixHigh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(CoreUiR.string.enhance_label),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PhotoEnhancePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = selectedEnhance == preset,
                            onClick = { selectedEnhance = preset },
                            label = { Text(stringResource(preset.labelRes())) }
                        )
                    }
                }

                Button(
                    onClick = { resolveUriAndRun(onOpenPhotoEditor) },
                    enabled = !isExportingEnhanced,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(CoreUiR.string.camera_handoff_pro_editor))
                }
                FilledTonalButton(
                    onClick = { resolveUriAndRun(onOpenPrintStudio) },
                    enabled = !isExportingEnhanced,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(CoreUiR.string.camera_handoff_print_studio))
                }
                FilledTonalButton(
                    onClick = { resolveUriAndRun(onOpenPhotoStudio) },
                    enabled = !isExportingEnhanced,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(CoreUiR.string.camera_handoff_photo_studio))
                }
                FilledTonalButton(
                    onClick = { resolveUriAndRun(onOpenPdfWorkstation) },
                    enabled = !isExportingEnhanced,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(CoreUiR.string.camera_handoff_convert_pdf))
                }
                FilledTonalButton(
                    onClick = { resolveUriAndRun(onOpenScanner) },
                    enabled = !isExportingEnhanced,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(CoreUiR.string.camera_handoff_scanner))
                }
                FilledTonalButton(
                    onClick = { resolveUriAndRun(onOpenIdCardStudio) },
                    enabled = !isExportingEnhanced,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Badge, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(CoreUiR.string.camera_handoff_id_studio))
                }
                OutlinedButton(
                    onClick = { resolveUriAndRun(onShare) },
                    enabled = !isExportingEnhanced,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(CoreUiR.string.camera_handoff_share))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(CoreUiR.string.action_retake))
            }
        }
    )
}
