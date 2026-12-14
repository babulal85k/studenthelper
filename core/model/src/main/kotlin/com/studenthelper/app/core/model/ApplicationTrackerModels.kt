package com.studenthelper.app.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ApplicationStatus(val displayName: String) {
    SAVED("Saved"),
    PREPARING_DOCS("Preparing Documents"),
    APPLIED("Applied"),
    ADMIT_CARD_READY("Admit Card Ready"),
    EXAM_COMPLETED("Exam Completed"),
    RESULT_CHECKED("Result Checked");

    companion object {
        fun fromRaw(raw: String?): ApplicationStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SAVED
    }
}

@Serializable
data class ChecklistItem(
    val id: String,
    val label: String,
    val isDone: Boolean = false
)

@Serializable
data class TrackedApplication(
    val recruitmentId: String,
    val recruitmentTitle: String,
    val authorityCode: String,
    val closingDateIso: String?,
    val savedAtEpochMs: Long,
    val status: ApplicationStatus,
    val notes: String?,
    val checklist: List<ChecklistItem>
) {
    val completedChecklistCount: Int
        get() = checklist.count { it.isDone }

    companion object {
        fun defaultChecklist(): List<ChecklistItem> = listOf(
            ChecklistItem("photo", "Prepare application photograph as per official specs"),
            ChecklistItem("signature", "Prepare cleaned signature image"),
            ChecklistItem("certificates", "Verify educational & category certificates"),
            ChecklistItem("eligibility", "Verify age, cutoff & qualification rules"),
            ChecklistItem("portal", "Submit form & save fee receipt from official portal")
        )
    }
}
