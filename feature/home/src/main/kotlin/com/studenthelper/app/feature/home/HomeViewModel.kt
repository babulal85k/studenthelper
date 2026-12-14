package com.studenthelper.app.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.HomeDashboardFeed
import com.studenthelper.app.core.data.HomeRepository
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.SupportedLanguage
import com.studenthelper.app.core.network.NetworkMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val searchQuery: String = "",
    val preferredStateCode: String = "IN",
    val language: SupportedLanguage = SupportedLanguage.ENGLISH,
    val isOnline: Boolean = true,
    val isRefreshing: Boolean = false,
    val syncErrorMessage: String? = null,
    val feed: HomeDashboardFeed = HomeDashboardFeed()
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val homeRepository: HomeRepository,
    private val preferencesDataSource: UserPreferencesDataSource,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val isRefreshing = MutableStateFlow(false)
    private val syncErrorMessage = MutableStateFlow<String?>(null)

    private val feedFlow = preferencesDataSource.userPreferences.flatMapLatest { prefs ->
        homeRepository.observeDashboard(prefs.preferredStateCode)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        searchQuery,
        preferencesDataSource.userPreferences,
        networkMonitor.isOnline,
        isRefreshing,
        syncErrorMessage,
        feedFlow
    ) { values ->
        val query = values[0] as String
        val prefs = values[1] as com.studenthelper.app.core.datastore.UserPreferences
        val online = values[2] as Boolean
        val refreshing = values[3] as Boolean
        val error = values[4] as String?
        val feed = values[5] as HomeDashboardFeed
        HomeUiState(
            searchQuery = query,
            preferredStateCode = prefs.preferredStateCode,
            language = prefs.selectedLanguage,
            isOnline = online,
            isRefreshing = refreshing,
            syncErrorMessage = error,
            feed = feed
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )

    init {
        refresh()
    }

    fun onSearchQueryChanged(query: String) {
        searchQuery.value = query
    }

    fun refresh() {
        if (isRefreshing.value) return
        viewModelScope.launch {
            isRefreshing.value = true
            syncErrorMessage.value = null
            val stateCode = uiState.value.preferredStateCode
            when (val result = homeRepository.refreshDashboard(stateCode)) {
                is AppResult.Success -> syncErrorMessage.value = null
                is AppResult.Error -> syncErrorMessage.value = result.message
                AppResult.Loading -> Unit
            }
            isRefreshing.value = false
        }
    }
}
