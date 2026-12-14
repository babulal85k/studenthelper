package com.studenthelper.app.feature.jobs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.common.LocaleFormatter
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.ui.components.ErrorStateView
import com.studenthelper.app.core.ui.components.LoadingSkeletonCard
import com.studenthelper.app.core.ui.components.SafeExternalUrlLauncher
import com.studenthelper.app.core.ui.components.OfficialDisclaimerBanner
import com.studenthelper.app.core.ui.components.VerificationBadge

private const val NOT_SPECIFIED = "Not specified in official notice"

@Composable
fun RecruitmentDetailRoute(
    recruitmentId: String,
    onBack: () -> Unit,
    onOpenPhotoStudio: () -> Unit,
    viewModel: RecruitmentDetailViewModel = hiltViewModel()
) {
    LaunchedEffect(recruitmentId) {
        viewModel.load(recruitmentId)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    fun openOfficialUrl(url: String) {
        SafeExternalUrlLauncher.openUrl(context, url)
    }

    RecruitmentDetailScreen(
        uiState = uiState,
        onBack = onBack,
        onToggleSaved = viewModel::toggleSaved,
        onRetry = viewModel::refresh,
        onOpenOfficialNotification = ::openOfficialUrl,
        onOpenApplicationPortal = ::openOfficialUrl,
        onOpenPhotoStudio = onOpenPhotoStudio
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecruitmentDetailScreen(
    uiState: RecruitmentDetailUiState,
    onBack: () -> Unit,
    onToggleSaved: () -> Unit,
    onRetry: () -> Unit,
    onOpenOfficialNotification: (String) -> Unit,
    onOpenApplicationPortal: (String) -> Unit,
    onOpenPhotoStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Recruitment Details") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    if (uiState.recruitment != null) {
                        IconButton(onClick = onToggleSaved) {
                            Icon(
                                imageVector = if (uiState.isSaved) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = if (uiState.isSaved) "Remove bookmark" else "Save recruitment"
                            )
                        }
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
            when {
                uiState.isLoading -> {
                    LoadingSkeletonCard()
                    LoadingSkeletonCard()
                }
                uiState.recruitment == null -> {
                    ErrorStateView(
                        message = uiState.errorMessage ?: "Recruitment record not available offline.",
                        onRetry = onRetry
                    )
                }
                else -> {
                    RecruitmentDetailContent(
                        rec = uiState.recruitment,
                        languageCode = uiState.language.code,
                        onOpenOfficialNotification = onOpenOfficialNotification,
                        onOpenApplicationPortal = onOpenApplicationPortal,
                        onOpenPhotoStudio = onOpenPhotoStudio
                    )
                }
            }
        }
    }
}

@Composable
private fun RecruitmentDetailContent(
    rec: Recruitment,
    languageCode: String,
    onOpenOfficialNotification: (String) -> Unit,
    onOpenApplicationPortal: (String) -> Unit,
    onOpenPhotoStudio: () -> Unit
) {
    VerificationBadge(status = rec.verificationStatus)
    Text(text = rec.title, style = MaterialTheme.typography.headlineMedium)
    Text(
        text = "${rec.authorityName} (${rec.authorityCode}) • Ref: ${rec.referenceNumber}",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        rec.officialNotificationUrl?.let { url ->
            OutlinedButton(
                onClick = { onOpenOfficialNotification(url) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Official Notice")
            }
        }
        rec.officialApplicationUrl?.let { url ->
            Button(
                onClick = { onOpenApplicationPortal(url) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Apply Portal")
            }
        }
    }

    Card(shape = MaterialTheme.shapes.medium) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DetailRow("Authority", "${rec.authorityName} (${rec.authorityCode})")
            DetailRow("Reference Number", rec.referenceNumber)
            DetailRow(
                "Vacancy Count",
                rec.vacancyCount?.let { LocaleFormatter.formatCount(it, languageCode) } ?: NOT_SPECIFIED
            )
            DetailRow("Educational Qualification", rec.qualificationSummary ?: NOT_SPECIFIED)
            DetailRow("Age Limit", rec.ageLimitSummary ?: NOT_SPECIFIED)
            DetailRow("Category Relaxations", rec.categoryRelaxationsSummary ?: NOT_SPECIFIED)
            DetailRow("Application Fees", rec.applicationFeeSummary ?: NOT_SPECIFIED)
            DetailRow("Opening Date", LocaleFormatter.formatIsoDate(rec.openingDateIso, languageCode))
            DetailRow("Closing Date", LocaleFormatter.formatIsoDate(rec.closingDateIso, languageCode))
            DetailRow("Exam Date", LocaleFormatter.formatIsoDate(rec.examDateIso, languageCode))
            DetailRow(
                "Selection Procedure",
                if (rec.selectionProcedure.isEmpty()) NOT_SPECIFIED
                else rec.selectionProcedure.joinToString(" → ")
            )
            DetailRow("Salary Information", rec.salarySummary ?: NOT_SPECIFIED)
            DetailRow(
                "Last Verified Date",
                LocaleFormatter.formatIsoDate(rec.lastVerifiedAtIso, languageCode)
            )
            DetailRow(
                "Revision History",
                "Revision v${rec.revisionNumber}" + (rec.revisionNotes?.let { " — $it" } ?: "")
            )
        }
    }

    OutlinedButton(
        onClick = onOpenPhotoStudio,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Prepare Photo & Signature for this Exam")
    }

    OfficialDisclaimerBanner()
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
        HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
    }
}
