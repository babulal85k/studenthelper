package com.studenthelper.app.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Recruitment(
    val id: String,
    val referenceNumber: String,
    val title: String,
    val authorityId: String,
    val authorityName: String,
    val authorityCode: String,
    val category: AuthorityCategory,
    val stateCodes: List<String>,
    val vacancyCount: Int?,
    val qualificationSummary: String?,
    val ageLimitSummary: String?,
    val categoryRelaxationsSummary: String?,
    val applicationFeeSummary: String?,
    val salarySummary: String?,
    val selectionProcedure: List<String>,
    val openingDateIso: String?,
    val closingDateIso: String?,
    val examDateIso: String?,
    val officialNotificationUrl: String?,
    val officialApplicationUrl: String?,
    val verificationStatus: VerificationStatus,
    val lastVerifiedAtIso: String?,
    val revisionNumber: Int = 1,
    val revisionNotes: String? = null,
    val isMachineTranslated: Boolean = false
)

@Serializable
data class RecruitmentDocumentSpec(
    val id: String,
    val recruitmentId: String,
    val documentType: DocumentCategory,
    val label: String,
    val widthPx: Int?,
    val heightPx: Int?,
    val minSizeKb: Int?,
    val maxSizeKb: Int?,
    val allowedFormats: List<String>,
    val backgroundRequirement: String? = null
)

@Serializable
data class PagedResponse<T>(
    val items: List<T>,
    val page: Int,
    val pageSize: Int,
    val totalCount: Int
)
