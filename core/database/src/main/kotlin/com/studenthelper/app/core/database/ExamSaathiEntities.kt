package com.studenthelper.app.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "recruitments",
    indices = [
        Index(value = ["authorityCode"]),
        Index(value = ["closingDateIso"]),
        Index(value = ["verificationStatus"])
    ]
)
data class RecruitmentEntity(
    @PrimaryKey val id: String,
    val referenceNumber: String,
    val title: String,
    val authorityId: String,
    val authorityName: String,
    val authorityCode: String,
    val category: String,
    val stateCodesJson: String,
    val vacancyCount: Int?,
    val qualificationSummary: String?,
    val ageLimitSummary: String?,
    val categoryRelaxationsSummary: String?,
    val applicationFeeSummary: String?,
    val salarySummary: String?,
    val selectionProcedureJson: String,
    val openingDateIso: String?,
    val closingDateIso: String?,
    val examDateIso: String?,
    val officialNotificationUrl: String?,
    val officialApplicationUrl: String?,
    val verificationStatus: String,
    val lastVerifiedAtIso: String?,
    val revisionNumber: Int,
    val revisionNotes: String?,
    val isMachineTranslated: Boolean,
    val cachedAtEpochMs: Long
)

@Entity(tableName = "saved_recruitments")
data class SavedRecruitmentEntity(
    @PrimaryKey val recruitmentId: String,
    val savedAtEpochMs: Long,
    val applicationStatus: String,
    val notes: String?,
    val checklistJson: String = "[]"
)

@Entity(
    tableName = "news_notices",
    indices = [Index(value = ["type"]), Index(value = ["publishedAtIso"])]
)
data class NewsNoticeEntity(
    @PrimaryKey val id: String,
    val type: String,
    val title: String,
    val summary: String,
    val authorityName: String,
    val stateCode: String,
    val sourceUrl: String,
    val publishedAtIso: String,
    val retrievedAtIso: String,
    val verificationStatus: String,
    val revisionNumber: Int,
    val relatedRecruitmentId: String?,
    val isMachineTranslated: Boolean
)

@Entity(
    tableName = "document_vault",
    indices = [Index(value = ["category"])]
)
data class DocumentVaultEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,
    val mimeType: String,
    val sizeBytes: Long,
    val encryptedFileName: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Entity(
    tableName = "deadline_reminders",
    indices = [Index(value = ["recruitmentId"]), Index(value = ["triggerAtEpochMs"])]
)
data class ReminderEntity(
    @PrimaryKey val id: String,
    val recruitmentId: String?,
    val title: String,
    val message: String,
    val reminderType: String,
    val triggerAtEpochMs: Long,
    val revisionNumber: Int,
    val isCancelled: Boolean,
    val workRequestId: String?
)

@Entity(tableName = "student_profile")
data class StudentProfileEntity(
    @PrimaryKey val id: String,
    val fullName: String,
    val dateOfBirthIso: String?,
    val domicileStateCode: String?,
    val preferredLanguageCode: String,
    val highestQualification: String?,
    val qualificationsJson: String,
    val examInterestsJson: String,
    val category: String?,
    val notificationsEnabled: Boolean,
    val updatedAtEpochMs: Long
)

@Entity(
    tableName = "recruitment_document_specs",
    indices = [Index(value = ["recruitmentId"])]
)
data class RecruitmentDocumentSpecEntity(
    @PrimaryKey val id: String,
    val recruitmentId: String,
    val documentType: String,
    val label: String,
    val widthPx: Int?,
    val heightPx: Int?,
    val minSizeKb: Int?,
    val maxSizeKb: Int?,
    val allowedFormatsJson: String,
    val backgroundRequirement: String?
)
