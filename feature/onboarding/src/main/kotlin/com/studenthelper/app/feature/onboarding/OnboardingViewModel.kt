package com.studenthelper.app.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.data.LocaleSwitcher
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.IndianState
import com.studenthelper.app.core.model.IndianStatesRegistry
import com.studenthelper.app.core.model.SupportedLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OnboardingUiState(
    val selectedLanguage: SupportedLanguage = SupportedLanguage.ENGLISH,
    val selectedStateCode: String = IndianStatesRegistry.CENTRAL.code,
    val availableLanguages: List<SupportedLanguage> = SupportedLanguage.entries,
    val availableRegions: List<IndianState> = IndianStatesRegistry.allRegions,
    val isSubmitting: Boolean = false
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val preferencesDataSource: UserPreferencesDataSource,
    private val localeSwitcher: LocaleSwitcher
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun selectLanguage(language: SupportedLanguage) {
        _uiState.update { it.copy(selectedLanguage = language) }
        viewModelScope.launch {
            localeSwitcher.setAppLanguage(language)
        }
    }

    fun selectState(stateCode: String) {
        _uiState.update { it.copy(selectedStateCode = stateCode) }
    }

    fun completeOnboarding(onCompleted: () -> Unit) {
        val snapshot = _uiState.value
        if (snapshot.isSubmitting) return
        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            localeSwitcher.setAppLanguage(snapshot.selectedLanguage)
            preferencesDataSource.setPreferredState(snapshot.selectedStateCode)
            preferencesDataSource.setOnboardingCompleted(true)
            _uiState.update { it.copy(isSubmitting = false) }
            onCompleted()
        }
    }

    fun skipOnboarding(onCompleted: () -> Unit) {
        viewModelScope.launch {
            preferencesDataSource.setOnboardingCompleted(true)
            onCompleted()
        }
    }
}
