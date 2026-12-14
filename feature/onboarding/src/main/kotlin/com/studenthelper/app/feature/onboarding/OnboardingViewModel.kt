package com.studenthelper.app.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.data.LocaleSwitcher
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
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
    val isCompleted: Boolean = false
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

    fun completeOnboarding() {
        viewModelScope.launch {
            preferencesDataSource.setLanguage(_uiState.value.selectedLanguage)
            preferencesDataSource.setOnboardingCompleted(true)
            _uiState.update { it.copy(isCompleted = true) }
        }
    }
}
