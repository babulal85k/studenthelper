package com.studenthelper.app.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.data.DocumentVaultRepository
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class HomeUiState(
    val vaultDocumentCount: Int = 0,
    val defaultPrintDpi: Int = 300
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    vaultRepository: DocumentVaultRepository,
    preferencesDataSource: UserPreferencesDataSource
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = combine(
        vaultRepository.observeDocuments(),
        preferencesDataSource.userPreferences
    ) { docs, prefs ->
        HomeUiState(
            vaultDocumentCount = docs.size,
            defaultPrintDpi = prefs.defaultPrintDpi
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )
}
