package com.studenthelper.app.feature.news

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.NewsRepository
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.NewsNotice
import com.studenthelper.app.core.model.NoticeModuleType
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

data class NewsFeedUiState(
    val selectedModule: NoticeModuleType? = null,
    val query: String = "",
    val preferredStateCode: String = "IN",
    val isOnline: Boolean = true,
    val isRefreshing: Boolean = false,
    val syncError: String? = null,
    val notices: List<NewsNotice> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NewsViewModel @Inject constructor(
    private val newsRepository: NewsRepository,
    preferencesDataSource: UserPreferencesDataSource,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    private val selectedModuleFlow = MutableStateFlow<NoticeModuleType?>(null)
    private val queryFlow = MutableStateFlow("")
    private val isRefreshingFlow = MutableStateFlow(false)
    private val syncErrorFlow = MutableStateFlow<String?>(null)

    private val filterTriple = combine(
        selectedModuleFlow,
        queryFlow,
        preferencesDataSource.userPreferences
    ) { module, query, prefs ->
        Triple(module, query, prefs.preferredStateCode)
    }

    private val noticesFlow = filterTriple.flatMapLatest { (module, query, state) ->
        newsRepository.observeNotices(moduleType = module, stateCode = state, query = query)
    }

    val uiState: StateFlow<NewsFeedUiState> = combine(
        filterTriple,
        networkMonitor.isOnline,
        isRefreshingFlow,
        syncErrorFlow,
        noticesFlow
    ) { (module, query, state), online, refreshing, error, notices ->
        NewsFeedUiState(
            selectedModule = module,
            query = query,
            preferredStateCode = state,
            isOnline = online,
            isRefreshing = refreshing,
            syncError = error,
            notices = notices
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NewsFeedUiState()
    )

    init {
        refresh()
    }

    fun selectModule(moduleType: NoticeModuleType?) {
        selectedModuleFlow.value = moduleType
        refresh()
    }

    fun onQueryChanged(query: String) {
        queryFlow.value = query
    }

    fun refresh() {
        if (isRefreshingFlow.value) return
        viewModelScope.launch {
            isRefreshingFlow.value = true
            syncErrorFlow.value = null
            when (
                val res = newsRepository.refreshNotices(
                    moduleType = selectedModuleFlow.value,
                    stateCode = uiState.value.preferredStateCode
                )
            ) {
                is AppResult.Success -> syncErrorFlow.value = null
                is AppResult.Error -> syncErrorFlow.value = res.message
                AppResult.Loading -> Unit
            }
            isRefreshingFlow.value = false
        }
    }
}
