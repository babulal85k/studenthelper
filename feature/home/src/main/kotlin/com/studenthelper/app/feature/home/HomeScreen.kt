package com.studenthelper.app.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.common.LocaleFormatter
import com.studenthelper.app.core.model.NewsNotice
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.ui.R as CoreUiR
import com.studenthelper.app.core.ui.components.EmptyStateView
import com.studenthelper.app.core.ui.components.ErrorStateView
import com.studenthelper.app.core.ui.components.LoadingSkeletonCard
import com.studenthelper.app.core.ui.components.OfflineBanner
import com.studenthelper.app.core.ui.components.OfficialDisclaimerBanner
import com.studenthelper.app.core.ui.components.StudentHelperLogoMark
import com.studenthelper.app.core.ui.components.VerificationBadge
import com.studenthelper.app.core.ui.theme.ExamSaathiTheme

@Composable
fun HomeRoute(
    onSearchSubmit: (String) -> Unit,
    onOpenPhotoStudio: () -> Unit,
    onOpenPdfTools: () -> Unit,
    onOpenAssistant: () -> Unit,
    onOpenJobs: () -> Unit,
    onOpenRecruitmentDetail: (String) -> Unit,
    onOpenNews: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenLiveRadar: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(
        uiState = uiState,
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onSearchSubmit = { onSearchSubmit(uiState.searchQuery) },
        onRefresh = viewModel::refresh,
        onOpenPhotoStudio = onOpenPhotoStudio,
        onOpenPdfTools = onOpenPdfTools,
        onOpenAssistant = onOpenAssistant,
        onOpenJobs = onOpenJobs,
        onOpenRecruitmentDetail = onOpenRecruitmentDetail,
        onOpenNews = onOpenNews,
        onOpenCalendar = onOpenCalendar,
        onOpenLiveRadar = onOpenLiveRadar
    )
}

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onSearchQueryChanged: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onRefresh: () -> Unit,
    onOpenPhotoStudio: () -> Unit,
    onOpenPdfTools: () -> Unit,
    onOpenAssistant: () -> Unit,
    onOpenJobs: () -> Unit,
    onOpenRecruitmentDetail: (String) -> Unit,
    onOpenNews: () -> Unit,
    onOpenCalendar: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenLiveRadar: () -> Unit = {}
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (!uiState.isOnline) {
                    item(key = "offline_banner") {
                        OfflineBanner()
                    }
                }

                item(key = "header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            StudentHelperLogoMark(size = 42.dp)
                            Column {
                                Text(
                                    text = stringResource(CoreUiR.string.brand_name),
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Region: ${uiState.preferredStateCode}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Sync latest updates"
                            )
                        }
                    }
                }

                item(key = "search_bar") {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchQueryChanged,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 488.dp)
                            .heightIn(min = 56.dp),
                        placeholder = {
                            Text(stringResource(CoreUiR.string.home_search_hint))
                        },
                        leadingIcon = {
                            Icon(imageVector = Icons.Outlined.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            if (uiState.searchQuery.isNotBlank()) {
                                TextButton(onClick = onSearchSubmit) {
                                    Text("Go")
                                }
                            }
                        },
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() })
                    )
                }

        item(key = "quick_tools") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(CoreUiR.string.home_quick_tools),
                    style = MaterialTheme.typography.titleMedium
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionCard(
                        title = stringResource(CoreUiR.string.home_photo_studio),
                        subtitle = stringResource(CoreUiR.string.home_photo_studio_sub),
                        icon = Icons.Outlined.PhotoCamera,
                        onClick = onOpenPhotoStudio,
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionCard(
                        title = stringResource(CoreUiR.string.home_pdf_tools),
                        subtitle = stringResource(CoreUiR.string.home_pdf_tools_sub),
                        icon = Icons.Outlined.PictureAsPdf,
                        onClick = onOpenPdfTools,
                        modifier = Modifier.weight(1f)
                    )
                }
                QuickActionCard(
                    title = "StudentHelper Live Radar",
                    subtitle = "Live official vacancies, discoveries, results & deadlines",
                    icon = Icons.Outlined.Radar,
                    onClick = onOpenLiveRadar,
                    modifier = Modifier.fillMaxWidth()
                )
                QuickActionCard(
                    title = stringResource(CoreUiR.string.home_ask_ai),
                    subtitle = stringResource(CoreUiR.string.home_ask_ai_sub),
                    icon = Icons.Outlined.AutoAwesome,
                    onClick = onOpenAssistant,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item(key = "portal_shortcuts") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    PortalShortcutChip(
                        label = stringResource(CoreUiR.string.home_admit_cards),
                        icon = Icons.Outlined.Badge,
                        onClick = onOpenNews
                    )
                }
                item {
                    PortalShortcutChip(
                        label = stringResource(CoreUiR.string.home_results),
                        icon = Icons.AutoMirrored.Outlined.FactCheck,
                        onClick = onOpenNews
                    )
                }
                item {
                    PortalShortcutChip(
                        label = stringResource(CoreUiR.string.home_exam_calendar),
                        icon = Icons.Outlined.CalendarMonth,
                        onClick = onOpenCalendar
                    )
                }
                item {
                    PortalShortcutChip(
                        label = stringResource(CoreUiR.string.home_current_affairs),
                        icon = Icons.Outlined.Newspaper,
                        onClick = onOpenNews
                    )
                }
            }
        }

        if (uiState.isRefreshing && uiState.feed.isCompletelyEmpty) {
            items(3, key = { "skeleton_$it" }) {
                LoadingSkeletonCard()
            }
        } else if (uiState.syncErrorMessage != null && uiState.feed.isCompletelyEmpty) {
            item(key = "sync_error") {
                ErrorStateView(
                    message = uiState.syncErrorMessage,
                    onRetry = onRefresh
                )
            }
        } else if (uiState.feed.isCompletelyEmpty) {
            item(key = "empty_feed") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    EmptyStateView(
                        title = stringResource(CoreUiR.string.home_no_verified_records_title),
                        subtitle = stringResource(CoreUiR.string.home_no_verified_records_sub)
                    )
                    Button(
                        onClick = onRefresh,
                        modifier = Modifier.widthIn(max = 320.dp)
                    ) {
                        Text(stringResource(CoreUiR.string.action_retry))
                    }
                }
            }
        } else {
            if (uiState.feed.announcements.isNotEmpty()) {
                item(key = "announcements_header") {
                    SectionHeader(
                        title = stringResource(CoreUiR.string.home_important_announcements),
                        actionLabel = stringResource(CoreUiR.string.home_view_all),
                        onAction = onOpenNews
                    )
                }
                items(uiState.feed.announcements, key = { "ann_${it.id}" }) { notice ->
                    NoticeSummaryCard(
                        notice = notice,
                        languageCode = uiState.language.code,
                        icon = Icons.Outlined.Campaign,
                        onClick = onOpenNews
                    )
                }
            }

            if (uiState.feed.latestVacancies.isNotEmpty()) {
                item(key = "latest_header") {
                    SectionHeader(
                        title = stringResource(CoreUiR.string.home_latest_vacancies),
                        actionLabel = stringResource(CoreUiR.string.home_view_all),
                        onAction = onOpenJobs
                    )
                }
                items(uiState.feed.latestVacancies, key = { "job_${it.id}" }) { recruitment ->
                    RecruitmentSummaryCard(
                        recruitment = recruitment,
                        languageCode = uiState.language.code,
                        onClick = { onOpenRecruitmentDetail(recruitment.id) }
                    )
                }
            }

            if (uiState.feed.closingSoon.isNotEmpty()) {
                item(key = "closing_header") {
                    SectionHeader(
                        title = stringResource(CoreUiR.string.home_closing_soon),
                        actionLabel = stringResource(CoreUiR.string.home_view_all),
                        onAction = onOpenJobs
                    )
                }
                items(uiState.feed.closingSoon, key = { "closing_${it.id}" }) { recruitment ->
                    RecruitmentSummaryCard(
                        recruitment = recruitment,
                        languageCode = uiState.language.code,
                        onClick = { onOpenRecruitmentDetail(recruitment.id) }
                    )
                }
            }

            if (uiState.feed.admitCards.isNotEmpty()) {
                item(key = "admit_header") {
                    SectionHeader(
                        title = stringResource(CoreUiR.string.home_admit_cards),
                        actionLabel = stringResource(CoreUiR.string.home_view_all),
                        onAction = onOpenNews
                    )
                }
                items(uiState.feed.admitCards, key = { "admit_${it.id}" }) { notice ->
                    NoticeSummaryCard(
                        notice = notice,
                        languageCode = uiState.language.code,
                        icon = Icons.Outlined.Badge,
                        onClick = onOpenNews
                    )
                }
            }

            if (uiState.feed.results.isNotEmpty()) {
                item(key = "results_header") {
                    SectionHeader(
                        title = stringResource(CoreUiR.string.home_results),
                        actionLabel = stringResource(CoreUiR.string.home_view_all),
                        onAction = onOpenNews
                    )
                }
                items(uiState.feed.results, key = { "res_${it.id}" }) { notice ->
                    NoticeSummaryCard(
                        notice = notice,
                        languageCode = uiState.language.code,
                        icon = Icons.AutoMirrored.Outlined.FactCheck,
                        onClick = onOpenNews
                    )
                }
            }

            if (uiState.feed.examCalendarEvents.isNotEmpty()) {
                item(key = "calendar_header") {
                    SectionHeader(
                        title = stringResource(CoreUiR.string.home_exam_calendar),
                        actionLabel = stringResource(CoreUiR.string.home_view_all),
                        onAction = onOpenCalendar
                    )
                }
                items(uiState.feed.examCalendarEvents, key = { "cal_${it.id}" }) { notice ->
                    NoticeSummaryCard(
                        notice = notice,
                        languageCode = uiState.language.code,
                        icon = Icons.Outlined.CalendarMonth,
                        onClick = onOpenCalendar
                    )
                }
            }

            if (uiState.feed.currentAffairs.isNotEmpty()) {
                item(key = "affairs_header") {
                    SectionHeader(
                        title = stringResource(CoreUiR.string.home_current_affairs),
                        actionLabel = stringResource(CoreUiR.string.home_view_all),
                        onAction = onOpenNews
                    )
                }
                items(uiState.feed.currentAffairs, key = { "ca_${it.id}" }) { notice ->
                    NoticeSummaryCard(
                        notice = notice,
                        languageCode = uiState.language.code,
                        icon = Icons.Outlined.Newspaper,
                        onClick = onOpenNews
                    )
                }
            }
        }

        item(key = "disclaimer") {
            OfficialDisclaimerBanner()
        }
            }
        }
    }
}

@Composable
private fun QuickActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .heightIn(min = 84.dp)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PortalShortcutChip(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    AssistChip(
        onClick = onClick,
        label = { Text(text = label) },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    )
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, style = MaterialTheme.typography.titleLarge)
        TextButton(
            onClick = onAction,
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun RecruitmentSummaryCard(
    recruitment: Recruitment,
    languageCode: String,
    onClick: () -> Unit
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${recruitment.authorityCode} • ${recruitment.referenceNumber}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                VerificationBadge(status = recruitment.verificationStatus)
            }
            Text(
                text = recruitment.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val vacanciesText = recruitment.vacancyCount?.let {
                "Vacancies: ${LocaleFormatter.formatCount(it, languageCode)}"
            } ?: "Vacancies: See official notice"
            val closingText = "Closes: ${LocaleFormatter.formatIsoDate(recruitment.closingDateIso, languageCode)}"
            Text(
                text = "$vacanciesText  •  $closingText",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun NoticeSummaryCard(
    notice: NewsNotice,
    languageCode: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = notice.authorityName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                VerificationBadge(status = notice.verificationStatus)
            }
            Text(text = notice.title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Published: ${LocaleFormatter.formatIsoDate(notice.publishedAtIso, languageCode)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    ExamSaathiTheme {
        HomeScreen(
            uiState = HomeUiState(),
            onSearchQueryChanged = {},
            onSearchSubmit = {},
            onRefresh = {},
            onOpenPhotoStudio = {},
            onOpenPdfTools = {},
            onOpenAssistant = {},
            onOpenJobs = {},
            onOpenRecruitmentDetail = {},
            onOpenNews = {},
            onOpenCalendar = {}
        )
    }
}
