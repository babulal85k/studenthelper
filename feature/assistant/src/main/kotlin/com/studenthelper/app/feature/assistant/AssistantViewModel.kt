package com.studenthelper.app.feature.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.AssistantRepository
import com.studenthelper.app.core.data.RecruitmentFilter
import com.studenthelper.app.core.data.RecruitmentRepository
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.model.SupportedLanguage
import com.studenthelper.app.core.network.AssistantCitationDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class AssistantChatTurn(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val verifiedFactsNote: String? = null,
    val citations: List<AssistantCitationDto> = emptyList()
)

data class AssistantUiState(
    val conversationId: String? = null,
    val language: SupportedLanguage = SupportedLanguage.ENGLISH,
    val selectedRecruitmentId: String? = null,
    val availableRecruitments: List<Recruitment> = emptyList(),
    val inputText: String = "",
    val isSending: Boolean = false,
    val errorMessage: String? = null,
    val turns: List<AssistantChatTurn> = emptyList()
)

@HiltViewModel
class AssistantViewModel @Inject constructor(
    private val assistantRepository: AssistantRepository,
    preferencesDataSource: UserPreferencesDataSource,
    recruitmentRepository: RecruitmentRepository
) : ViewModel() {

    private val conversationIdFlow = MutableStateFlow<String?>(null)
    private val selectedRecruitmentIdFlow = MutableStateFlow<String?>(null)
    private val inputTextFlow = MutableStateFlow("")
    private val isSendingFlow = MutableStateFlow(false)
    private val errorMessageFlow = MutableStateFlow<String?>(null)
    private val turnsFlow = MutableStateFlow<List<AssistantChatTurn>>(emptyList())

    val uiState: StateFlow<AssistantUiState> = combine(
        conversationIdFlow,
        preferencesDataSource.userPreferences,
        selectedRecruitmentIdFlow,
        recruitmentRepository.observeRecruitments(RecruitmentFilter()),
        inputTextFlow,
        isSendingFlow,
        errorMessageFlow,
        turnsFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        AssistantUiState(
            conversationId = values[0] as String?,
            language = (values[1] as com.studenthelper.app.core.datastore.UserPreferences).selectedLanguage,
            selectedRecruitmentId = values[2] as String?,
            availableRecruitments = values[3] as List<Recruitment>,
            inputText = values[4] as String,
            isSending = values[5] as Boolean,
            errorMessage = values[6] as String?,
            turns = values[7] as List<AssistantChatTurn>
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AssistantUiState()
    )

    fun onInputChanged(text: String) {
        inputTextFlow.value = text
    }

    fun selectRecruitmentContext(recruitmentId: String?) {
        selectedRecruitmentIdFlow.value = recruitmentId
    }

    fun sendMessage(overrideText: String? = null) {
        val text = (overrideText ?: inputTextFlow.value).trim()
        if (text.isEmpty() || isSendingFlow.value) return

        inputTextFlow.value = ""
        errorMessageFlow.value = null
        turnsFlow.update { it + AssistantChatTurn(isUser = true, text = text) }

        viewModelScope.launch {
            isSendingFlow.value = true
            when (
                val res = assistantRepository.ask(
                    message = text,
                    languageCode = uiState.value.language.code,
                    recruitmentId = selectedRecruitmentIdFlow.value,
                    conversationId = conversationIdFlow.value
                )
            ) {
                is AppResult.Success -> {
                    conversationIdFlow.value = res.data.conversationId
                    turnsFlow.update {
                        it + AssistantChatTurn(
                            isUser = false,
                            text = res.data.answer,
                            verifiedFactsNote = res.data.verifiedFactsNote,
                            citations = res.data.citations
                        )
                    }
                }
                is AppResult.Error -> {
                    errorMessageFlow.value = res.message
                }
                AppResult.Loading -> Unit
            }
            isSendingFlow.value = false
        }
    }

    fun clearHistory() {
        val existingId = conversationIdFlow.value
        conversationIdFlow.value = null
        turnsFlow.value = emptyList()
        errorMessageFlow.value = null
        if (existingId != null) {
            viewModelScope.launch {
                assistantRepository.clearConversation(existingId)
            }
        }
    }
}
