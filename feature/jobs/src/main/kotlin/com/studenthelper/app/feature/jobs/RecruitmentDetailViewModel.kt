package com.studenthelper.app.feature.jobs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.RecruitmentRepository
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.model.SupportedLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RecruitmentDetailUiState(
    val recruitment: Recruitment? = null,
    val isSaved: Boolean = false,
    val language: SupportedLanguage = SupportedLanguage.ENGLISH,
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RecruitmentDetailViewModel @Inject constructor(
    private val repository: RecruitmentRepository,
    preferencesDataSource: UserPreferencesDataSource
) : ViewModel() {

    private val recruitmentIdFlow = MutableStateFlow<String?>(null)
    private val isLoadingFlow = MutableStateFlow(true)
    private val errorMessageFlow = MutableStateFlow<String?>(null)

    private val recruitmentFlow = recruitmentIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(null) else repository.observeRecruitmentById(id)
    }

    val uiState: StateFlow<RecruitmentDetailUiState> = combine(
        recruitmentFlow,
        repository.observeSavedRecruitmentIds(),
        preferencesDataSource.userPreferences,
        isLoadingFlow,
        errorMessageFlow
    ) { rec, savedIds, prefs, loading, error ->
        RecruitmentDetailUiState(
            recruitment = rec,
            isSaved = rec != null && rec.id in savedIds,
            language = prefs.selectedLanguage,
            isLoading = loading && rec == null,
            errorMessage = if (rec == null) error else null
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RecruitmentDetailUiState()
    )

    fun load(recruitmentId: String) {
        if (recruitmentIdFlow.value == recruitmentId && uiState.value.recruitment != null) return
        recruitmentIdFlow.value = recruitmentId
        refresh()
    }

    fun refresh() {
        val id = recruitmentIdFlow.value ?: return
        viewModelScope.launch {
            isLoadingFlow.value = true
            errorMessageFlow.value = null
            when (val res = repository.refreshRecruitmentById(id)) {
                is AppResult.Success -> errorMessageFlow.value = null
                is AppResult.Error -> errorMessageFlow.value = res.message
                AppResult.Loading -> Unit
            }
            isLoadingFlow.value = false
        }
    }

    fun toggleSaved() {
        val id = recruitmentIdFlow.value ?: return
        viewModelScope.launch {
            repository.toggleSavedRecruitment(id)
        }
    }
}
