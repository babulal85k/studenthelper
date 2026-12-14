package com.studenthelper.app.feature.news

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.ExamCalendarRepository
import com.studenthelper.app.core.data.OfflineFirstExamCalendarRepository
import com.studenthelper.app.core.model.DeadlineReminder
import com.studenthelper.app.core.model.ExamCalendarEvent
import com.studenthelper.app.core.model.ReminderType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ExamCalendarUiState(
    val events: List<ExamCalendarEvent> = emptyList(),
    val activeReminders: List<DeadlineReminder> = emptyList(),
    val isRefreshing: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class ExamCalendarViewModel @Inject constructor(
    private val calendarRepository: ExamCalendarRepository
) : ViewModel() {

    private val serverEventsFlow = MutableStateFlow<List<ExamCalendarEvent>>(emptyList())
    private val isRefreshingFlow = MutableStateFlow(false)
    private val statusMessageFlow = MutableStateFlow<String?>(null)
    private val errorMessageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ExamCalendarUiState> = combine(
        calendarRepository.observeDerivedCalendarEvents(),
        serverEventsFlow,
        calendarRepository.observeActiveReminders(),
        isRefreshingFlow,
        statusMessageFlow,
        errorMessageFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val derived = values[0] as List<ExamCalendarEvent>
        @Suppress("UNCHECKED_CAST")
        val remote = values[1] as List<ExamCalendarEvent>
        val merged = (remote + derived)
            .distinctBy { "${it.recruitmentId}:${it.eventType}:${it.startsAtIso.take(10)}" }
            .sortedBy { it.startsAtIso }

        @Suppress("UNCHECKED_CAST")
        ExamCalendarUiState(
            events = merged,
            activeReminders = values[2] as List<DeadlineReminder>,
            isRefreshing = values[3] as Boolean,
            statusMessage = values[4] as String?,
            errorMessage = values[5] as String?
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ExamCalendarUiState()
    )

    init {
        refresh()
    }

    fun refresh() {
        if (isRefreshingFlow.value) return
        viewModelScope.launch {
            isRefreshingFlow.value = true
            when (val res = calendarRepository.fetchServerCalendarEvents()) {
                is AppResult.Success -> {
                    serverEventsFlow.value = res.data
                    errorMessageFlow.value = null
                }
                is AppResult.Error -> errorMessageFlow.value = res.message
                AppResult.Loading -> Unit
            }
            isRefreshingFlow.value = false
        }
    }

    fun scheduleEventReminder(event: ExamCalendarEvent) {
        val triggerEpoch = OfflineFirstExamCalendarRepository.parseIsoDateToLocalMorningEpoch(event.startsAtIso)
        if (triggerEpoch == null) {
            errorMessageFlow.value = "Cannot parse date for '${event.title}'."
            return
        }
        viewModelScope.launch {
            calendarRepository.scheduleReminder(
                recruitmentId = event.recruitmentId,
                title = event.title,
                message = "${event.authorityCode} · Scheduled for ${event.startsAtIso.take(10)} (Rev ${event.revisionNumber})",
                reminderType = ReminderType.fromRaw(event.eventType),
                triggerAtEpochMs = triggerEpoch,
                revisionNumber = event.revisionNumber
            )
            errorMessageFlow.value = null
            statusMessageFlow.value = "WorkManager reminder scheduled for ${event.startsAtIso.take(10)}."
        }
    }

    fun scheduleCustomReminder(
        title: String,
        dateIso: String,
        type: ReminderType
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            errorMessageFlow.value = "Enter a reminder title."
            return
        }
        val triggerEpoch = OfflineFirstExamCalendarRepository.parseIsoDateToLocalMorningEpoch(dateIso)
        if (triggerEpoch == null) {
            errorMessageFlow.value = "Enter a valid date in YYYY-MM-DD format."
            return
        }
        viewModelScope.launch {
            calendarRepository.scheduleReminder(
                recruitmentId = null,
                title = cleanTitle,
                message = "${type.displayName} reminder for $dateIso",
                reminderType = type,
                triggerAtEpochMs = triggerEpoch,
                revisionNumber = 1
            )
            errorMessageFlow.value = null
            statusMessageFlow.value = "Custom reminder '$cleanTitle' scheduled."
        }
    }

    fun cancelReminder(reminderId: String) {
        viewModelScope.launch {
            calendarRepository.cancelReminder(reminderId)
            statusMessageFlow.value = "Reminder cancelled."
        }
    }

    fun clearMessages() {
        statusMessageFlow.value = null
        errorMessageFlow.value = null
    }
}
