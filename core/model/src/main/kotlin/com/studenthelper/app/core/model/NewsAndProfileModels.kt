package com.studenthelper.app.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class NoticeModuleType {
    VACANCY_NEWS,
    ANNOUNCEMENT,
    EXAM_SCHEDULE,
    ADMIT_CARD,
    ANSWER_KEY,
    RESULT,
    CUTOFF,
    MERIT_LIST,
    DOCUMENT_VERIFICATION,
    CANCELLATION,
    GOVT_SCHEME,
    CURRENT_AFFAIRS
}

@Serializable
data class NewsNotice(
    val id: String,
    val type: NoticeModuleType,
    val title: String,
    val summary: String,
    val authorityName: String,
    val stateCode: String = "IN",
    val sourceUrl: String,
    val publishedAtIso: String,
    val retrievedAtIso: String,
    val verificationStatus: VerificationStatus,
    val revisionNumber: Int = 1,
    val relatedRecruitmentId: String? = null,
    val isMachineTranslated: Boolean = false
)

@Serializable
enum class DocumentCategory(val displayName: String) {
    PHOTOGRAPH("Photograph"),
    SIGNATURE("Signature"),
    EDUCATIONAL_CERTIFICATE("Educational Certificate"),
    CATEGORY_CERTIFICATE("Category Certificate"),
    IDENTITY_DOCUMENT("Identity Document"),
    OTHER_CERTIFICATE("Other Certificate")
}

@Serializable
data class DocumentVaultItem(
    val id: String,
    val title: String,
    val category: DocumentCategory,
    val mimeType: String,
    val sizeBytes: Long,
    val encryptedFileName: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Serializable
enum class ReservationCategory {
    GENERAL,
    OBC_NCL,
    SC,
    ST,
    EWS,
    PWBD,
    EX_SERVICEMEN
}

@Serializable
data class StudentProfile(
    val id: String = "local-student",
    val fullName: String = "",
    val dateOfBirthIso: String? = null,
    val domicileStateCode: String? = null,
    val preferredLanguage: SupportedLanguage = SupportedLanguage.ENGLISH,
    val highestQualification: String? = null,
    val qualifications: List<String> = emptyList(),
    val examInterests: List<AuthorityCategory> = emptyList(),
    val category: ReservationCategory? = null,
    val notificationsEnabled: Boolean = true
)

@Serializable
enum class EligibilityDecision {
    ELIGIBLE,
    NOT_ELIGIBLE,
    NEEDS_VERIFICATION
}

@Serializable
data class EligibilityRuleEvaluation(
    val ruleName: String,
    val passed: Boolean?,
    val explanation: String
)

@Serializable
data class EligibilityResult(
    val recruitmentId: String,
    val decision: EligibilityDecision,
    val cutoffDateIso: String?,
    val rulesEvaluated: List<EligibilityRuleEvaluation>,
    val missingInformation: List<String>,
    val sourceNotificationUrl: String?,
    val disclaimer: String = "Informational check only. Confirm with the official recruitment notification before applying."
)
