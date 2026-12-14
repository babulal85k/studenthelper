package com.studenthelper.app.feature.jobs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studenthelper.app.core.common.LocaleFormatter
import com.studenthelper.app.core.model.AuthorityCategory
import com.studenthelper.app.core.model.IndianStatesRegistry
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.ui.components.EmptyStateView
import com.studenthelper.app.core.ui.components.ErrorStateView
import com.studenthelper.app.core.ui.components.LoadingSkeletonCard
import com.studenthelper.app.core.ui.components.OfflineBanner
import com.studenthelper.app.core.ui.components.OfficialDisclaimerBanner
import com.studenthelper.app.core.ui.components.VerificationBadge

@Composable
fun JobsFeedRoute(
    initialQuery: String,
    onOpenDetail: (String) -> Unit,
    viewModel: JobsViewModel = hiltViewModel()
) {
    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank()) {
            viewModel.applyInitialQuery(initialQuery)
        }
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    JobsFeedScreen(
        uiState = uiState,
        onQueryChanged = viewModel::onQueryChanged,
        onSearchSubmit = viewModel::refresh,
        onStateSelected = viewModel::onStateSelected,
        onAuthoritySelected = viewModel::onAuthoritySelected,
        onCategorySelected = viewModel::onCategorySelected,
        onQualificationChanged = viewModel::onQualificationChanged,
        onAgeInputChanged = viewModel::onAgeInputChanged,
        onDeadlineInputChanged = viewModel::onDeadlineInputChanged,
        onToggleSavedOnly = viewModel::onToggleSavedOnly,
        onClearFilters = viewModel::clearFilters,
        onToggleSaved = viewModel::toggleSaved,
        onRefresh = viewModel::refresh,
        onOpenDetail = onOpenDetail
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun JobsFeedScreen(
    uiState: JobsFeedUiState,
    onQueryChanged: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onStateSelected: (String?) -> Unit,
    onAuthoritySelected: (String?) -> Unit,
    onCategorySelected: (AuthorityCategory?) -> Unit,
    onQualificationChanged: (String) -> Unit,
    onAgeInputChanged: (String) -> Unit,
    onDeadlineInputChanged: (String) -> Unit,
    onToggleSavedOnly: () -> Unit,
    onClearFilters: () -> Unit,
    onToggleSaved: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showFilterSheet by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!uiState.isOnline) {
                item(key = "offline") { OfflineBanner() }
            }

            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Government Recruitments",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh recruitments")
                    }
                }
            }

            item(key = "search_bar") {
                OutlinedTextField(
                    value = uiState.filter.query,
                    onValueChange = onQueryChanged,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search vacancy, authority, or reference number…") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { showFilterSheet = true }) {
                            Icon(Icons.Outlined.FilterList, contentDescription = "Open filters")
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() })
                )
            }

            item(key = "quick_filters") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = uiState.filter.activeFilterCount > 0,
                            onClick = { showFilterSheet = true },
                            label = {
                                Text(
                                    if (uiState.filter.activeFilterCount > 0) {
                                        "Filters (${uiState.filter.activeFilterCount})"
                                    } else {
                                        "All Filters"
                                    }
                                )
                            }
                        )
                    }
                    item {
                        FilterChip(
                            selected = uiState.filter.savedOnly,
                            onClick = onToggleSavedOnly,
                            label = { Text("Saved (${uiState.savedIds.size})") }
                        )
                    }
                    items(AuthorityCategory.entries.take(6)) { cat ->
                        FilterChip(
                            selected = uiState.filter.category == cat,
                            onClick = {
                                onCategorySelected(if (uiState.filter.category == cat) null else cat)
                            },
                            label = { Text(cat.name.replace('_', ' ')) }
                        )
                    }
                    if (uiState.filter.activeFilterCount > 0 || uiState.filter.query.isNotBlank()) {
                        item {
                            TextButton(onClick = onClearFilters) {
                                Text("Clear")
                            }
                        }
                    }
                }
            }

            if (uiState.isRefreshing && uiState.recruitments.isEmpty()) {
                items(4, key = { "skel_$it" }) { LoadingSkeletonCard() }
            } else if (uiState.syncError != null && uiState.recruitments.isEmpty()) {
                item(key = "error") {
                    ErrorStateView(message = uiState.syncError, onRetry = onRefresh)
                }
            } else if (uiState.recruitments.isEmpty()) {
                item(key = "empty") {
                    EmptyStateView(
                        title = "No matching verified recruitments",
                        subtitle = "Try clearing filters or refresh when online to load verified Central & State recruitment notifications."
                    )
                }
            } else {
                items(uiState.recruitments, key = { it.id }) { recruitment ->
                    JobFeedCard(
                        recruitment = recruitment,
                        isSaved = recruitment.id in uiState.savedIds,
                        languageCode = uiState.language.code,
                        onToggleSaved = { onToggleSaved(recruitment.id) },
                        onClick = { onOpenDetail(recruitment.id) }
                    )
                }
            }

            item(key = "disclaimer") { OfficialDisclaimerBanner() }
        }
    }

    if (showFilterSheet) {
        ModalBottomSheet(onDismissRequest = { showFilterSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Filter Recruitments", style = MaterialTheme.typography.titleLarge)

                Text("State / Region", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IndianStatesRegistry.allRegions.take(14).forEach { region ->
                        val selected = uiState.filter.stateCode == region.code
                        FilterChip(
                            selected = selected,
                            onClick = { onStateSelected(if (selected) null else region.code) },
                            label = { Text(region.name) }
                        )
                    }
                }

                Text("Category", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AuthorityCategory.entries.forEach { cat ->
                        val selected = uiState.filter.category == cat
                        FilterChip(
                            selected = selected,
                            onClick = { onCategorySelected(if (selected) null else cat) },
                            label = { Text(cat.displayName) }
                        )
                    }
                }

                OutlinedTextField(
                    value = uiState.filter.authorityCode.orEmpty(),
                    onValueChange = { onAuthoritySelected(it.ifBlank { null }) },
                    label = { Text("Authority Code (e.g. UPSC, SSC, RRB, CGPSC)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = uiState.filter.qualification,
                    onValueChange = onQualificationChanged,
                    label = { Text("Qualification (e.g. 10th, 12th, Graduate, B.Tech)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = uiState.ageInput,
                        onValueChange = onAgeInputChanged,
                        label = { Text("Your Age") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = uiState.deadlineInput,
                        onValueChange = onDeadlineInputChanged,
                        label = { Text("Closes Before (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onClearFilters()
                            showFilterSheet = false
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Reset") }
                    Button(
                        onClick = {
                            onSearchSubmit()
                            showFilterSheet = false
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Apply Filters") }
                }
            }
        }
    }
}

@Composable
private fun JobFeedCard(
    recruitment: Recruitment,
    isSaved: Boolean,
    languageCode: String,
    onToggleSaved: () -> Unit,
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${recruitment.authorityCode} • ${recruitment.referenceNumber}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.size(2.dp))
                    VerificationBadge(status = recruitment.verificationStatus)
                }
                IconButton(onClick = onToggleSaved) {
                    Icon(
                        imageVector = if (isSaved) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = if (isSaved) "Remove bookmark" else "Save recruitment",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Text(
                text = recruitment.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = recruitment.vacancyCount?.let {
                        "Posts: ${LocaleFormatter.formatCount(it, languageCode)}"
                    } ?: "Posts: See notice",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Last date: ${LocaleFormatter.formatIsoDate(recruitment.closingDateIso, languageCode)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            recruitment.qualificationSummary?.let { qual ->
                Text(
                    text = "Qualification: $qual",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
