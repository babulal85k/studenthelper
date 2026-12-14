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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.model.LiveRadarItem
import com.studenthelper.app.core.model.RadarStatusBadge
import com.studenthelper.app.core.ui.components.SafeExternalUrlLauncher

private val RADAR_STATE_FILTERS = listOf("ALL", "IN", "CG", "MP", "UP", "MH", "RJ", "BR")

@Composable
fun LiveRadarRoute(
    onBack: () -> Unit,
    viewModel: LiveRadarViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LiveRadarScreen(
        uiState = uiState,
        onBack = onBack,
        onSelectState = viewModel::selectState,
        onRefresh = { viewModel.refresh() }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveRadarScreen(
    uiState: LiveRadarUiState,
    onBack: () -> Unit,
    onSelectState: (String) -> Unit,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("StudentHelper Live Radar") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh Live Radar"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "state_chips") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(RADAR_STATE_FILTERS, key = { it }) { code ->
                        FilterChip(
                            selected = uiState.selectedState == code,
                            onClick = { onSelectState(code) },
                            label = { Text(if (code == "ALL") "All India" else code) }
                        )
                    }
                }
            }

            if (uiState.isLoading) {
                item(key = "loading") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            if (uiState.errorMessage != null) {
                item(key = "error") {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Live Radar Offline",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = uiState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(onClick = onRefresh) {
                                Text("Retry")
                            }
                        }
                    }
                }
            }

            val feed = uiState.feed
            if (feed != null) {
                if (feed.stateActivity.isNotEmpty()) {
                    item(key = "state_activity") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "State-Wise Recruitment Activity",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(feed.stateActivity, key = { it.stateCode }) { st ->
                                    Card(onClick = { onSelectState(st.stateCode) }) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(
                                                text = st.stateCode,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "${st.verifiedRecruitments} Verified",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color(0xFF047857)
                                            )
                                            Text(
                                                text = "${st.discoveredNotices} Discovered",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color(0xFFB45309)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                radarSection(
                    sectionKey = "published",
                    title = "Latest Published Vacancies",
                    subtitle = "Human-verified and published official recruitments",
                    items = feed.latestPublishedVacancies,
                    onOpenLink = { SafeExternalUrlLauncher.openUrl(context, it) }
                )

                radarSection(
                    sectionKey = "closing",
                    title = "Closing Soon Applications",
                    subtitle = "Verified deadlines closing within 14 days",
                    items = feed.closingSoonApplications,
                    onOpenLink = { SafeExternalUrlLauncher.openUrl(context, it) }
                )

                radarSection(
                    sectionKey = "discovered",
                    title = "Latest Discovered Notices (Unverified)",
                    subtitle = "Freshly detected notices awaiting human verification",
                    items = feed.latestDiscoveredNotices,
                    onOpenLink = { SafeExternalUrlLauncher.openUrl(context, it) }
                )

                radarSection(
                    sectionKey = "results",
                    title = "Latest Results, Admit Cards & Answer Keys",
                    subtitle = "Verified examination updates and download links",
                    items = feed.latestResults + feed.latestAdmitCards + feed.recentAnswerKeys,
                    onOpenLink = { SafeExternalUrlLauncher.openUrl(context, it) }
                )

                radarSection(
                    sectionKey = "corrections",
                    title = "Postponements & Important Corrections",
                    subtitle = "Deadline extensions, postponements, and corrigendums",
                    items = feed.examPostponements + feed.importantCorrections,
                    onOpenLink = { SafeExternalUrlLauncher.openUrl(context, it) }
                )
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.radarSection(
    sectionKey: String,
    title: String,
    subtitle: String,
    items: List<LiveRadarItem>,
    onOpenLink: (String) -> Unit
) {
    item(key = "${sectionKey}_header") {
        Column(modifier = Modifier.padding(top = 6.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    if (items.isEmpty()) {
        item(key = "${sectionKey}_empty") {
            Text(
                text = "No updates currently in this section.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        items(items, key = { "${sectionKey}_${it.id}" }) { item ->
            RadarItemCard(item = item, onOpenLink = onOpenLink)
        }
    }
}

@Composable
private fun RadarItemCard(
    item: LiveRadarItem,
    onOpenLink: (String) -> Unit
) {
    val (badgeLabel, badgeBg, badgeFg) = when (item.statusBadge) {
        RadarStatusBadge.PUBLISHED -> Triple("PUBLISHED · Verified", Color(0xFFD1FAE5), Color(0xFF065F46))
        RadarStatusBadge.VERIFIED -> Triple("VERIFIED", Color(0xFFDBEAFE), Color(0xFF1E40AF))
        RadarStatusBadge.DISCOVERED -> Triple("DISCOVERED · Unverified", Color(0xFFFEF3C7), Color(0xFF92400E))
    }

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
                    text = item.authorityCode,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Surface(
                    color = badgeBg,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = badgeLabel,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = badgeFg
                    )
                }
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            item.note?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item.officialUrl?.let { url ->
                TextButton(
                    onClick = { onOpenLink(url) },
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Open Official Link")
                }
            }
        }
    }
}
