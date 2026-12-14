package com.studenthelper.app.feature.home

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.ui.components.StudentHelperLogoMark

@Composable
fun HomeRoute(
    onOpenPhotoEditor: () -> Unit,
    onOpenPrintStudio: () -> Unit,
    onOpenIdCardStudio: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenPdfWorkstation: () -> Unit,
    onOpenPhotoStudio: () -> Unit,
    onOpenVaultAndSettings: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(
        uiState = uiState,
        onOpenPhotoEditor = onOpenPhotoEditor,
        onOpenPrintStudio = onOpenPrintStudio,
        onOpenIdCardStudio = onOpenIdCardStudio,
        onOpenScanner = onOpenScanner,
        onOpenPdfWorkstation = onOpenPdfWorkstation,
        onOpenPhotoStudio = onOpenPhotoStudio,
        onOpenVaultAndSettings = onOpenVaultAndSettings
    )
}

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onOpenPhotoEditor: () -> Unit,
    onOpenPrintStudio: () -> Unit,
    onOpenIdCardStudio: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenPdfWorkstation: () -> Unit,
    onOpenPhotoStudio: () -> Unit,
    onOpenVaultAndSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StudentHelperLogoMark(size = 44.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "StudentHelper",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Offline Photo, Document & Print Utility",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "100% Offline",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "Photo & Print Studios",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        item {
            UtilityFeatureCard(
                title = "Photo & Document Editor",
                subtitle = "4-corner crop, perspective fix, adjustments, background removal, DPI & physical print size, KB/MB optimization",
                icon = Icons.Outlined.Tune,
                highlighted = true,
                onClick = onOpenPhotoEditor
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CompactUtilityCard(
                    title = "Passport Print Studio",
                    subtitle = "4×6 glossy, A4, A3, Auto Arrange & cutting guides",
                    icon = Icons.Outlined.Print,
                    onClick = onOpenPrintStudio,
                    modifier = Modifier.weight(1f)
                )
                CompactUtilityCard(
                    title = "ID Card Print Studio",
                    subtitle = "Aadhaar & PAN front/back at exact 85.6×54 mm",
                    icon = Icons.Outlined.Badge,
                    onClick = onOpenIdCardStudio,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Text(
                text = "Document & PDF Tools",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CompactUtilityCard(
                    title = "Document Scanner",
                    subtitle = "CameraX capture, perspective warp & offline OCR",
                    icon = Icons.Outlined.DocumentScanner,
                    onClick = onOpenScanner,
                    modifier = Modifier.weight(1f)
                )
                CompactUtilityCard(
                    title = "PDF Workstation",
                    subtitle = "Images to PDF, merge, split, compress & reorder",
                    icon = Icons.Outlined.PictureAsPdf,
                    onClick = onOpenPdfWorkstation,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            UtilityFeatureCard(
                title = "Quick Photo & Signature Compressor",
                subtitle = "Fast KB/MB compression, batch resize, signature background cleanup & format conversion",
                icon = Icons.Outlined.Compress,
                highlighted = false,
                onClick = onOpenPhotoStudio
            )
        }

        item {
            Text(
                text = "Local Storage & Print History",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        item {
            UtilityFeatureCard(
                title = "Encrypted Vault & Print History",
                subtitle = "${uiState.vaultDocumentCount} encrypted local document(s) • Default Print DPI: ${uiState.defaultPrintDpi} DPI • Settings & Theme",
                icon = Icons.Outlined.FolderSpecial,
                highlighted = false,
                onClick = onOpenVaultAndSettings
            )
        }
    }
}

@Composable
private fun UtilityFeatureCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (highlighted) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (highlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CompactUtilityCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(9.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
