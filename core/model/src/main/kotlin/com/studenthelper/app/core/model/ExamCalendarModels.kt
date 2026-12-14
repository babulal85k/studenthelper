package com.studenthelper.app.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ReminderType(val displayName: String) {
    APPLICATION_OPENING("Application Opening"),
    APPLICATION_CLOSING("Application Closing"),
    EXAM_DATE("Exam Date"),
    ADMIT_CARD("Admit Card"),
    RESULT("Result Announcement"),
    CUSTOM("Custom Reminder");

    companion object {
        fun fromRaw(raw: String?): ReminderType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CUSTOM
    }
}

@Serializable
data class ExamCalendarEvent(
    val id: String,
    val recruitmentId: String,
    val recruitmentTitle: String,
    val authorityCode: String,
    val authorityName: String,
    val eventType: String,
    val title: String,
    val startsAtIso: String,
    val endsAtIso: String? = null,
    val isCancelled: Boolean = false,
    val revisionNumber: Int = 1,
    val officialUrl: String? = null
)

@Serializable
data class CalendarEventsResponse(
    val items: List<ExamCalendarEvent> = emptyList(),
    val totalCount: Int = 0
)

@Serializable
data class DeadlineReminder(
    val id: String,
    val recruitmentId: String? = null,
    val title: String,
    val message: String,
    val reminderType: ReminderType,
    val triggerAtEpochMs: Long,
    val revisionNumber: Int = 1,
    val isCancelled: Boolean = false,
    val workRequestId: String? = null
)
