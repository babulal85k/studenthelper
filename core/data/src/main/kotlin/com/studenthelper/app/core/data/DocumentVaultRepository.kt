package com.studenthelper.app.core.data

import android.content.Context
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.core.database.DocumentVaultDao
import com.studenthelper.app.core.database.DocumentVaultEntity
import com.studenthelper.app.core.model.DocumentCategory
import com.studenthelper.app.core.model.DocumentVaultItem
import com.studenthelper.app.core.security.CryptoManager
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local-first encrypted Document Vault repository.
 * - Uses Android Keystore AES-256-GCM encryption via [CryptoManager].
 * - Never performs automatic cloud upload.
 * - Never sends document contents to analytics or advertising services.
 */
interface DocumentVaultRepository {
    fun observeDocuments(category: DocumentCategory? = null): Flow<List<DocumentVaultItem>>
    suspend fun importDocument(
        title: String,
        category: DocumentCategory,
        mimeType: String,
        plainBytes: ByteArray
    ): AppResult<DocumentVaultItem>

    suspend fun decryptDocument(id: String): AppResult<ByteArray>
    suspend fun renameDocument(id: String, newTitle: String): AppResult<Unit>
    suspend fun deleteDocument(id: String): AppResult<Unit>
}

@Singleton
class EncryptedDocumentVaultRepository internal constructor(
    private val vaultDao: DocumentVaultDao,
    private val cryptoManager: CryptoManager,
    private val vaultDir: File,
    private val ioDispatcher: CoroutineDispatcher
) : DocumentVaultRepository {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        vaultDao: DocumentVaultDao,
        cryptoManager: CryptoManager,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ) : this(
        vaultDao = vaultDao,
        cryptoManager = cryptoManager,
        vaultDir = File(context.filesDir, "encrypted_vault"),
        ioDispatcher = ioDispatcher
    )

    override fun observeDocuments(category: DocumentCategory?): Flow<List<DocumentVaultItem>> =
        vaultDao.observeAll().map { entities ->
            entities.map { it.toDomain() }
                .filter { category == null || it.category == category }
        }

    override suspend fun importDocument(
        title: String,
        category: DocumentCategory,
        mimeType: String,
        plainBytes: ByteArray
    ): AppResult<DocumentVaultItem> = withContext(ioDispatcher) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return@withContext AppResult.Error("Document title cannot be empty.")
        }
        if (plainBytes.isEmpty()) {
            return@withContext AppResult.Error("Cannot import an empty file.")
        }
        if (plainBytes.size > MAX_VAULT_FILE_BYTES) {
            return@withContext AppResult.Error("File exceeds maximum vault limit of 25 MB.")
        }

        try {
            val id = UUID.randomUUID().toString()
            val encryptedFileName = "$id.enc"
            val destination = File(vaultDir, encryptedFileName)
            cryptoManager.encryptToFile(plainBytes, destination)

            val now = System.currentTimeMillis()
            val entity = DocumentVaultEntity(
                id = id,
                title = cleanTitle,
                category = category.name,
                mimeType = mimeType.ifBlank { "application/octet-stream" },
                sizeBytes = plainBytes.size.toLong(),
                encryptedFileName = encryptedFileName,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
            vaultDao.upsert(entity)
            AppResult.Success(entity.toDomain())
        } catch (throwable: Throwable) {
            AppResult.Error(
                message = throwable.localizedMessage ?: "Failed to encrypt and save document.",
                cause = throwable
            )
        }
    }

    override suspend fun decryptDocument(id: String): AppResult<ByteArray> = withContext(ioDispatcher) {
        try {
            val entity = vaultDao.getById(id)
                ?: return@withContext AppResult.Error("Document not found in vault.")
            val file = File(vaultDir, entity.encryptedFileName)
            if (!file.exists()) {
                return@withContext AppResult.Error("Encrypted vault file is missing from local storage.")
            }
            AppResult.Success(cryptoManager.decryptFromFile(file))
        } catch (throwable: Throwable) {
            AppResult.Error(
                message = throwable.localizedMessage ?: "Failed to decrypt document.",
                cause = throwable
            )
        }
    }

    override suspend fun renameDocument(id: String, newTitle: String): AppResult<Unit> =
        withContext(ioDispatcher) {
            val clean = newTitle.trim()
            if (clean.isEmpty()) {
                return@withContext AppResult.Error("Document name cannot be blank.")
            }
            try {
                vaultDao.rename(id, clean, System.currentTimeMillis())
                AppResult.Success(Unit)
            } catch (throwable: Throwable) {
                AppResult.Error(throwable.localizedMessage ?: "Failed to rename document.", throwable)
            }
        }

    override suspend fun deleteDocument(id: String): AppResult<Unit> = withContext(ioDispatcher) {
        try {
            val existing = vaultDao.getById(id)
            if (existing != null) {
                val file = File(vaultDir, existing.encryptedFileName)
                if (file.exists()) {
                    file.delete()
                }
            }
            vaultDao.deleteById(id)
            AppResult.Success(Unit)
        } catch (throwable: Throwable) {
            AppResult.Error(throwable.localizedMessage ?: "Failed to delete document.", throwable)
        }
    }

    companion object {
        const val MAX_VAULT_FILE_BYTES = 25 * 1024 * 1024
    }
}

private fun DocumentVaultEntity.toDomain(): DocumentVaultItem = DocumentVaultItem(
    id = id,
    title = title,
    category = runCatching { DocumentCategory.valueOf(category) }.getOrDefault(DocumentCategory.OTHER),
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    encryptedFileName = encryptedFileName,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs
)

@Module
@InstallIn(SingletonComponent::class)
abstract class DocumentVaultDataModule {
    @Binds
    @Singleton
    abstract fun bindDocumentVaultRepository(
        impl: EncryptedDocumentVaultRepository
    ): DocumentVaultRepository
}
