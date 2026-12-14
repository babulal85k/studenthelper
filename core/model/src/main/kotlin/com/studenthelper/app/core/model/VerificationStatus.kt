package com.studenthelper.app.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class VerificationStatus {
    DRAFT,
    DISCOVERED,
    EXTRACTED,
    PENDING_REVIEW,
    VERIFIED,
    PUBLISHED,
    UPDATED,
    POSTPONED,
    CANCELLED,
    REJECTED,
    WITHDRAWN,
    ARCHIVED;

    val isOfficiallyVerified: Boolean
        get() = this == VERIFIED || this == PUBLISHED || this == UPDATED

    fun displayLabel(): String = when (this) {
        DISCOVERED -> "Newly Discovered (Unverified)"
        DRAFT, EXTRACTED, PENDING_REVIEW -> "Under Verification"
        VERIFIED -> "Verified Official"
        PUBLISHED -> "Published Official"
        UPDATED -> "Updated Official"
        POSTPONED -> "Exam Postponed"
        CANCELLED, WITHDRAWN, REJECTED -> "Cancelled / Withdrawn"
        ARCHIVED -> "Archived"
    }
}
