package com.studenthelper.app.feature.jobs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.RecruitmentFilter
import com.studenthelper.app.core.data.RecruitmentRepository
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.AuthorityCategory
import com.studenthelper.app.core.model.Recruitment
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class JobsFeedUiState(
    val filter: RecruitmentFilter = RecruitmentFilter(),
    val ageInput: String = "",
    val deadlineInput: String = "",
    val language: SupportedLanguage = SupportedLanguage.ENGLISH,
    val isOnline: Boolean = true,
    val isRefreshing: Boolean = false,
    val syncError: String? = null,
    val recruitments: List<Recruitment> = emptyList(),
    val savedIds: Set<String> = emptySet()
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class JobsViewModel @Inject constructor(
    private val repository: RecruitmentRepository,
    preferencesDataSource: UserPreferencesDataSource,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    private val filterFlow = MutableStateFlow(RecruitmentFilter())
    private val ageInputFlow = MutableStateFlow("")
    private val deadlineInputFlow = MutableStateFlow("")
    private val isRefreshingFlow = MutableStateFlow(false)
    private val syncErrorFlow = MutableStateFlow<String?>(null)

    private val recruitmentsFlow = filterFlow.flatMapLatest { filter ->
        repository.observeRecruitments(filter)
    }

    val uiState: StateFlow<JobsFeedUiState> = combine(
        filterFlow,
        ageInputFlow,
        deadlineInputFlow,
        preferencesDataSource.userPreferences,
        networkMonitor.isOnline,
        isRefreshingFlow,
        syncErrorFlow,
        recruitmentsFlow,
        repository.observeSavedRecruitmentIds()
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        JobsFeedUiState(
            filter = values[0] as RecruitmentFilter,
            ageInput = values[1] as String,
            deadlineInput = values[2] as String,
            language = (values[3] as com.studenthelper.app.core.datastore.UserPreferences).selectedLanguage,
            isOnline = values[4] as Boolean,
            isRefreshing = values[5] as Boolean,
            syncError = values[6] as String?,
            recruitments = values[7] as List<Recruitment>,
            savedIds = values[8] as Set<String>
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = JobsFeedUiState()
    )

    init {
        refresh()
    }

    fun applyInitialQuery(query: String) {
        if (query.isNotBlank() && filterFlow.value.query.isBlank()) {
            filterFlow.update { it.copy(query = query) }
            refresh()
        }
    }

    fun onQueryChanged(query: String) {
        filterFlow.update { it.copy(query = query) }
    }

    fun onStateSelected(stateCode: String?) {
        filterFlow.update { it.copy(stateCode = stateCode) }
    }

    fun onAuthoritySelected(authorityCode: String?) {
        filterFlow.update { it.copy(authorityCode = authorityCode) }
    }

    fun onCategorySelected(category: AuthorityCategory?) {
        filterFlow.update { it.copy(category = category) }
    }

    fun onQualificationChanged(qualification: String) {
        filterFlow.update { it.copy(qualification = qualification) }
    }

    fun onAgeInputChanged(input: String) {
        val digits = input.filter(Char::isDigit).take(2)
        ageInputFlow.value = digits
        filterFlow.update { it.copy(age = digits.toIntOrNull()) }
    }

    fun onDeadlineInputChanged(isoDate: String) {
        deadlineInputFlow.value = isoDate
        val valid = isoDate.takeIf { Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(it) }
        filterFlow.update { it.copy(closingBeforeIso = valid) }
    }

    fun onToggleSavedOnly() {
        filterFlow.update { it.copy(savedOnly = !it.savedOnly) }
    }

    fun clearFilters() {
        ageInputFlow.value = ""
        deadlineInputFlow.value = ""
        filterFlow.value = RecruitmentFilter()
        refresh()
    }

    fun toggleSaved(recruitmentId: String) {
        viewModelScope.launch {
            repository.toggleSavedRecruitment(recruitmentId)
        }
    }

    fun refresh() {
        if (isRefreshingFlow.value) return
        viewModelScope.launch {
            isRefreshingFlow.value = true
            syncErrorFlow.value = null
            when (val res = repository.refreshRecruitments(filterFlow.value)) {
                is AppResult.Success -> syncErrorFlow.value = null
                is AppResult.Error -> syncErrorFlow.value = res.message
                AppResult.Loading -> Unit
            }
            isRefreshingFlow.value = false
        }
    }
}
