package com.studenthelper.app.feature.profile

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.common.LocaleFormatter
import com.studenthelper.app.core.datastore.ThemeMode
import com.studenthelper.app.core.model.DocumentCategory
import com.studenthelper.app.core.model.DocumentVaultItem
import com.studenthelper.app.core.model.FileSizeConverter
import com.studenthelper.app.core.model.SupportedLanguage
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.core.ui.components.EmptyStateCard
import com.studenthelper.app.core.ui.i18n.LocalAppLanguage
import com.studenthelper.app.core.ui.i18n.labelRes
import java.io.File

@Composable
fun ProfileRoute(
    selectedLanguage: SupportedLanguage,
    onLanguageSelected: (SupportedLanguage) -> Unit,
    viewModel: ProfileViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val shareChooserTitle = stringResource(CoreUiR.string.msg_share_doc_chooser)
    val shareFailedLabel = stringResource(CoreUiR.string.msg_share_failed)
    var pendingImportCategory by remember { mutableStateOf(DocumentCategory.ID_PROOF) }

    val vaultFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importVaultDocumentFromUri(uri, pendingImportCategory)
        }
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
            context.startActivity(Intent.createChooser(intent, shareChooserTitle))
        }.onFailure { err ->
            Toast.makeText(
                context,
                err.localizedMessage ?: shareFailedLabel,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    ProfileScreen(
        uiState = uiState,
        selectedLanguage = selectedLanguage,
        onLanguageSelected = { lang ->
            viewModel.setLanguage(lang)
            onLanguageSelected(lang)
        },
        onSelectCategory = viewModel::selectVaultCategory,
        onAddToVault = { category ->
            pendingImportCategory = category
            vaultFilePicker.launch(arrayOf("image/*", "application/pdf"))
        },
        onShareVaultItem = { item ->
            viewModel.decryptVaultItemToShareFile(item) { file, mime ->
                shareFile(file, mime)
            }
        },
        onRenameVaultItem = viewModel::renameVaultDocument,
        onDeleteVaultItem = viewModel::deleteVaultDocument,
        onRefreshHistory = viewModel::refreshPrintHistory,
        onShareHistoryItem = { item -> shareFile(item.file, item.mimeType) },
        onDeleteHistoryItem = { item -> viewModel.deleteExportHistoryFile(item.file) },
        onThemeModeChanged = viewModel::setThemeMode,
        onDynamicColorChanged = viewModel::setDynamicColor,
        onDefaultPrintDpiChanged = viewModel::setDefaultPrintDpi,
        onDismissBanner = viewModel::clearBanner
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    uiState: VaultSettingsUiState,
    selectedLanguage: SupportedLanguage,
    onLanguageSelected: (SupportedLanguage) -> Unit,
    onSelectCategory: (DocumentCategory?) -> Unit,
    onAddToVault: (DocumentCategory) -> Unit,
    onShareVaultItem: (DocumentVaultItem) -> Unit,
    onRenameVaultItem: (String, String) -> Unit,
    onDeleteVaultItem: (String) -> Unit,
    onRefreshHistory: () -> Unit,
    onShareHistoryItem: (LocalExportFileItem) -> Unit,
    onDeleteHistoryItem: (LocalExportFileItem) -> Unit,
    onThemeModeChanged: (ThemeMode) -> Unit,
    onDynamicColorChanged: (Boolean) -> Unit,
    onDefaultPrintDpiChanged: (Int) -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var renameTarget by remember { mutableStateOf<DocumentVaultItem?>(null) }
    var showPrivacyPolicy by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val appMetadata = remember(context) { readAppBuildMetadata(context) }
    val langTag = LocalAppLanguage.current.code
    val vaultCountStr = LocaleFormatter.formatCount(uiState.vaultDocuments.size, langTag)

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(stringResource(CoreUiR.string.tab_vault_count, vaultCountStr), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                icon = { Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = {
                    selectedTab = 1
                    onRefreshHistory()
                },
                text = { Text(stringResource(CoreUiR.string.tab_print_history), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                icon = { Icon(Icons.Outlined.Print, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text(stringResource(CoreUiR.string.tab_settings), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                icon = { Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(18.dp)) }
            )
        }

        val banner = uiState.errorMessage ?: uiState.statusMessage
        if (banner != null) {
            val isErr = uiState.errorMessage != null
            Surface(
                color = if (isErr) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = banner,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismissBanner) { Text(stringResource(CoreUiR.string.action_ok)) }
                }
            }
        }

        when (selectedTab) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(CoreUiR.string.vault_header_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(CoreUiR.string.vault_header_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = { onAddToVault(uiState.selectedCategory ?: DocumentCategory.ID_PROOF) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(CoreUiR.string.vault_add_button))
                                }
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = uiState.selectedCategory == null,
                                onClick = { onSelectCategory(null) },
                                label = { Text(stringResource(CoreUiR.string.filter_all)) }
                            )
                            DocumentCategory.entries.forEach { cat ->
                                FilterChip(
                                    selected = uiState.selectedCategory == cat,
                                    onClick = { onSelectCategory(cat) },
                                    label = { Text(stringResource(cat.labelRes())) }
                                )
                            }
                        }
                    }

                    if (uiState.vaultDocuments.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = stringResource(CoreUiR.string.vault_empty_title),
                                subtitle = stringResource(CoreUiR.string.vault_empty_subtitle)
                            )
                        }
                    } else {
                        items(uiState.vaultDocuments, key = { it.id }) { doc ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Outlined.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(doc.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = "${stringResource(doc.category.labelRes())} • ${FileSizeConverter.formatBytes(doc.sizeBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { renameTarget = doc }) {
                                        Icon(Icons.Outlined.Edit, contentDescription = stringResource(CoreUiR.string.action_rename))
                                    }
                                    IconButton(onClick = { onShareVaultItem(doc) }) {
                                        Icon(Icons.Outlined.Share, contentDescription = stringResource(CoreUiR.string.action_share))
                                    }
                                    IconButton(onClick = { onDeleteVaultItem(doc.id) }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = stringResource(CoreUiR.string.action_delete))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(CoreUiR.string.history_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            IconButton(onClick = onRefreshHistory) {
                                Icon(Icons.Outlined.Refresh, contentDescription = stringResource(CoreUiR.string.history_refresh_cd))
                            }
                        }
                    }

                    if (uiState.printHistoryFiles.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = stringResource(CoreUiR.string.history_empty_title),
                                subtitle = stringResource(CoreUiR.string.history_empty_subtitle)
                            )
                        }
                    } else {
                        items(uiState.printHistoryFiles, key = { it.file.absolutePath }) { item ->
                            val dateStr = remember(item.lastModifiedEpochMs, langTag) {
                                LocaleFormatter.formatDateTime(item.lastModifiedEpochMs, langTag)
                            }
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.file.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = "${stringResource(item.sourceLabelRes)} • ${FileSizeConverter.formatBytes(item.sizeBytes)} • $dateStr",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { onShareHistoryItem(item) }) {
                                        Icon(Icons.Outlined.Share, contentDescription = stringResource(CoreUiR.string.action_share))
                                    }
                                    IconButton(onClick = { onDeleteHistoryItem(item) }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = stringResource(CoreUiR.string.action_delete))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(stringResource(CoreUiR.string.settings_appearance), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    ThemeMode.entries.forEach { mode ->
                                        val modeRes = when (mode) {
                                            ThemeMode.SYSTEM -> CoreUiR.string.theme_system
                                            ThemeMode.LIGHT -> CoreUiR.string.theme_light
                                            ThemeMode.DARK -> CoreUiR.string.theme_dark
                                        }
                                        FilterChip(
                                            selected = uiState.preferences.themeMode == mode,
                                            onClick = { onThemeModeChanged(mode) },
                                            label = { Text(stringResource(modeRes)) }
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(CoreUiR.string.settings_dynamic_color),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = uiState.preferences.dynamicColorEnabled,
                                        onCheckedChange = onDynamicColorChanged
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(stringResource(CoreUiR.string.settings_default_dpi), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(150, 200, 300, 600).forEach { dpi ->
                                        FilterChip(
                                            selected = uiState.preferences.defaultPrintDpi == dpi,
                                            onClick = { onDefaultPrintDpiChanged(dpi) },
                                            label = { Text("$dpi DPI") }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(stringResource(CoreUiR.string.settings_language), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    SupportedLanguage.entries.forEach { lang ->
                                        FilterChip(
                                            selected = selectedLanguage == lang,
                                            onClick = { onLanguageSelected(lang) },
                                            label = { Text(lang.nativeName) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(stringResource(CoreUiR.string.settings_offline_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = stringResource(CoreUiR.string.settings_offline_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = { showPrivacyPolicy = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Outlined.PrivacyTip, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(CoreUiR.string.privacy_policy_view_btn))
                                }
                            }
                        }
                    }

                    item {
                        HelpSupportCard(metadata = appMetadata)
                    }

                    item {
                        AboutDeveloperCard(
                            metadata = appMetadata,
                            onViewPrivacyPolicy = { showPrivacyPolicy = true }
                        )
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        var draft by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(CoreUiR.string.vault_rename_title)) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(stringResource(CoreUiR.string.vault_doc_name_label)) },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameVaultItem(target.id, draft)
                    renameTarget = null
                }) { Text(stringResource(CoreUiR.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(stringResource(CoreUiR.string.action_cancel)) }
            }
        )
    }

    if (showPrivacyPolicy) {
        PrivacyPolicyDialog(onDismiss = { showPrivacyPolicy = false })
    }
    }
}
