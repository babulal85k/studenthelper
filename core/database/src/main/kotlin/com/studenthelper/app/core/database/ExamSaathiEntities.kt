package com.studenthelper.app.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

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
