package com.studenthelper.app.feature.news

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.model.NewsNotice
import com.studenthelper.app.core.model.NoticeModuleType
import com.studenthelper.app.core.ui.components.EmptyStateView
import com.studenthelper.app.core.ui.components.OfflineBanner
import com.studenthelper.app.core.ui.components.OfficialDisclaimerBanner
import com.studenthelper.app.core.ui.components.SafeExternalUrlLauncher
import com.studenthelper.app.core.ui.components.VerificationBadge

@Composable
fun NewsRoute(
    onOpenCalendar: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NewsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    NewsScreen(
        uiState = uiState,
        onSelectModule = viewModel::selectModule,
        onQueryChanged = viewModel::onQueryChanged,
        onRefresh = viewModel::refresh,
        onOpenCalendar = onOpenCalendar,
        modifier = modifier
    )
}

@Composable
fun NewsScreen(
    uiState: NewsFeedUiState,
    onSelectModule: (NoticeModuleType?) -> Unit,
    onQueryChanged: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenCalendar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Column(modifier = modifier.fillMaxSize()) {
        if (!uiState.isOnline) {
            OfflineBanner()
        }
        if (uiState.isRefreshing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Notices, Admit Cards & Results",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onOpenCalendar) {
                Icon(Icons.Outlined.CalendarMonth, contentDescription = "Open Exam Calendar")
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh Notices")
            }
        }

        OutlinedTextField(
            value = uiState.query,
            onValueChange = onQueryChanged,
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            placeholder = { Text("Search admit cards, results, answer keys, news...") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = uiState.selectedModule == null,
                    onClick = { onSelectModule(null) },
                    label = { Text("All Verified") }
                )
            }
            items(NoticeModuleType.entries) { module ->
                FilterChip(
                    selected = uiState.selectedModule == module,
                    onClick = { onSelectModule(module) },
                    label = { Text(module.displayLabel()) }
                )
            }
        }

        uiState.syncError?.let { error ->
            Text(
                text = "Offline / sync notice: $error",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (uiState.notices.isEmpty()) {
                item {
                    EmptyStateView(
                        title = "No verified notices in this module yet",
                        subtitle = "StudentHelper publishes only human-verified government notices, admit cards, answer keys, results, and cutoffs with official source links."
                    )
                }
            } else {
                items(uiState.notices, key = { it.id }) { notice ->
                    NoticeProvenanceCard(
                        notice = notice,
                        onOpenOfficial = { url ->
                            SafeExternalUrlLauncher.openUrl(context, url)
                        }
                    )
                }
            }
            item { OfficialDisclaimerBanner() }
        }
    }
}

@Composable
private fun NoticeProvenanceCard(
    notice: NewsNotice,
    onOpenOfficial: (String) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${notice.type.displayLabel()} · ${notice.authorityName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                VerificationBadge(status = notice.verificationStatus)
            }
            Text(
                text = notice.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = notice.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Published: ${notice.publishedAtIso.take(10)} · Retrieved: ${notice.retrievedAtIso.take(10)} · Rev ${notice.revisionNumber}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = { onOpenOfficial(notice.sourceUrl) }) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
                Text("  Open Official Website")
            }
        }
    }
}

private fun NoticeModuleType.displayLabel(): String = when (this) {
    NoticeModuleType.VACANCY_NEWS -> "Vacancy News"
    NoticeModuleType.ANNOUNCEMENT -> "Announcements"
    NoticeModuleType.EXAM_SCHEDULE -> "Exam Schedules"
    NoticeModuleType.ADMIT_CARD -> "Admit Cards"
    NoticeModuleType.ANSWER_KEY -> "Answer Keys"
    NoticeModuleType.RESULT -> "Results"
    NoticeModuleType.CUTOFF -> "Cutoffs"
    NoticeModuleType.MERIT_LIST -> "Merit Lists"
    NoticeModuleType.DOCUMENT_VERIFICATION -> "Doc Verification"
    NoticeModuleType.CANCELLATION -> "Cancellations"
    NoticeModuleType.GOVT_SCHEME -> "Govt Schemes"
    NoticeModuleType.CURRENT_AFFAIRS -> "Current Affairs"
}
