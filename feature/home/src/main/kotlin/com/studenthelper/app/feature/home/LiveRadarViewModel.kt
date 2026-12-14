package com.studenthelper.app.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.RadarRepository
import com.studenthelper.app.core.model.LiveRadarFeed
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LiveRadarUiState(
    val selectedState: String = "ALL",
    val isLoading: Boolean = true,
    val feed: LiveRadarFeed? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class LiveRadarViewModel @Inject constructor(
    private val radarRepository: RadarRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(LiveRadarUiState())
    val uiState: StateFlow<LiveRadarUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun selectState(stateCode: String) {
        val normalized = stateCode.trim().uppercase().ifEmpty { "ALL" }
        _uiState.update { it.copy(selectedState = normalized) }
        refresh(normalized)
    }

    fun refresh(stateOverride: String? = null) {
        val targetState = stateOverride ?: _uiState.value.selectedState
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val result = radarRepository.fetchLiveRadar(if (targetState == "ALL") null else targetState)) {
                is AppResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            feed = result.data,
                            errorMessage = null
                        )
                    }
                }
                is AppResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = result.message
                        )
                    }
                }
                is AppResult.Loading -> {
                    _uiState.update { it.copy(isLoading = true) }
                }
            }
        }
    }
}
