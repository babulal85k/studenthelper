package com.studenthelper.app.core.data

import com.studenthelper.app.core.database.NewsNoticeEntity
import com.studenthelper.app.core.database.RecruitmentDocumentSpecEntity
import com.studenthelper.app.core.database.RecruitmentEntity
import com.studenthelper.app.core.model.AuthorityCategory
import com.studenthelper.app.core.model.NewsNotice
import com.studenthelper.app.core.model.NoticeModuleType
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.model.VerificationStatus
import kotlinx.serialization.json.Json

private val mapperJson = Json { ignoreUnknownKeys = true }

fun RecruitmentEntity.toDomain(): Recruitment = Recruitment(
    id = id,
    referenceNumber = referenceNumber,
    title = title,
    authorityId = authorityId,
    authorityName = authorityName,
    authorityCode = authorityCode,
    category = runCatching { AuthorityCategory.valueOf(category) }.getOrDefault(AuthorityCategory.OTHER),
    stateCodes = runCatching { mapperJson.decodeFromString<List<String>>(stateCodesJson) }.getOrDefault(emptyList()),
    vacancyCount = vacancyCount,
    qualificationSummary = qualificationSummary,
    ageLimitSummary = ageLimitSummary,
    categoryRelaxationsSummary = categoryRelaxationsSummary,
    applicationFeeSummary = applicationFeeSummary,
    salarySummary = salarySummary,
    selectionProcedure = runCatching { mapperJson.decodeFromString<List<String>>(selectionProcedureJson) }.getOrDefault(emptyList()),
    openingDateIso = openingDateIso,
    closingDateIso = closingDateIso,
    examDateIso = examDateIso,
    officialNotificationUrl = officialNotificationUrl,
    officialApplicationUrl = officialApplicationUrl,
    verificationStatus = runCatching { VerificationStatus.valueOf(verificationStatus) }.getOrDefault(VerificationStatus.PENDING_REVIEW),
    lastVerifiedAtIso = lastVerifiedAtIso,
    revisionNumber = revisionNumber,
    revisionNotes = revisionNotes,
    isMachineTranslated = isMachineTranslated
)

fun Recruitment.toEntity(cachedAtEpochMs: Long = System.currentTimeMillis()): RecruitmentEntity =
    RecruitmentEntity(
        id = id,
        referenceNumber = referenceNumber,
        title = title,
        authorityId = authorityId,
        authorityName = authorityName,
        authorityCode = authorityCode,
        category = category.name,
        stateCodesJson = mapperJson.encodeToString(stateCodes),
        vacancyCount = vacancyCount,
        qualificationSummary = qualificationSummary,
        ageLimitSummary = ageLimitSummary,
        categoryRelaxationsSummary = categoryRelaxationsSummary,
        applicationFeeSummary = applicationFeeSummary,
        salarySummary = salarySummary,
        selectionProcedureJson = mapperJson.encodeToString(selectionProcedure),
        openingDateIso = openingDateIso,
        closingDateIso = closingDateIso,
        examDateIso = examDateIso,
        officialNotificationUrl = officialNotificationUrl,
        officialApplicationUrl = officialApplicationUrl,
        verificationStatus = verificationStatus.name,
        lastVerifiedAtIso = lastVerifiedAtIso,
        revisionNumber = revisionNumber,
        revisionNotes = revisionNotes,
        isMachineTranslated = isMachineTranslated,
        cachedAtEpochMs = cachedAtEpochMs
    )

fun NewsNoticeEntity.toDomain(): NewsNotice = NewsNotice(
    id = id,
    type = runCatching { NoticeModuleType.valueOf(type) }.getOrDefault(NoticeModuleType.ANNOUNCEMENT),
    title = title,
    summary = summary,
    authorityName = authorityName,
    stateCode = stateCode,
    sourceUrl = sourceUrl,
    publishedAtIso = publishedAtIso,
    retrievedAtIso = retrievedAtIso,
    verificationStatus = runCatching { VerificationStatus.valueOf(verificationStatus) }.getOrDefault(VerificationStatus.PENDING_REVIEW),
    revisionNumber = revisionNumber,
    relatedRecruitmentId = relatedRecruitmentId,
    isMachineTranslated = isMachineTranslated
)

fun NewsNotice.toEntity(): NewsNoticeEntity = NewsNoticeEntity(
    id = id,
    type = type.name,
    title = title,
    summary = summary,
    authorityName = authorityName,
    stateCode = stateCode,
    sourceUrl = sourceUrl,
    publishedAtIso = publishedAtIso,
    retrievedAtIso = retrievedAtIso,
    verificationStatus = verificationStatus.name,
    revisionNumber = revisionNumber,
    relatedRecruitmentId = relatedRecruitmentId,
    isMachineTranslated = isMachineTranslated
)

fun RecruitmentDocumentSpecEntity.toDomain(): com.studenthelper.app.core.model.RecruitmentDocumentSpec =
    com.studenthelper.app.core.model.RecruitmentDocumentSpec(
        id = id,
        recruitmentId = recruitmentId,
        documentType = runCatching {
            com.studenthelper.app.core.model.DocumentCategory.valueOf(documentType)
        }.getOrDefault(com.studenthelper.app.core.model.DocumentCategory.OTHER_CERTIFICATE),
        label = label,
        widthPx = widthPx,
        heightPx = heightPx,
        minSizeKb = minSizeKb,
        maxSizeKb = maxSizeKb,
        allowedFormats = runCatching { mapperJson.decodeFromString<List<String>>(allowedFormatsJson) }.getOrDefault(emptyList()),
        backgroundRequirement = backgroundRequirement
    )

fun com.studenthelper.app.core.model.RecruitmentDocumentSpec.toEntity(): RecruitmentDocumentSpecEntity =
    RecruitmentDocumentSpecEntity(
        id = id,
        recruitmentId = recruitmentId,
        documentType = documentType.name,
        label = label,
        widthPx = widthPx,
        heightPx = heightPx,
        minSizeKb = minSizeKb,
        maxSizeKb = maxSizeKb,
        allowedFormatsJson = mapperJson.encodeToString(allowedFormats),
        backgroundRequirement = backgroundRequirement
    )

fun com.studenthelper.app.core.database.StudentProfileEntity.toDomain(): com.studenthelper.app.core.model.StudentProfile =
    com.studenthelper.app.core.model.StudentProfile(
        id = id,
        fullName = fullName,
        dateOfBirthIso = dateOfBirthIso,
        domicileStateCode = domicileStateCode,
        preferredLanguage = com.studenthelper.app.core.model.SupportedLanguage.fromCode(preferredLanguageCode),
        highestQualification = highestQualification,
        qualifications = runCatching { mapperJson.decodeFromString<List<String>>(qualificationsJson) }.getOrDefault(emptyList()),
        examInterests = runCatching {
            mapperJson.decodeFromString<List<String>>(examInterestsJson)
                .mapNotNull { runCatching { AuthorityCategory.valueOf(it) }.getOrNull() }
        }.getOrDefault(emptyList()),
        category = category?.let {
            runCatching { com.studenthelper.app.core.model.ReservationCategory.valueOf(it) }.getOrNull()
        },
        notificationsEnabled = notificationsEnabled
    )

fun com.studenthelper.app.core.model.StudentProfile.toEntity(
    updatedAtEpochMs: Long = System.currentTimeMillis()
): com.studenthelper.app.core.database.StudentProfileEntity =
    com.studenthelper.app.core.database.StudentProfileEntity(
        id = id,
        fullName = fullName,
        dateOfBirthIso = dateOfBirthIso,
        domicileStateCode = domicileStateCode,
        preferredLanguageCode = preferredLanguage.code,
        highestQualification = highestQualification,
        qualificationsJson = mapperJson.encodeToString(qualifications),
        examInterestsJson = mapperJson.encodeToString(examInterests.map { it.name }),
        category = category?.name,
        notificationsEnabled = notificationsEnabled,
        updatedAtEpochMs = updatedAtEpochMs
    )

fun com.studenthelper.app.core.database.DocumentVaultEntity.toDomain(): com.studenthelper.app.core.model.DocumentVaultItem =
    com.studenthelper.app.core.model.DocumentVaultItem(
        id = id,
        title = title,
        category = runCatching {
            com.studenthelper.app.core.model.DocumentCategory.valueOf(category)
        }.getOrDefault(com.studenthelper.app.core.model.DocumentCategory.OTHER_CERTIFICATE),
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        encryptedFileName = encryptedFileName,
        createdAtEpochMs = createdAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs
    )
