package com.studenthelper.app.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class DocumentCategory(val displayName: String) {
    PHOTO("Passport Photo"),
    SIGNATURE("Signature"),
    ID_PROOF("ID Card (Aadhaar / PAN)"),
    CERTIFICATE("Certificate / Marksheet"),
    PRINT_SHEET("Print Sheet"),
    OTHER("Other Document")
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
